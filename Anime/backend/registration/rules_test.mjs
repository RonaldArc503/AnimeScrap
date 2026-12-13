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

const thread = 'episodeComments/canon_demo#ep_1/comments/';
const comment = thread + 'first';
const reply = comment + '/replies/first';
const vote = comment + '/likes/bob';
const uid = 'commenter';
const fullName = `projects/${project}/databases/(default)/documents/`;
const commentFields = (authorId, authorName, text, spoiler = false) =>
  fields({ authorId, authorName, text, spoiler });
const createdAt = [{ fieldPath: 'createdAt', setToServerValue: 'REQUEST_TIME' }];
const likes = integerValue => ({ integerValue: String(integerValue) });
const create = (path, data) => ({
  update: { name: fullName + path, fields: data },
  updateTransforms: createdAt,
  currentDocument: { exists: false }
});
const countUpdate = count => ({
  update: { name: fullName + comment, fields: { likes: likes(count) } },
  updateMask: { fieldPaths: ['likes'] }
});
async function commit(writes, bearer) {
  const url = base.replace(/documents\/$/, 'documents:commit');
  const response = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(bearer ? { Authorization: 'Bearer ' + bearer } : {}) },
    body: JSON.stringify({ writes })
  });
  const body = await response.text();
  if (response.status !== 200 && response.status !== 403) throw new Error(body);
  return response.status;
}

async function query(path, operation, body, bearer) {
  const parent = path ? base + path.replace('#', '%23') : base.slice(0, -1);
  const response = await fetch(parent + ':' + operation, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + bearer },
    body: JSON.stringify(body)
  });
  const result = await response.json();
  assert.equal(response.status, 200, JSON.stringify(result));
  return result;
}

assert.equal(await request('users/' + uid, 'PATCH', { username: 'Comentario123' }, 'owner'), 200);
const entry = { ...commentFields(uid, 'Comentario123', 'Episode discussion'), likes: likes(0) };
assert.equal(await commit([create(comment, entry)]), 403);
assert.equal(await commit([create(comment, { ...entry, authorName: { stringValue: 'FalseName' } })], token(uid)), 403);
assert.equal(await commit([create(comment, { ...entry, likes: likes(99) })], token(uid)), 403);
assert.equal(await commit([create(comment, entry)], token(uid)), 200);
assert.equal(await request(comment.replace('#', '%23'), 'GET'), 403);
assert.equal(await request(comment.replace('#', '%23'), 'GET', undefined, token('bob')), 200);
assert.equal(await commit([create(reply, commentFields('bob', 'Usuario', 'A spoiler', true))], token('bob')), 200);
assert.equal(await commit([create(thread + 'missing/replies/nope', commentFields('bob', 'Usuario', 'Orphan'))], token('bob')), 403);
assert.equal(await commit([countUpdate(1)], token('bob')), 403);
assert.equal(await commit([create(vote, {})], token('bob')), 403);
assert.equal(await commit([countUpdate(1), create(vote, {})], token(uid)), 403);
assert.equal(await commit([countUpdate(1), create(vote, {})], token('bob')), 200);
assert.equal(await commit([countUpdate(2)], token('bob')), 403);
assert.equal(await commit([{ delete: fullName + vote }], token('bob')), 403);
assert.equal(await commit([countUpdate(0), { delete: fullName + vote }], token('bob')), 200);
assert.equal(await commit([create(thread + 'second', { ...commentFields('alice', 'Alice123', 'Blocked'), likes: likes(0) })], token('alice')), 403);
const episode = 'episodeComments/canon_demo#ep_1';
const otherEpisode = 'episodeComments/canon_demo#ep_2';
assert.equal(await commit([create(thread + 'newer', entry)], token(uid)), 200);
assert.equal(await commit([create(otherEpisode + '/comments/first', entry)], token(uid)), 200);
assert.equal(await commit([create('episodeComments/canon_demo#ep_0/comments/first', entry)], token(uid)), 200);
assert.equal(await commit([countUpdate(1), create(vote, {})], token('bob')), 200);

const commentsFrom = [{ collectionId: 'comments' }];
const firstCommentOrderedBy = fieldPath => ({
  structuredQuery: { from: commentsFrom, orderBy: [{ field: { fieldPath }, direction: 'DESCENDING' }], limit: 1 }
});
const [mostRecent] = await query(episode, 'runQuery', firstCommentOrderedBy('createdAt'), token(uid));
assert.equal(mostRecent.document.name, fullName + thread + 'newer');
const [mostPopular] = await query(episode, 'runQuery', firstCommentOrderedBy('likes'), token(uid));
assert.equal(mostPopular.document.name, fullName + comment);
const countComments = {
  structuredAggregationQuery: { structuredQuery: { from: commentsFrom }, aggregations: [{ alias: 'total', count: {} }] }
};
const [firstCount] = await query(episode, 'runAggregationQuery', countComments, token(uid));
const [secondCount] = await query(otherEpisode, 'runAggregationQuery', countComments, token(uid));
assert.equal(firstCount.result.aggregateFields.total.integerValue, '2');
assert.equal(secondCount.result.aggregateFields.total.integerValue, '1');
console.log('Passed Firestore checks for publishing, replies, voting, sorting and separate episode threads.');

