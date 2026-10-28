import { cert, initializeApp } from 'npm:firebase-admin@14.5.0/app';
import { getAuth } from 'npm:firebase-admin@14.5.0/auth';
import { getFirestore, FieldValue } from 'npm:firebase-admin@14.5.0/firestore';
import { getMessaging } from 'npm:firebase-admin@14.5.0/messaging';
import { newEvents, parseReleases, sourceUrl, validateFollows, type Follow, type Release } from './policy.ts';

const PROJECT = 'animelatinorc';
const MAX_DEVICES = 250;
const DEVICE_AGE = 90 * 86400000;
let services: Promise<ReturnType<typeof initialize>> | undefined;
async function rpc(name: string) {
  const key = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
  const response = await fetch(`${Deno.env.get('SUPABASE_URL')}/rest/v1/rpc/${name}`, {
    method: 'POST', headers: { apikey: key, Authorization: `Bearer ${key}`, 'Content-Type': 'application/json' },
    body: '{}', signal: AbortSignal.timeout(10000),
  });
  if (!response.ok) throw new Error('PRIVATE_CONFIG_UNAVAILABLE');
  return response.json();
}
function initialize(key: { project_id: string; client_email: string; private_key: string }) {
  if (key.project_id !== PROJECT) throw new Error('WRONG_PROJECT');
  const app = initializeApp({ credential: cert({ projectId: PROJECT, clientEmail: key.client_email, privateKey: key.private_key }), projectId: PROJECT });
  const db = getFirestore(app);
  db.settings({ preferRest: true });
  return { db, auth: getAuth(app), messaging: getMessaging(app) };
}
function firebase() {
  return services ||= rpc('animerx_read_firebase_credential').then(raw => initialize(JSON.parse(raw))).catch(e => { services = undefined; throw e; });
}
function json(value: unknown, status = 200) { return Response.json(value, { status }); }
async function hash(value: string) {
  return [...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value)))].map(b => b.toString(16).padStart(2, '0')).join('');
}

async function register(req: Request) {
  const bearer = req.headers.get('authorization')?.match(/^Bearer (.+)$/)?.[1];
  if (!bearer) return json({ error: 'AUTH_REQUIRED' }, 401);
  const { db, auth } = await firebase();
  let uid: string;
  try { uid = (await auth.verifyIdToken(bearer, true)).uid; }
  catch { return json({ error: 'INVALID_SESSION' }, 401); }
  const reader = req.body?.getReader();
  const chunks: Uint8Array[] = [];
  let size = 0;
  if (reader) while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.length;
    if (size > 100000) { await reader.cancel(); return json({ error: 'BODY_TOO_LARGE' }, 413); }
    chunks.push(value);
  }
  const bytes = new Uint8Array(size);
  let at = 0;
  for (const chunk of chunks) { bytes.set(chunk, at); at += chunk.length; }
  const raw = new TextDecoder().decode(bytes);
  let input;
  let followed: Follow[];
  try {
    input = JSON.parse(raw);
    if (typeof input.token !== 'string' || !/^[\w:.-]{60,4096}$/.test(input.token) || typeof input.enabled !== 'boolean') throw new Error();
    followed = validateFollows(input.followed);
  } catch { return json({ error: 'INVALID_REGISTRATION' }, 400); }
  const moderation = await db.doc(`adminModeration/${uid}`).get();
  if (moderation.get('banned') || moderation.get('deleted')) return json({ error: 'ACCOUNT_RESTRICTED' }, 403);
  // adminRuntime is already denied to all clients by the deployed rules.
  const ref = db.doc(`adminRuntime/episodePush/devices/${await hash(input.token)}`);
  await db.runTransaction(async tx => {
    const previous = await tx.get(ref);
    const watermarks: Record<string, number> = previous.get('uid') === uid ? previous.get('watermarks') || {} : {};
    const next: Record<string, number> = {};
    for (const f of followed) next[f.id] = Math.max(f.baseline, watermarks[f.id] || 0);
    tx.set(ref, { uid, token: input.token, enabled: input.enabled, followed, watermarks: next,
      registeredAt: Date.now(), updatedAt: FieldValue.serverTimestamp() });
  });
  return json({ registered: true, followed: followed.length, pollMinutes: 5 });
}

async function fetchPage(url: string) {
  // No cookies or challenge bypass. Redirects are rejected to keep requests on the allowlist.
  const response = await fetch(url, { headers: { 'User-Agent': 'Mozilla/5.0 (compatible; AnimeRX/1.0)', Accept: 'text/html' },
    redirect: 'error', signal: AbortSignal.timeout(10000) });
  if (!response.ok) throw new Error(`SOURCE_HTTP_${response.status}`);
  const text = await response.text();
  if (text.length > 2500000 || /Just a moment|cf-chl-|Attention Required/i.test(text)) throw new Error('SOURCE_UNAVAILABLE');
  return text;
}

