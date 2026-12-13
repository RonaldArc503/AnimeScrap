import { createRemoteJWKSet, jwtVerify } from 'jose';
import { services, PROJECT, validateCredential } from './firebase.ts';
import { loadCredential, storeCredential } from './vault.ts';
import { admissionDecision, emailRequest, GatewayError, hash } from './policy.ts';
import { ensureUsername, reserveUsername, suggestUsername } from './usernames.ts';
import type { Firestore } from 'firebase-admin/firestore';
import { deleteAccount, requireRecentLogin, updateAccount, usernameAvailable } from './account.ts';
import { deleteEpisodeThread } from './episode-comments.ts';
import { readCommunityComments } from './community-comments.ts';

const VERSION = 'supabase-gateway-v8-community';
const GOOGLE_AUDIENCE = '29170251041-4gai79vradfc815fbhqauaotvk172e71.apps.googleusercontent.com';
const googleKeys = createRemoteJWKSet(new URL('https://www.googleapis.com/oauth2/v3/certs'));
const response = (value: unknown, status = 200) => new Response(JSON.stringify(value), {
  status, headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' }
});
async function body(request: Request) {
  if (!request.headers.get('content-type')?.startsWith('application/json')) throw new GatewayError('INVALID_INPUT', 'Se requiere JSON.', 415);
  const text = await request.text();
  if (text.length > 16384) throw new GatewayError('INVALID_INPUT', 'Solicitud demasiado grande.', 413);
  let data;
  try { data = JSON.parse(text); } catch { throw new GatewayError('INVALID_INPUT', 'JSON inválido.'); }
  if (!data || Array.isArray(data) || typeof data !== 'object') throw new GatewayError('INVALID_INPUT', 'Solicitud inválida.');
  return data as Record<string, unknown>;
}
async function adminToken(request: Request) {
  const authorization = request.headers.get('authorization');
  if (!authorization?.startsWith('Bearer ')) throw new GatewayError('UNAUTHORIZED', 'Se requiere autorización administrativa.', 401);
  const check = await fetch(`https://identitytoolkit.googleapis.com/admin/v2/projects/${PROJECT}/config`, {
    headers: { Authorization: authorization }, signal: AbortSignal.timeout(10000)
  });
  if (!check.ok) throw new GatewayError('UNAUTHORIZED', 'La identidad no tiene acceso administrativo al proyecto.', 403);
}

async function rateLimit(request: Request, db: Firestore, uid?: string) {
  const ip = request.headers.get('x-forwarded-for')?.split(',').pop()?.trim() || 'unknown';
  const path = new URL(request.url).pathname;
  const checkingUsername = path.endsWith('/username-available');
  const bucket = checkingUsername ? 'usernameCheckRate_' : path.endsWith('/account') ? 'accountRate_'
    : path.endsWith('/delete-episode-thread') ? 'episodeThreadRate_'
    : path.endsWith('/community-comments') ? 'communityCommentsRate_'
    : path.endsWith('/suggest-username') ? 'usernameRate_' : 'rate_';
  const identity = path.endsWith('/community-comments') && uid ? uid : ip;
  const rateRef = db.doc('adminRuntime/' + bucket + (await hash(identity)).slice(0, 32));
  await db.runTransaction(async tx => {
    const rate = (await tx.get(rateRef)).data();
    const window = Math.floor(Date.now() / 60000);
    const count = rate?.window === window ? Number(rate.count || 0) : 0;
    if (count >= (checkingUsername ? 60 : 20)) throw new GatewayError('RATE_LIMITED', 'Demasiados intentos. Espera un minuto.', 429);
    tx.set(rateRef, { window, count: count + 1, expiresAt: new Date(Date.now() + 86400000) });
  });
}

