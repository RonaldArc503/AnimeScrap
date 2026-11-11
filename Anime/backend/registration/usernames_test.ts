import { initializeApp } from 'firebase-admin/app';
import { getFirestore } from 'firebase-admin/firestore';
import { emailRequest, GatewayError, hash } from './policy.ts';
import { ensureUsername, generatedUsername, reserveUsername, suggestUsername, validUsername } from './usernames.ts';
import type { Firestore } from 'firebase-admin/firestore';

function assert(value: unknown, message = 'Assertion failed'): asserts value { if (!value) throw new Error(message); }

Deno.test('username validation rejects symbols, whitespace, hyphens and oversized values', () => {
  for (const value of ['Anime123', '123', 'a', 'a'.repeat(20)]) assert(validUsername(value));
  for (const value of ['', null, 'a-b', 'a_b', 'a.b', '@anime', 'a b', ' a', 'a ', 'a\n', 'José', '😀', 'a'.repeat(21)]) assert(!validUsername(value));
  const input = { email: 'test@example.invalid', displayName: 'Anime123', authPassword: 'a'.repeat(64), requestId: 'a'.repeat(36) };
  assert(emailRequest(input).displayName === 'Anime123');
  assert(emailRequest({ ...input, displayName: '' }).displayName === '', 'Empty username requests automatic generation');
  for (const displayName of ['a-b', 'a_b', ' a', 'a\n', 'a'.repeat(21)]) {
    let rejected = false;
    try { emailRequest({ ...input, displayName }); } catch (e) { rejected = e instanceof GatewayError && e.code === 'INVALID_USERNAME'; }
    assert(rejected);
  }
});

Deno.test('automatic usernames use readable words and stay short', async () => {
  assert(await generatedUsername('Key_Llave', 'key') === 'KeyLlave');
  assert(await generatedUsername('keno_star', 'keno') === 'kenostar');
  const variants = new Set<string>();
  for (let attempt = 0; attempt < 64; attempt++) {
    const generated = await generatedUsername('', 'same-uid', attempt);
    assert(/^[a-z]{6,16}$/.test(generated), 'Generated names contain words without random digits');
    assert(!variants.has(generated)); variants.add(generated);
    const withName = await generatedUsername('NombreMuyLargo_-😀', 'same-uid', attempt);
    assert(validUsername(withName) && withName.length <= 20);
  }
});

Deno.test('suggestions skip registered usernames and fail instead of returning an occupied name', async () => {
  const visited: string[] = [];
  const db = { doc: (path: string) => ({ get: async () => {
    visited.push(path);
    return { exists: visited.length === 1 };
  } }) } as unknown as Firestore;
  const username = await suggestUsername(db);
  assert(visited.length === 2 && visited[1] === 'adminUsernames/' + username.toLowerCase());
  assert(validUsername(username));
  const occupied = { doc: () => ({ get: async () => ({ exists: true }) }) } as unknown as Firestore;
  let rejected = false;
  try { await suggestUsername(occupied); } catch (error) { rejected = error instanceof GatewayError && error.code === 'UNAVAILABLE'; }
  assert(rejected, 'All occupied candidates must return an error');
});

Deno.test({ name: 'real Firestore transactions prevent concurrent duplicate names and migrate accounts idempotently',
  ignore: !Deno.env.get('FIRESTORE_EMULATOR_HOST'), sanitizeOps: false, sanitizeResources: false,
  fn: async () => {
    const host = Deno.env.get('FIRESTORE_EMULATOR_HOST') || '';
    assert(/^127\.0\.0\.1:\d+$/.test(host), 'Local emulator required');
    const db = getFirestore(initializeApp({ projectId: 'demo-anime-usernames' }, 'usernames-test'));
    db.settings({ host, ssl: false, preferRest: false });
    const suffix = crypto.randomUUID().replaceAll('-', '').slice(0, 8);
    const name = 'Concurrent' + suffix;
    const results = await Promise.allSettled(Array.from({ length: 8 }, (_, i) =>
      db.runTransaction(tx => reserveUsername(db, tx, 'test' + i + suffix, i % 2 ? name.toUpperCase() : name))));
    assert(results.filter(r => r.status === 'fulfilled').length === 1, 'Exactly one account can reserve the name');
    for (const result of results) if (result.status === 'rejected') assert(result.reason.code === 'USERNAME_TAKEN');
    const index = (await db.doc('adminUsernames/' + name.toLowerCase()).get()).data()!;
    assert(await db.runTransaction(tx => reserveUsername(db, tx, index.uid, index.username)) === index.username);
    const legacyUid = 'legacy' + suffix;
    await db.doc('users/' + legacyUid).set({ displayName: 'José_-😀', bannerUrl: 'keep', preferences: { autoPlay: false } });
    const generated = await ensureUsername(db, legacyUid, 'Fallback');
    assert(validUsername(generated));
    assert(await ensureUsername(db, legacyUid, 'Changed') === generated, 'Migration must be stable');
    const legacy = (await db.doc('users/' + legacyUid).get()).data()!;
    assert(legacy.legacyDisplayName === 'José_-😀' && legacy.displayName === generated && legacy.bannerUrl === 'keep' && legacy.preferences.autoPlay === false);
    const collisionUid = 'collision' + suffix;
    await db.doc('users/' + collisionUid).set({ displayName: name.toLowerCase() });
    assert((await ensureUsername(db, collisionUid, '')).toLowerCase() !== name.toLowerCase());
    const oldUid = 'old' + suffix;
    const shortName = 'Key' + suffix;
    const oldName = shortName + (await hash(oldUid + ':0')).slice(0, 16);
    await db.doc('users/' + oldUid).set({ displayName: oldName, username: oldName, legacyDisplayName: 'Key_' + suffix });
    assert(await ensureUsername(db, oldUid, '') === shortName, 'Previously generated hex identifiers must be repaired');
    const otherUid = 'other' + suffix;
    await db.doc('users/' + otherUid).set({ displayName: 'Key_' + suffix });
    const otherName = await ensureUsername(db, otherUid, '');
    assert(otherName.startsWith(shortName) && /^[a-z]+$/.test(otherName.slice(shortName.length)), 'A collision adds a readable word');
    const emptyUid = 'empty' + suffix;
    assert(/^[a-z]{6,16}$/.test(await ensureUsername(db, emptyUid, '')), 'Missing names use two words');
    const caseUid = 'case' + suffix;
    await db.doc('users/' + caseUid).set({ displayName: 'Unique' + suffix });
    assert(await ensureUsername(db, caseUid, '') === 'Unique' + suffix, 'Valid unique names stay unchanged');
    const suggestion = await suggestUsername(db);
    assert(validUsername(suggestion) && !(await db.doc('adminUsernames/' + suggestion.toLowerCase()).get()).exists);
    const nextSuggestion = await suggestUsername(db, suggestion);
    assert(nextSuggestion !== suggestion);
    await db.runTransaction(tx => reserveUsername(db, tx, 'suggested' + suffix, suggestion));
    let duplicateRejected = false;
    try { await db.runTransaction(tx => reserveUsername(db, tx, 'late' + suffix, suggestion)); }
    catch (error) { duplicateRejected = error instanceof GatewayError && error.code === 'USERNAME_TAKEN'; }
    assert(duplicateRejected, 'A suggestion claimed by another account must be rejected at signup');
    await db.terminate();
  }
});
