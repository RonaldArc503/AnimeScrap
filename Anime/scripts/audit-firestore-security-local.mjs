/** Reproduce AUDIT FINDINGS in an isolated LOCAL emulator, never production.
 * Expected success documents vulnerabilities in the captured deployed rules.
 * This is NOT a security regression suite asserting that the rules are safe.
 */
import assert from 'node:assert/strict';
import { writeFile } from 'node:fs/promises';

const host = process.env.FIRESTORE_EMULATOR_HOST;
if (!host || !/^(127\.0\.0\.1|localhost):\d+$/.test(host)) {
  throw new Error('FIRESTORE_EMULATOR_HOST must explicitly point to loopback');
}
const project = 'demo-anime-security-audit';
const base = `http://${host}/v1/projects/${project}/databases/(default)/documents`;
const results = [];
const fields = value => Object.fromEntries(Object.entries(value).map(([key, v]) =>
  [key, typeof v === 'boolean' ? { booleanValue: v } : { stringValue: String(v) }]));

async function request(path, method = 'GET', data, authorization) {
  const response = await fetch(`${base}/${path}`, {
    method,
    headers: { 'Content-Type': 'application/json', ...(authorization ? { Authorization: authorization } : {}) },
    body: data ? JSON.stringify({ fields: fields(data) }) : undefined,
    signal: AbortSignal.timeout(15000),
  });
  await response.arrayBuffer();
  return response.status;
}
async function seed(path, data) {
  assert.equal(await request(path, 'PATCH', data, 'Bearer owner'), 200, 'local admin seed failed');
}
async function check(name, expected, path, method, data, authorization) {
  const actual = await request(path, method, data, authorization);
  results.push({ name, expected, actual, matched: actual === expected });
  assert.equal(actual, expected, name);
}

await seed('users/audit-alice', { displayName: 'Synthetic Alice' });
await seed('users/audit-alice/data/favorites/items/synthetic', { title: 'Synthetic' });
await seed('users/audit-banned', { displayName: 'Synthetic banned user' });
await seed('adminModeration/audit-banned', { banned: true });
await seed('catalogo_audio/synthetic', { title: 'Synthetic', hasDub: false });
await seed('catalogo_metadata/synthetic', { title: 'Synthetic' });
await seed('global_catalog/synthetic', { source: 'synthetic' });
await seed('adminRuntime/securityAuditPrivate', { value: 'synthetic' });

await check('Anonymous reads another profile', 200, 'users/audit-alice');
await check('Anonymous modifies another profile', 200, 'users/audit-alice', 'PATCH', { displayName: 'Tampered' });
await check('Anonymous deletes another favorite', 200, 'users/audit-alice/data/favorites/items/synthetic', 'DELETE');
await check('Anonymous creates arbitrary user data', 200, 'users/audit-invented', 'PATCH', { displayName: 'Forged' });
await check('Ban guard denies modification of banned TARGET', 403, 'users/audit-banned', 'PATCH', { displayName: 'Tampered' });

// Unsigned emulator-only token: production Firebase never accepts this token.
const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
const now = Math.floor(Date.now() / 1000);
const token = `${encode({ alg: 'none', typ: 'JWT' })}.${encode({
  aud: project, iss: `https://securetoken.google.com/${project}`, sub: 'audit-banned',
  user_id: 'audit-banned', iat: now, exp: now + 3600,
  firebase: { identities: {}, sign_in_provider: 'custom' },
})}.`;
await check('Banned requester modifies unbanned TARGET', 200, 'users/audit-alice', 'PATCH',
  { displayName: 'Changed by banned identity' }, `Bearer ${token}`);
await check('Anonymous changes catalog metadata', 200, 'catalogo_metadata/synthetic', 'PATCH', { title: 'Forged' });
await check('Anonymous deletes catalog audio', 200, 'catalogo_audio/synthetic', 'DELETE');
await check('Anonymous changes shared calendar', 200, 'global_catalog/synthetic', 'PATCH', { source: 'Forged' });
await check('Anonymous forges feedback and admin status', 200, 'appFeedback/synthetic', 'PATCH', { userId: 'another-user', status: 'resolved' });
await check('Anonymous deletes feedback', 200, 'appFeedback/synthetic', 'DELETE');
await check('Anonymous changes feedback state', 200, 'appFeedbackState/audit-alice', 'PATCH', { version: 'Forged' });
await check('Admin config writes are denied', 403, 'adminConfig/registration', 'PATCH', { enabled: true });
await check('Moderation writes are denied', 403, 'adminModeration/audit-alice', 'PATCH', { banned: true });
await check('Private runtime reads are denied', 403, 'adminRuntime/securityAuditPrivate');

const output = { environment: 'loopback emulator only', project, productionWrites: false,
  meaning: 'Reproduces vulnerabilities in captured deployed rules; matching expectations does not mean secure',
  checks: results.length, results };
if (process.argv[2]) await writeFile(process.argv[2], JSON.stringify(output, null, 2) + '\n');
console.log(JSON.stringify(output, null, 2));