Deno.serve(async request => {
  const path = new URL(request.url).pathname.split('/').filter(Boolean).pop();
  try {
    if (request.method === 'GET' && path === 'health') {
      const key = await loadCredential();
      if (!key) return response({ service: 'animerx-registration', version: VERSION, configured: false, ready: false });
      const { db } = services(key);
      const state = (await db.doc('adminRuntime/registration').get()).data();
      return response({ service: 'animerx-registration', version: VERSION, configured: true,
        ready: state?.source === 'supabase' && state?.ready === true && state?.acceptingRequests === true });
    }
    if (request.method !== 'POST') return response({ error: 'Método no permitido.' }, 405);
    if (path === 'bootstrap') {
      await adminToken(request);
      if (await loadCredential()) throw new GatewayError('ALREADY_CONFIGURED', 'La conexión ya está configurada. La rotación requiere acceso administrativo a Vault.', 409);
      const key = validateCredential((await body(request)).credential);
      const { auth } = services(key);
      await auth.listUsers(1); // Validate Firebase permissions before storing anything.
      await storeCredential(key);
      return response({ ok: true, configured: true, version: VERSION });
    }
    const authenticated = ['account', 'username-available', 'delete-account', 'delete-episode-thread', 'community-comments'];
    if (!['email', 'google', 'profile', 'suggest-username', ...authenticated].includes(path || '')) return response({ error: 'Ruta no encontrada.' }, 404);
    const data = await body(request);
    const key = await loadCredential();
    if (!key) throw new GatewayError('NOT_CONFIGURED', 'El registro está en mantenimiento. Inténtalo más tarde.', 503);
    const { auth, db } = services(key);
    if (authenticated.includes(path || '')) {
      if (typeof data.idToken !== 'string' || data.idToken.length > 12000) throw new GatewayError('UNAUTHORIZED', 'Se requiere iniciar sesión.', 401);
      let token;
      try { token = await auth.verifyIdToken(data.idToken); }
      catch { throw new GatewayError('UNAUTHORIZED', 'La sesión no es válida. Inicia sesión de nuevo.', 401); }
      const moderation = (await db.doc('adminModeration/' + token.uid).get()).data();
      if (path === 'delete-account') {
        requireRecentLogin(token);
        // A verified, recent original token can finish an interrupted deletion after revocation.
        if (!moderation?.deleting && !moderation?.deleted) await auth.verifyIdToken(data.idToken, true);
        const deletion = (async () => {
          for (let attempt = 0; ; attempt++) {
            try { await deleteAccount(db, auth, token.uid); return; }
            catch (error) {
              if (error instanceof GatewayError || attempt >= 2) throw error;
              await new Promise(resolve => setTimeout(resolve, (attempt + 1) * 1000));
            }
          }
        })();
        // Keep cleanup alive if Android clears local storage as soon as it receives the tombstone.
        const runtime = (globalThis as unknown as { EdgeRuntime?: { waitUntil: (job: Promise<unknown>) => void } }).EdgeRuntime;
        runtime?.waitUntil(deletion.catch(() => { console.error('Account cleanup requires retry'); }));
        await deletion;
        return response({ ok: true });
      }
      await auth.verifyIdToken(data.idToken, true);
      if (moderation?.banned || moderation?.deleted || moderation?.deleting) throw new GatewayError('ACCOUNT_UNAVAILABLE', 'La cuenta no está disponible.', 403);
      await rateLimit(request, db, token.uid);
      if (path === 'community-comments') {
        if (token.firebase.sign_in_provider === 'anonymous')
          throw new GatewayError('UNAUTHORIZED', 'Se requiere iniciar sesión.', 401);
        return response({ ok: true, ...await readCommunityComments(db, data) });
      }
      if (path === 'delete-episode-thread') {
        if (token.firebase.sign_in_provider === 'anonymous')
          throw new GatewayError('UNAUTHORIZED', 'Se requiere iniciar sesión.', 401);
        const cleanup = (async () => {
          for (let attempt = 0; ; attempt++) {
            try { await deleteEpisodeThread(db, token.uid, data); return; }
            catch (error) {
              if (error instanceof GatewayError || attempt >= 2) throw error;
              await new Promise(resolve => setTimeout(resolve, (attempt + 1) * 1000));
            }
          }
        })();
        const runtime = (globalThis as unknown as { EdgeRuntime?: { waitUntil: (job: Promise<unknown>) => void } }).EdgeRuntime;
        runtime?.waitUntil(cleanup.catch(() => { console.error('Episode thread cleanup requires retry'); }));
        await cleanup;
        return response({ ok: true });
      }
      if (path === 'username-available') return response({ ok: true, available: await usernameAvailable(db, token.uid, data.username), username: data.username });
      const updated = await updateAccount(db, token.uid, data);
      await auth.updateUser(token.uid, { displayName: updated.displayName });
      return response({ ok: true, ...updated });
    }
    if (path === 'suggest-username') {
      await rateLimit(request, db);
      const exclude = typeof data.exclude === 'string' ? data.exclude.slice(0, 20) : '';
      return response({ ok: true, username: await suggestUsername(db, exclude) });
    }
    if (path === 'profile') {
      if (typeof data.idToken !== 'string' || data.idToken.length > 12000) throw new GatewayError('UNAUTHORIZED', 'Se requiere iniciar sesión.', 401);
      let token;
      try { token = await auth.verifyIdToken(data.idToken, true); }
      catch { throw new GatewayError('UNAUTHORIZED', 'La sesión no es válida. Inicia sesión de nuevo.', 401); }
      const moderation = (await db.doc('adminModeration/' + token.uid).get()).data();
      if (moderation?.banned || moderation?.deleted || moderation?.deleting) throw new GatewayError('BANNED', 'La cuenta no está disponible.', 403);
      const account = await auth.getUser(token.uid);
      const username = await ensureUsername(db, token.uid, account.displayName || '', account.email, account.photoURL);
      return response({ ok: true, username });
    }

    let email: string, displayName: string, uid: string, operation: string;
    let authPassword: string | undefined, googleSub: string | undefined, photoURL: string | undefined;
    if (path === 'email') {
      const input = emailRequest(data);
      ({ email, displayName, authPassword } = input);
      uid = 'rxe-' + (await hash(email + ':' + input.requestId)).slice(0, 48);
      operation = input.requestId;
    } else {
      if (typeof data.idToken !== 'string' || data.idToken.length > 12000) throw new GatewayError('INVALID_INPUT', 'Token de Google inválido.');
      let payload;
      try { payload = (await jwtVerify(data.idToken, googleKeys, { issuer: ['https://accounts.google.com', 'accounts.google.com'], audience: GOOGLE_AUDIENCE, algorithms: ['RS256'] })).payload; }
      catch { throw new GatewayError('UNAUTHORIZED', 'No se pudo verificar tu cuenta de Google.', 401); }
      if (!payload.sub || payload.email_verified !== true || typeof payload.email !== 'string') throw new GatewayError('UNAUTHORIZED', 'Google debe verificar el correo de la cuenta.', 401);
      googleSub = payload.sub; email = payload.email.toLowerCase();
      const requestId = typeof data.requestId === 'string' ? data.requestId : '';
      if (!/^[0-9a-f-]{36}$/.test(requestId)) throw new GatewayError('INVALID_INPUT', 'Identificador de registro inválido.');
      displayName = typeof payload.name === 'string' ? payload.name.slice(0, 80) : '';
      photoURL = typeof payload.picture === 'string' && payload.picture.startsWith('https://') ? payload.picture : undefined;
      uid = 'rxg-' + (await hash(googleSub + ':' + requestId)).slice(0, 48); operation = 'google:' + googleSub + ':' + requestId;
      try {
        const existing = await auth.getUserByProviderUid('google.com', googleSub);
        if (existing.disabled) throw new GatewayError('BANNED', 'Tu cuenta está deshabilitada.', 403);
        await ensureUsername(db, existing.uid, existing.displayName || displayName, existing.email, existing.photoURL);
        return response({ ok: true, existing: true, uid: existing.uid });
      } catch (e) { if ((e as { code?: string }).code !== 'auth/user-not-found') throw e; }
    }
    const memberRef = db.collection('adminAdmissions').doc(uid);
    // Existing email accounts are never overwritten or automatically linked.
    let existing;
    try { existing = await auth.getUserByEmail(email); }
    catch (e) { if ((e as { code?: string }).code !== 'auth/user-not-found') throw e; }
    if (existing) {
      const member = (await memberRef.get()).data();
      if (existing.uid !== uid || member?.operation !== operation || !['reserved', 'active'].includes(member?.state)) {
        throw new GatewayError('ACCOUNT_EXISTS', 'Esta cuenta ya existe. Inicia sesión con su método original.', 409);
      }
      if (path === 'email' && existing.disabled) throw new GatewayError('BANNED', 'Tu cuenta está deshabilitada.', 403);
    }

    // Rate-limit attempted new registrations; no email, password, or token is logged.
    await rateLimit(request, db);
    const runtime = db.doc('adminRuntime/registration');
    if (!existing) {
      displayName = await db.runTransaction(async tx => {
        const [p, r, m] = await Promise.all([tx.get(db.doc('adminConfig/registration')), tx.get(runtime), tx.get(memberRef)]);
        const decision = admissionDecision(p.data(), r.data(), m.data(), operation);
        const username = await reserveUsername(db, tx, uid, m.get('username') || displayName, path === 'google' || !displayName);
        if (decision === 'existing') return username;
        tx.set(memberRef, { state: 'reserved', operation, provider: path, username, reservedAt: new Date().toISOString() });
        tx.update(runtime, { count: r.get('count') + 1, updatedAt: new Date().toISOString() });
        return username;
      }, { maxAttempts: 4 });
      try {
        existing = await auth.createUser({ uid, email, displayName, password: authPassword,
          emailVerified: path === 'google', disabled: path === 'google', photoURL });
      } catch (error) {
        // A known input/conflict error cannot have created this UID. Network failures
        // keep their reservation; automatically freeing them could oversubscribe.
        const code = (error as { code?: string }).code || '';
        if (['auth/email-already-exists', 'auth/invalid-password', 'auth/invalid-email'].includes(code)) {
          await db.runTransaction(async tx => {
            const usernameRef = db.doc('adminUsernames/' + displayName.toLowerCase());
            const [m, r, n] = await Promise.all([tx.get(memberRef), tx.get(runtime), tx.get(usernameRef)]);
            if (m.get('state') === 'reserved' && m.get('operation') === operation) {
              tx.set(memberRef, { state: 'cancelled', operation, updatedAt: new Date().toISOString() });
              tx.update(runtime, { count: Math.max(0, r.get('count') - 1) });
              if (n.get('uid') === uid) tx.delete(usernameRef);
            }
          });
        }
        throw error;
      }
    }
    const reservedName = (await memberRef.get()).get('username') || existing.displayName || displayName;
    displayName = await ensureUsername(db, uid, reservedName, email, photoURL);
    if (path === 'google' && googleSub) {
      await auth.updateUser(uid, { disabled: false, emailVerified: true,
        providerToLink: { providerId: 'google.com', uid: googleSub, email, displayName, photoURL } });
    }
    await memberRef.set({ state: 'active', operation, provider: path, updatedAt: new Date().toISOString() }, { merge: true });
    return response({ ok: true, uid });
  } catch (error) {
    if (error instanceof GatewayError) return response({ ok: false, code: error.code, error: error.message }, error.status);
    const code = (error as { code?: string }).code;
    if (code === 'auth/email-already-exists' || code === 'auth/uid-already-exists') return response({ ok: false, code: 'ACCOUNT_EXISTS', error: 'La cuenta ya existe. Inicia sesión.' }, 409);
    // Never log or return request bodies, tokens, credentials, or SDK error objects.
    return response({ ok: false, code: 'UNAVAILABLE', error: 'No se pudo completar el registro. Inténtalo de nuevo con los mismos datos.' }, 503);
  }
});
