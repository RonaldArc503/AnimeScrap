import type { Firestore } from 'firebase-admin/firestore';
import type { Auth, DecodedIdToken } from 'firebase-admin/auth';
import { GatewayError } from './policy.ts';
import { validUsername } from './usernames.ts';

export function requireRecentLogin(token: Pick<DecodedIdToken, 'auth_time'>, now = Date.now()) {
  const age = now / 1000 - token.auth_time;
  if (!Number.isFinite(age) || age < -60 || age > 300)
    throw new GatewayError('RECENT_LOGIN_REQUIRED', 'Vuelve a verificar tu identidad para eliminar la cuenta.', 401);
}

export function accountInput(data: Record<string, unknown>) {
  if (!validUsername(data.username)) throw new GatewayError('INVALID_USERNAME', 'Usa de 1 a 20 letras A-Z y números, sin espacios ni símbolos.');
  const name = typeof data.displayName === 'string' ? data.displayName.trim() : '';
  if (!name || name.length > 40 || /[\p{Cc}\p{Cf}]/u.test(name))
    throw new GatewayError('INVALID_NAME', 'El nombre visible debe tener entre 1 y 40 caracteres, sin caracteres de control.');
  return { username: data.username, displayName: name };
}

export async function usernameAvailable(db: Firestore, uid: string, username: unknown) {
  if (!validUsername(username)) throw new GatewayError('INVALID_USERNAME', 'Usa de 1 a 20 letras A-Z y números, sin espacios ni símbolos.');
  const owner = await db.doc('adminUsernames/' + username.toLowerCase()).get();
  return !owner.exists || owner.get('uid') === uid;
}

export async function updateAccount(db: Firestore, uid: string, data: Record<string, unknown>) {
  const input = accountInput(data);
  await db.runTransaction(async tx => {
    const profile = db.doc('users/' + uid), moderation = db.doc('adminModeration/' + uid);
    const name = db.doc('adminUsernames/' + input.username.toLowerCase());
    const [user, restriction, owner] = await Promise.all([tx.get(profile), tx.get(moderation), tx.get(name)]);
    if (!user.exists || restriction.get('banned') || restriction.get('deleted') || restriction.get('deleting'))
      throw new GatewayError('ACCOUNT_UNAVAILABLE', 'La cuenta no está disponible.', 403);
    const previousKey = user.get('usernameKey') || String(user.get('username') || '').toLowerCase();
    const previous = previousKey && previousKey !== input.username.toLowerCase() ? db.doc('adminUsernames/' + previousKey) : null;
    const oldName = previous ? await tx.get(previous) : null;
    if (owner.exists && owner.get('uid') !== uid) throw new GatewayError('USERNAME_TAKEN', 'Este usuario ya está en uso. Elige otro.', 409);
    tx.set(name, { uid, username: input.username });
    tx.update(profile, { ...input, usernameKey: input.username.toLowerCase() });
    tx.set(db.doc('adminAdmissions/' + uid), { username: input.username }, { merge: true });
    if (previous && oldName?.get('uid') === uid) tx.delete(previous);
  });
  return input;
}

// Every phase is retryable. The tombstone blocks old clients before any data is removed.
export async function deleteAccount(db: Firestore, auth: Auth, uid: string) {
  const tombstone = db.doc('adminModeration/' + uid);
  await db.runTransaction(async tx => {
    const state = await tx.get(tombstone);
    if (state.get('deleted') || state.get('deleting')) return;
    if (state.get('banned')) throw new GatewayError('ACCOUNT_UNAVAILABLE', 'La cuenta no está disponible.', 403);
    tx.set(tombstone, { banned: true, deleting: true, deleted: false,
      reason: 'Has solicitado eliminar esta cuenta. Se están limpiando sus datos.', requestedAt: Date.now() });
  });
  try { await auth.revokeRefreshTokens(uid); }
  catch (e) { if ((e as { code?: string }).code !== 'auth/user-not-found') throw e; }
  await db.recursiveDelete(db.doc('users/' + uid));
  await db.recursiveDelete(db.doc('appFeedbackState/' + uid));
  const reservations = db.collection('adminUsernames').where('uid', '==', uid);
  for (const query of [db.collection('appFeedback').where('userId', '==', uid),
    db.collection('communityRecommendations').where('authorId', '==', uid),
    db.collection('adminRuntime/episodePush/devices').where('uid', '==', uid), reservations]) {
    // Bound each batch; account deletion must also work for large histories of feedback.
    while (true) {
      const records = await query.limit(200).get();
      if (records.empty) break;
      const batch = db.batch();
      records.docs.forEach(record => {
        if (query === reservations) batch.set(record.ref, { retired: true });
        else batch.delete(record.ref);
      });
      await batch.commit();
    }
  }
  try { await auth.deleteUser(uid); }
  catch (e) { if ((e as { code?: string }).code !== 'auth/user-not-found') throw e; }
  await db.runTransaction(async tx => {
    const memberRef = db.doc('adminAdmissions/' + uid), runtimeRef = db.doc('adminRuntime/registration');
    const [member, runtime] = await Promise.all([tx.get(memberRef), tx.get(runtimeRef)]);
    if (['active', 'reserved'].includes(member.get('state')) && Number.isSafeInteger(runtime.get('count')))
      tx.update(runtimeRef, { count: Math.max(0, runtime.get('count') - 1), updatedAt: new Date().toISOString() });
    // Retain only a non-personal admission marker and reserved usernames against impersonation.
    tx.set(memberRef, { state: 'deleted' });
    tx.set(tombstone, { banned: true, deleted: true, deleting: false, reason: 'Esta cuenta ha sido eliminada.', deletedAt: Date.now() });
  });
}