const avatarUrl = 'https://res.cloudinary.com/anime/image/upload/avatar.png';
const avatarFields = { authorAvatarUrl: { stringValue: avatarUrl } };
assert.equal(await request('users/' + uid, 'PATCH', { username: 'Comentario123', profileImageUrl: avatarUrl }, 'owner'), 200);
assert.equal(await commit([create(thread + 'avatar', { ...entry, ...avatarFields })], token(uid)), 200);
assert.equal(await commit([create(thread + 'wrong-avatar', { ...entry,
  authorAvatarUrl: { stringValue: 'https://res.cloudinary.com/anime/image/upload/other.png' }
})], token(uid)), 403);

const scrubFields = ['authorId', 'authorName', 'authorAvatarUrl', 'text', 'spoiler', 'likes', 'deleted'];
const scrub = {
  update: { name: fullName + comment, fields: { likes: likes(0), deleted: { booleanValue: true } } },
  updateMask: { fieldPaths: scrubFields }
};
const marker = 'adminRuntime/episodeCommentDeletion/episodes/canon_demo#ep_1/threads/first';
const pending = { update: { name: fullName + marker, fields: fields({ ownerId: uid, complete: false }) } };
const repliesQuery = { structuredQuery: { from: [{ collectionId: 'replies' }], limit: 4 } };
const [existingReply] = await query(comment, 'runQuery', repliesQuery, token(uid));
assert.equal(existingReply.document.name, fullName + reply);
assert.equal(await commit([scrub], token('bob')), 403);
assert.equal(await commit([scrub], token(uid)), 403);
assert.equal(await commit([{ delete: fullName + comment }], token(uid)), 403);
assert.equal(await commit([pending], token(uid)), 403);
assert.equal(await commit([{ delete: fullName + reply }], token(uid)), 403);

const ownReply = comment + '/replies/to-delete';
assert.equal(await commit([create(ownReply, commentFields('bob', 'Usuario', 'Own reply'))], token('bob')), 200);
assert.equal(await commit([{ delete: fullName + ownReply }], token('bob')), 200);
assert.equal(await request(ownReply.replace('#', '%23'), 'GET', undefined, token(uid)), 404);

assert.equal(await commit([scrub, pending], 'owner'), 200);
assert.equal(await request(reply.replace('#', '%23'), 'GET', undefined, token(uid)), 403);
assert.equal(await request(vote.replace('#', '%23'), 'GET', undefined, token('bob')), 403);
assert.equal(await request(marker.replace('#', '%23'), 'GET', undefined, token(uid)), 403);
assert.equal(await commit([create(comment + '/replies/after-delete',
  commentFields('bob', 'Usuario', 'Late reply'))], token('bob')), 403);
assert.equal(await commit([countUpdate(1), create(comment + '/likes/' + uid, {})], token(uid)), 403);
assert.equal(await commit([{ delete: fullName + comment }], 'owner'), 200);
assert.equal(await commit([create(comment, entry)], token(uid)), 403);
assert.equal(await request(reply.replace('#', '%23'), 'GET', undefined, token(uid)), 403);
console.log('Passed avatar, reply ownership and protected cascade checks.');

const targetThread = thread + 'newer';
const threadKey = 'canon_demo#ep_1|newer';
const noticePath = 'episodeReplyNotifications/' + uid + '/items/' + threadKey + '|notification1';
const notifiedReply = targetThread + '/replies/notification1';
const replyData = { ...commentFields('bob', 'Usuario', 'Sent to the comment author'), noticeOwner: { stringValue: uid } };
const noticeData = {
  ...fields({ episode: 'canon_demo#ep_1', thread: 'newer', reply: 'notification1', threadKey,
    title: 'Demo', url: 'https://jkanime.net/demo/1/', authorId: 'bob', authorName: 'Usuario',
    spoiler: false, preview: 'Sent to the comment author' }),
  number: likes(1)
};
const noticeUrl = noticePath.split('/').map(encodeURIComponent).join('/');
assert.equal(await commit([create(noticePath, noticeData)], token('bob')), 403);
assert.equal(await commit([create(notifiedReply, replyData)], token('bob')), 403);
assert.equal(await commit([create(notifiedReply, replyData), create(noticePath, {
  ...noticeData, preview: { stringValue: 'Forged preview' }
})], token('bob')), 403);
assert.equal(await commit([create(notifiedReply, replyData), create(noticePath, {
  ...noticeData, url: { stringValue: 'https://example.org/1/' }
})], token('bob')), 403);
assert.equal(await commit([create(notifiedReply, replyData), create(noticePath, noticeData)], token('bob')), 200);
assert.equal(await request(noticeUrl, 'GET', undefined, token(uid)), 200);
const noticeQuery = { structuredQuery: { from: [{ collectionId: 'items' }],
  orderBy: [{field:{fieldPath:'createdAt'}, direction:'DESCENDING'}], limit: 40 } };
