import assert from 'node:assert/strict';

const host = process.env.FIRESTORE_EMULATOR_HOST;
assert.match(host || '', /^127\.0\.0\.1:\d+$/, 'Loopback emulator required');
const project = 'demo-anime-usernames';
const base = `http://${host}/v1/projects/${project}/databases/(default)/documents/`;
const fields = data => Object.fromEntries(Object.entries(data).map(([k, v]) => [k, typeof v === 'boolean' ? { booleanValue: v } : { stringValue: v }]));
const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
function token(uid) {
  const now = Math.floor(Date.now() / 1000);
  return `${encode({ alg: 'none', typ: 'JWT' })}.${encode({ aud: project, iss: `https://securetoken.google.com/${project}`, sub: uid,
    user_id: uid, iat: now, exp: now + 3600, firebase: { identities: {}, sign_in_provider: 'custom' } })}.`;
}
async function request(path, method, data, bearer) {
  const response = await fetch(base + path, { method, headers: { 'Content-Type': 'application/json', ...(bearer ? { Authorization: 'Bearer ' + bearer } : {}) },
    body: data ? JSON.stringify({ fields: fields(data) }) : undefined });
  await response.arrayBuffer();
  return response.status;
}
const identity = { uid: 'alice', displayName: 'Alice123', username: 'Alice123', usernameKey: 'alice123', legacyDisplayName: 'Alice_-', bannerUrl: 'old' };
assert.equal(await request('adminModeration/alice', 'PATCH', { banned: false, deleted: false, deleting: false }, 'owner'), 200);
assert.equal(await request('users/alice', 'PATCH', identity, 'owner'), 200);
assert.equal(await request('adminUsernames/alice123', 'PATCH', { uid: 'alice', username: 'Alice123' }, 'owner'), 200);
assert.equal(await request('users/alice', 'PATCH', { ...identity, bannerUrl: 'new' }, token('alice')), 200);
for (const field of ['uid', 'displayName', 'username', 'usernameKey', 'legacyDisplayName']) {
  assert.equal(await request('users/alice', 'PATCH', { ...identity, [field]: 'Tampered' }, token('alice')), 403, field);
}
assert.equal(await request('users/alice', 'PATCH', { ...identity, bannerUrl: 'attacked' }, token('bob')), 403);
assert.equal(await request('users/alice', 'PATCH', { ...identity, displayName: 'forged' }), 403);
assert.equal(await request('users/alice', 'DELETE', undefined, token('alice')), 403);
assert.equal(await request('users/forged', 'PATCH', { displayName: 'Alice123' }, token('alice')), 403);
assert.equal(await request('adminUsernames/alice123', 'PATCH', { uid: 'bob' }, token('bob')), 403);
assert.equal(await request('adminUsernames/alice123', 'GET', undefined, token('alice')), 403);
assert.equal(await request('adminUsernames/alice123', 'DELETE', undefined, token('alice')), 403);
assert.equal(await request('users/alice/data/favorites/items/test', 'PATCH', { title: 'Keep working' }, token('alice')), 200);
assert.equal(await request('adminModeration/alice', 'PATCH', { banned: true }, 'owner'), 200);
assert.equal(await request('users/alice', 'PATCH', identity, token('alice')), 403);
assert.equal(await request('adminModeration/alice', 'PATCH', { banned: true, deleting: true }, 'owner'), 200);
assert.equal(await request('users/alice/data/favorites/items/resurrected', 'PATCH', { title: 'Old queued write' }, token('alice')), 403);
assert.equal(await request('appFeedback/late', 'PATCH', { userId: 'alice', message: 'Queued report' }, token('alice')), 403);
assert.equal(await request('appFeedbackState/alice', 'PATCH', { lastVersionCode: '13' }, token('alice')), 403);
assert.equal(await request('adminModeration/alice', 'PATCH', { banned: true, deleted: true }, 'owner'), 200);
assert.equal(await request('adminModeration/alice', 'GET'), 200);
assert.equal(await request('users/alice/data/favorites/items/resurrected', 'PATCH', { title: 'Old queued write' }, token('alice')), 403);
console.log('Passed 23 Firestore rule checks (local emulator).');
