import { initializeApp } from 'firebase-admin/app';
import { getFirestore } from 'firebase-admin/firestore';
import type { Auth } from 'firebase-admin/auth';
import { accountInput, deleteAccount, requireRecentLogin, updateAccount, usernameAvailable } from './account.ts';
import { ensureUsername } from './usernames.ts';
import { GatewayError } from './policy.ts';

function assert(value: unknown, message = 'Assertion failed'): asserts value { if (!value) throw new Error(message); }
function rejects(fn: () => unknown) { let denied = false; try { fn(); } catch (e) { denied = e instanceof GatewayError; } assert(denied); }
Deno.test('account input and recent login are validated on the server', () => {
  assert(accountInput({ username: 'Anime123', displayName: '  José Anime  ' }).displayName === 'José Anime');
  for (const username of ['', 'a b', 'a_b', 'José', 'x'.repeat(21)]) rejects(() => accountInput({ username, displayName: 'Name' }));
  for (const displayName of ['', ' ', 'x'.repeat(41), 'hidden\u200Bname', 'bad\nname']) rejects(() => accountInput({ username: 'Valid', displayName }));
  const now = Date.now(); requireRecentLogin({ auth_time: now / 1000 - 299 }, now);
  for (const auth_time of [now / 1000 - 301, NaN, now / 1000 + 61]) rejects(() => requireRecentLogin({ auth_time }, now));
});

Deno.test({ name: 'account rename is atomic, keeps personal data, and deletion is retryable and counted once',
  ignore: !Deno.env.get('FIRESTORE_EMULATOR_HOST'), sanitizeOps: false, sanitizeResources: false,
  fn: async () => {
    const host = Deno.env.get('FIRESTORE_EMULATOR_HOST') || ''; assert(/^127\.0\.0\.1:\d+$/.test(host));
    const db = getFirestore(initializeApp({ projectId: 'demo-anime-usernames' }, 'account-test'));
    db.settings({ host, ssl: false, preferRest: false });
    const suffix = crypto.randomUUID().replaceAll('-', '').slice(0, 8), alice = 'alice' + suffix, bob = 'bob' + suffix;
    for (const uid of [alice, bob]) {
      await db.doc('users/' + uid).set({ uid, username: uid, usernameKey: uid, displayName: uid, email: 'synthetic@example.invalid' });
      await db.doc('adminUsernames/' + uid).set({ uid, username: uid });
      await db.doc('adminAdmissions/' + uid).set({ state: 'active' });
      await db.doc('users/' + uid + '/data/favorites/items/one').set({ title: 'Preserve until deletion' });
    }
    const shared = 'New' + suffix;
    const raced = await Promise.allSettled([alice, bob].map(uid => updateAccount(db, uid, { username: shared, displayName: 'Nombre visible' })));
    assert(raced.filter(r => r.status === 'fulfilled').length === 1);
    const winner = raced[0].status === 'fulfilled' ? alice : bob;
    assert(await usernameAvailable(db, winner, shared)); assert(!await usernameAvailable(db, winner === alice ? bob : alice, shared));
    assert(!(await db.doc('adminUsernames/' + winner).get()).exists, 'Previous username released atomically');
    await updateAccount(db, winner, { username: shared.toUpperCase(), displayName: 'Nombre con espacios' });
    await ensureUsername(db, winner, 'fallback');
    assert((await db.doc('users/' + winner).get()).get('displayName') === 'Nombre con espacios', 'Profile repair preserves chosen display name');
    assert((await db.doc('users/' + winner + '/data/favorites/items/one').get()).get('title') === 'Preserve until deletion');
    assert((await db.doc('users/' + winner).get()).get('email') === 'synthetic@example.invalid');
    await db.doc('appFeedback/' + winner).set({ userId: winner, message: 'synthetic' });
    await db.doc('appFeedbackState/' + winner).set({ lastVersionCode: 13 });
    await db.doc('adminRuntime/episodePush/devices/' + winner).set({ uid: winner, token: 'synthetic' });
    await db.doc('adminRuntime/registration').set({ count: 2 });
    let attempts = 0;
    const auth = { revokeRefreshTokens: async () => {}, deleteUser: async () => {
      attempts++; if (attempts === 1) throw new Error('Synthetic transient Auth failure');
      if (attempts > 2) throw { code: 'auth/user-not-found' };
    } } as unknown as Auth;
    try { await deleteAccount(db, auth, winner); } catch { /* Retry the same tombstone, not a second admission. */ }
    assert((await db.doc('adminModeration/' + winner).get()).get('deleting') === true);
    let blocked = false; try { await updateAccount(db, winner, { username: shared, displayName: 'Resurrected' }); } catch { blocked = true; } assert(blocked);
    await deleteAccount(db, auth, winner); await deleteAccount(db, auth, winner);
    assert((await db.doc('adminModeration/' + winner).get()).get('deleted') === true);
    for (const path of ['users/' + winner, 'users/' + winner + '/data/favorites/items/one', 'appFeedback/' + winner,
      'appFeedbackState/' + winner, 'adminRuntime/episodePush/devices/' + winner]) assert(!(await db.doc(path).get()).exists, path);
    assert((await db.doc('adminRuntime/registration').get()).get('count') === 1);
    const retired = await db.doc('adminUsernames/' + shared.toLowerCase()).get();
    assert(retired.get('retired') === true && !retired.get('uid') && !retired.get('username'), 'Deleted username stays reserved without linking to the old UID');
    await db.terminate();
  }
});
