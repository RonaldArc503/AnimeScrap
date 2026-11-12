import type { Firestore, Transaction } from 'firebase-admin/firestore';
import { GatewayError, hash } from './policy.ts';

export function validUsername(value: unknown): value is string {
  return typeof value === 'string' && /^[A-Za-z0-9]{1,20}$/.test(value);
}

const NOUNS = ['gato', 'pato', 'lobo', 'zorro', 'tigre', 'panda', 'koala', 'ninja', 'dragon', 'halcon', 'cuervo', 'conejo', 'titan', 'mapache', 'samurai', 'fenix', 'buho', 'oso', 'leon', 'aguila', 'ciervo', 'erizo', 'delfin', 'nutria', 'castor', 'pantera', 'gaviota', 'tortuga', 'puma', 'lince', 'gecko', 'tejon'];
const WORDS = ['lunar', 'solar', 'veloz', 'azul', 'rojo', 'bravo', 'feliz', 'sereno', 'agil', 'noble', 'sabio', 'audaz', 'libre', 'dorado', 'celeste', 'valiente', 'verde', 'violeta', 'dulce', 'firme', 'calmado', 'salvaje', 'marino', 'fugaz', 'cobalto', 'plateado', 'nocturno', 'estelar', 'ligero', 'magico', 'epico', 'genial'];

export async function generatedUsername(name: string, uid: string, attempt = 0) {
  const base = name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^A-Za-z0-9]/g, '').slice(0, 12);
  const seed = parseInt((await hash(uid)).slice(0, 8), 16);
  if (base && attempt === 0) return base;
  if (base && attempt <= WORDS.length) return base + WORDS[(seed + attempt - 1) % WORDS.length];
  const offset = base ? attempt - WORDS.length - 1 : attempt;
  return NOUNS[(seed + offset) % NOUNS.length] + WORDS[(Math.floor(seed / NOUNS.length) + Math.floor(offset / NOUNS.length)) % WORDS.length];
}

export async function usernameSource(profile: Record<string, unknown> | undefined, uid: string, fallback: string) {
  const previous = String(profile?.username || profile?.displayName || '');
  const oldSuffix = (await hash(uid + ':0')).slice(0, 16);
  if (profile?.legacyDisplayName && previous.endsWith(oldSuffix)) return String(profile.legacyDisplayName);
  return validUsername(profile?.username) ? profile.username : String(profile?.legacyDisplayName || profile?.displayName || fallback || '');
}

export async function suggestUsername(db: Firestore, exclude = '') {
  const seed = crypto.randomUUID();
  for (let attempt = 0; attempt < 64; attempt++) {
    const username = await generatedUsername('', seed, attempt);
    if (username.toLowerCase() === exclude.toLowerCase()) continue;
    if (!(await db.doc('adminUsernames/' + username.toLowerCase()).get()).exists) return username;
  }
  throw new GatewayError('UNAVAILABLE', 'No se pudo encontrar un usuario disponible. Inténtalo de nuevo.', 503);
}

// The lower-case document ID makes competing registrations contend on one record.
export async function reserveUsername(db: Firestore, tx: Transaction, uid: string, name: string, automatic = false) {
  if (!automatic && !validUsername(name)) throw new GatewayError('INVALID_USERNAME', 'El usuario solo permite letras A-Z y números, sin espacios, símbolos ni guiones. Máximo 20 caracteres.');
  for (let attempt = 0; attempt < 64; attempt++) {
    const username = attempt === 0 && validUsername(name) ? name : await generatedUsername(name, uid, attempt);
    const ref = db.doc('adminUsernames/' + username.toLowerCase());
    const owner = await tx.get(ref);
    if (!owner.exists || owner.get('uid') === uid) {
      tx.set(ref, { uid, username });
      return username;
    }
    if (!automatic) throw new GatewayError('USERNAME_TAKEN', 'Este usuario ya está en uso. Elige otro.', 409);
  }
  throw new GatewayError('UNAVAILABLE', 'No se pudo asignar un usuario único. Inténtalo de nuevo.', 503);
}

export async function ensureUsername(db: Firestore, uid: string, fallback: string, email?: string, photoURL?: string) {
  return db.runTransaction(async tx => {
    const ref = db.doc('users/' + uid);
    const [current, moderation] = await Promise.all([tx.get(ref), tx.get(db.doc('adminModeration/' + uid))]);
    if (moderation.get('banned') || moderation.get('deleted') || moderation.get('deleting'))
      throw new GatewayError('ACCOUNT_UNAVAILABLE', 'La cuenta no está disponible.', 403);
    const profile = current.data();
    const name = await usernameSource(profile, uid, fallback);
    const username = await reserveUsername(db, tx, uid, name, true);
    const data: Record<string, unknown> = { uid, username, usernameKey: username.toLowerCase(),
      displayName: validUsername(profile?.username) && profile?.displayName ? profile.displayName : username };
    if (email) data.email = email;
    if (!profile?.createdAt) data.createdAt = Date.now();
    if (!profile?.lastLoginAt) data.lastLoginAt = Date.now();
    if (photoURL && !profile?.profileImageUrl) data.profileImageUrl = photoURL;
    if (!validUsername(profile?.username) && profile?.displayName && profile.displayName !== username && !profile.legacyDisplayName) data.legacyDisplayName = profile.displayName;
    tx.set(ref, data, { merge: true });
    return username;
  });
}