async function poll() {
  const { db, auth, messaging } = await firebase();
  const runtime = db.doc('adminRuntime/episodePush');
  const deviceCollection = db.collection('adminRuntime/episodePush/devices');
  const owner = crypto.randomUUID();
  const locked = await db.runTransaction(async tx => {
    const previous = await tx.get(runtime);
    if ((previous.get('leaseUntil') || 0) > Date.now()) return false;
    tx.set(runtime, { leaseUntil: Date.now() + 140000, owner }, { merge: true });
    return true;
  });
  if (!locked) return json({ skipped: 'RUNNING' });
  const stats = { devices: 0, sources: 0, sourceErrors: 0, observedEpisodes: 0, sent: 0, failed: 0 };
  try {
    const state = await runtime.get();
    // Rotate device pages so a growing installation base cannot starve later documents.
    let query = deviceCollection.where('enabled', '==', true).orderBy('__name__').limit(MAX_DEVICES);
    if (state.get('cursor')) query = query.startAfter(state.get('cursor'));
    let devices = await query.get();
    if (devices.empty && state.get('cursor')) devices = await deviceCollection.where('enabled', '==', true).orderBy('__name__').limit(MAX_DEVICES).get();
    const live = devices.docs.filter(d => Date.now() - d.get('registeredAt') < DEVICE_AGE);
    stats.devices = live.length;
    const sources = new Set<string>();
    for (const device of live) for (const f of device.get('followed') as Follow[]) for (const url of f.sources) if (sourceUrl(url)) sources.add(url);
    const releases: Release[] = [];
    const backoff: Record<string, { attempts: number; nextAt: number; reason?: string }> = state.get('sourceBackoff') || {};
    async function observe(url: string) {
      const origin = new URL(url).origin;
      if ((backoff[origin]?.nextAt || 0) > Date.now()) return;
      try {
        releases.push(...parseReleases(await fetchPage(url), url));
        stats.sources++;
        delete backoff[origin];
      } catch (error) {
        stats.sourceErrors++;
        const attempts = (backoff[origin]?.attempts || 0) + 1;
        backoff[origin] = { attempts, nextAt: Date.now() + Math.min(6 * 3600000, 900000 * 2 ** (attempts - 1)),
          reason: String((error as Error).message).slice(0, 80) };
      }
    }
    // The shared home feeds cover most fresh releases in two requests, regardless of device count.
    const homes = [...new Set([...sources].map(url => new URL(url).origin + '/'))];
    await Promise.all(homes.map(observe));
    // Rotate detail checks to recover releases that have already left the home feed.
    const all = [...sources].sort();
    const offset = all.length ? Number(state.get('sourceCursor') || 0) % all.length : 0;
    const detailCount = Math.min(8, all.length);
    for (let i = 0; i < detailCount; i += 4) await Promise.all(Array.from({ length: Math.min(4, detailCount - i) }, async (_, j) => {
      const url = all[(offset + i + j) % all.length];
      await observe(url);
    }));
    stats.observedEpisodes = releases.length;
    const users = new Map<string, boolean>();
    for (const device of live) {
      if (Date.now() > state.get('leaseUntil') - 15000) break;
      const uid = device.get('uid');
      if (!users.has(uid)) {
        const [user, moderation] = await Promise.all([auth.getUser(uid).catch(() => null), db.doc(`adminModeration/${uid}`).get()]);
        users.set(uid, !!user && !user.disabled && !moderation.get('banned') && !moderation.get('deleted'));
      }
      if (!users.get(uid)) { await device.ref.update({ enabled: false }); continue; }
      const events = newEvents(device.get('followed'), device.get('watermarks') || {}, releases);
      // Each payload stays below FCM's 4 KiB limit, including long canonical IDs.
      for (let i = 0; i < events.length; i += 10) {
        const chunk = events.slice(i, i + 10);
        try {
          await messaging.send({ token: device.get('token'), data: { type: 'new_episodes', uid, events: JSON.stringify(chunk) },
            android: { priority: 'high', ttl: 24 * 60 * 60 * 1000 } });
          // A failed send must never advance the watermark. Transactions preserve concurrent registration.
          await db.runTransaction(async tx => {
            const current = await tx.get(device.ref);
            if (current.get('uid') !== uid) return;
            const marks = current.get('watermarks') || {};
            for (const e of chunk) marks[e.id] = Math.max(marks[e.id] || 0, e.episode);
            tx.update(device.ref, { watermarks: marks, lastSentAt: Date.now() });
          });
          stats.sent += chunk.length;
        } catch (error) {
          stats.failed++;
          const code = (error as { code?: string }).code;
          if (code === 'messaging/registration-token-not-registered' || code === 'messaging/invalid-registration-token')
            await device.ref.update({ enabled: false, invalidToken: true });
        }
      }
    }
    await runtime.update({ ...stats, lastRunAt: Date.now(), cursor: devices.size === MAX_DEVICES ? devices.docs.at(-1)!.id : '',
      sourceCursor: (offset + detailCount) % Math.max(1, all.length), sourceBackoff: backoff,
      status: Object.keys(backoff).length ? 'partial' : 'ok' });
    console.log(JSON.stringify({ event: 'episode_poll', ...stats }));
    return json(stats);
  } catch (error) {
    await runtime.set({ status: 'error', lastFailureAt: Date.now() }, { merge: true });
    throw error;
  } finally {
    await db.runTransaction(async tx => {
      const current = await tx.get(runtime);
      if (current.get('owner') === owner) tx.update(runtime, { leaseUntil: 0 });
    });
  }
}

Deno.serve(async req => {
  if (req.method !== 'POST') return json({ error: 'POST_REQUIRED' }, 405);
  try {
    if (new URL(req.url).searchParams.get('action') === 'poll') {
      const expected = await rpc('animerx_read_episode_cron_key');
      if (!expected || req.headers.get('x-episode-key') !== expected) return json({ error: 'FORBIDDEN' }, 403);
      return await poll();
    }
    return await register(req);
  } catch (error) {
    console.error(JSON.stringify({ event: 'episode_push_error', code: (error as { code?: string }).code || 'INTERNAL' }));
    return json({ error: 'TEMPORARILY_UNAVAILABLE' }, 503);
  }
});