const [inboxNotice] = await query('episodeReplyNotifications/' + uid, 'runQuery', noticeQuery, token(uid));
assert.equal(inboxNotice.document.name, fullName + noticePath);
assert.equal(await request(noticeUrl, 'GET', undefined, token('bob')), 403);
assert.equal(await request(noticeUrl, 'GET', undefined, token('cara')), 403);
assert.equal(await commit([{ delete: fullName + noticePath }], token('bob')), 403);
assert.equal(await commit([{ delete: fullName + notifiedReply }], token('bob')), 403);
assert.equal(await commit([{ delete: fullName + noticePath }, { delete: fullName + notifiedReply }], token('bob')), 200);
assert.equal(await request(noticeUrl, 'GET', undefined, token(uid)), 404);

assert.equal(await commit([create(notifiedReply, replyData), create(noticePath, noticeData)], token('bob')), 200);
assert.equal(await commit([{ delete: fullName + noticePath }], 'owner'), 200);
const missingNoticeDeletion = [{ delete: fullName + noticePath }, { delete: fullName + notifiedReply }];
assert.equal(await commit(missingNoticeDeletion, token('cara')), 403);
assert.equal(await commit([{ delete: fullName + noticePath.replace(`/${uid}/`, '/cara/') },
  { delete: fullName + notifiedReply }], token('bob')), 403);
assert.equal(await commit(missingNoticeDeletion, token('bob')), 200);
assert.equal(await request(notifiedReply.replace('#', '%23'), 'GET', undefined, token(uid)), 404);

const spoilerId = 'notice-spoiler';
const spoilerPath = 'episodeReplyNotifications/' + uid + '/items/' + threadKey + '|' + spoilerId;
const spoilerReply = targetThread + '/replies/' + spoilerId;
const spoilerData = { ...commentFields('bob', 'Usuario', 'Secret ending', true), noticeOwner: { stringValue: uid } };
const spoilerNotice = { ...noticeData, ...fields({ reply: spoilerId, spoiler: true, preview: '' }) };
assert.equal(await commit([create(spoilerReply, spoilerData),
  create(spoilerPath, { ...spoilerNotice, preview: { stringValue: 'Secret ending' } })], token('bob')), 403);
assert.equal(await commit([create(spoilerReply, spoilerData), create(spoilerPath, spoilerNotice)], token('bob')), 200);
console.log('Passed private reply notification checks, including spoofing, spoilers and atomic deletion.');

const legacyWithRoute = thread + 'with-route';
assert.equal(await commit([create(legacyWithRoute, { ...entry,
  ...fields({ episodeTitle: 'Demo', episodeUrl: 'https://animeav1.com/media/demo/1/' })
})], token(uid)), 200);
assert.equal(await commit([create(thread + 'bad-route', { ...entry,
  ...fields({ episodeTitle: 'Demo', episodeUrl: 'https://unrelated.example/1/' })
})], token(uid)), 403);

const recPath = 'communityRecommendations/' + uid + '~canon_demo';
const rec = { ...fields({
  authorId: uid, authorName: 'Comentario123', animeId: 'canon_demo', title: 'Demo',
  url: 'https://animeav1.com/media/demo/', poster: '', text: 'Una buena historia'
}) };
assert.equal(await commit([create(recPath, rec)]), 403);
assert.equal(await commit([create(recPath, rec)], token('bob')), 403);
assert.equal(await commit([create(recPath + '_wrong', rec)], token(uid)), 403);
assert.equal(await commit([create(recPath, { ...rec, url: { stringValue: 'https://unrelated.example/' } })], token(uid)), 403);
assert.equal(await commit([create(recPath, { ...rec, poster: { stringValue: 'https://unrelated.example/cover.jpg' } })], token(uid)), 403);
assert.equal(await commit([create(recPath, rec)], token(uid)), 200);
assert.equal(await request(recPath, 'GET'), 403);
assert.equal(await request(recPath, 'GET', undefined, token('bob')), 200);
assert.equal(await request(recPath, 'GET', undefined, token('alice')), 403);
assert.equal(await commit([{
  update: { name: fullName + recPath, fields: fields({ text: 'Override' }) },
  updateMask: { fieldPaths: ['text'] }, currentDocument: { exists: true }
}], token(uid)), 403);
const recommendationQuery = { structuredQuery: { from: [{ collectionId: 'communityRecommendations' }],
  orderBy: [{ field: { fieldPath: 'createdAt' }, direction: 'DESCENDING' }], limit: 21 } };
const [published] = await query('', 'runQuery', recommendationQuery, token('bob'));
assert.equal(published.document.name, fullName + recPath);
assert.equal(await commit([{ delete: fullName + recPath }], token('bob')), 403);
assert.equal(await commit([{ delete: fullName + recPath }], token(uid)), 200);
console.log('Passed community checks for compatible comments, publishing, bounded listing and ownership.');
