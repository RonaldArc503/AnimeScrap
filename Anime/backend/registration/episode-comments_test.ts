import { initializeApp } from 'firebase-admin/app';
import { getFirestore } from 'firebase-admin/firestore';
import type { Firestore } from 'firebase-admin/firestore';
import { deleteEpisodeThread } from './episode-comments.ts';
import { GatewayError } from './policy.ts';

function assert(value: unknown, message = 'Assertion failed'): asserts value {
  if (!value) throw new Error(message);
}

async function rejects(operation: Promise<unknown>, code?: string) {
  try {
    await operation;
  } catch (error) {
    if (code) assert(error instanceof GatewayError && error.code === code, 'Unexpected error');
    return;
  }
  throw new Error('Operation should fail');
}

Deno.test({
  name: 'only the author can remove the full thread, and cleanup resumes after a partial failure',
  ignore: !Deno.env.get('FIRESTORE_EMULATOR_HOST'),
  sanitizeOps: false, sanitizeResources: false,
  fn: async () => {
    const host = Deno.env.get('FIRESTORE_EMULATOR_HOST') || '';
    assert(/^127\.0\.0\.1:\d+$/.test(host), 'Loopback emulator required');
    const db = getFirestore(initializeApp({ projectId: 'demo-anime-usernames' }, 'episode-comments-test'));
    db.settings({ host, ssl: false, preferRest: false });
    const episode = 'canon_' + crypto.randomUUID().replaceAll('-', '') + '#ep_2';
    const comment = 'parent';
    const input = { episode, comment };
    const thread = db.doc('episodeComments/' + episode + '/comments/' + comment);
    const other = db.doc('episodeComments/' + episode + '/comments/other');
    const reply = thread.collection('replies').doc('reply');
    const nested = reply.collection('replies').doc('nested');
    const vote = thread.collection('likes').doc('bob');
    const inbox = db.collection('episodeReplyNotifications').doc('alice').collection('items');
    const notice = inbox.doc('delete-with-thread');
    const otherNotice = inbox.doc('keep');

    const deletion = db.doc('adminRuntime/episodeCommentDeletion/episodes/' + episode + '/threads/' + comment);
    try {
      await Promise.all([
        thread.set({ authorId: 'alice', authorName: 'Alice', text: 'Legacy parent without createdAt', likes: 1 }),
        other.set({ authorId: 'bob', text: 'Untouched' }),
        reply.set({ authorId: 'bob', text: 'Reply' }),
        nested.set({ authorId: 'cara', text: 'Nested reply' }),
        vote.set({ createdAt: new Date() }),
        notice.set({ threadKey: episode + '|' + comment }),
        otherNotice.set({ threadKey: episode + '|other' }),
      ]);

      await rejects(deleteEpisodeThread(db, 'bob', input), 'FORBIDDEN');
      await rejects(deleteEpisodeThread(db, 'alice', { ...input, comment: '../other' }), 'INVALID_INPUT');
      assert((await thread.get()).exists && !(await deletion.get()).exists);

      const interrupted = new Proxy(db, {
        get(target, property) {
          if (property === 'recursiveDelete') return async () => {
            const tombstone = await thread.get();
            assert(tombstone.get('deleted') === true && tombstone.get('createdAt'), 'Legacy parent must be hidden');
            await thread.delete();
            throw new Error('Simulated interruption after removing the parent');
          };
          const member = Reflect.get(target, property, target);
          return typeof member === 'function' ? member.bind(target) : member;
        },
      }) as Firestore;
      await rejects(deleteEpisodeThread(interrupted, 'alice', input));
      assert(!(await thread.get()).exists && (await nested.get()).exists);
      assert((await deletion.get()).get('ownerId') === 'alice');
      await rejects(deleteEpisodeThread(db, 'bob', input), 'FORBIDDEN');

      await deleteEpisodeThread(db, 'alice', input);
      await deleteEpisodeThread(db, 'alice', input);
      for (const removed of [thread, reply, nested, vote, notice]) assert(!(await removed.get()).exists, removed.path);
      assert((await other.get()).exists && (await otherNotice.get()).exists, 'Other threads must be preserved');
      const marker = await deletion.get();
      assert(marker.get('complete') === true && !marker.get('ownerId'), 'Completed marker must contain no user data');
    } finally {
      await db.terminate();
    }
  },
});
