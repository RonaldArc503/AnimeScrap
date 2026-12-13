import { initializeApp } from 'firebase-admin/app';
import { getFirestore, Timestamp } from 'firebase-admin/firestore';
import { readCommunityComments } from './community-comments.ts';

function assert(condition: unknown, message: string): asserts condition {
  if (!condition) throw new Error(message);
}

Deno.test({
  name: 'Community paginates original threads and keeps spoilers, deleted threads and unrelated comments out of previews',
  ignore: !Deno.env.get('FIRESTORE_EMULATOR_HOST'),
  sanitizeOps: false, sanitizeResources: false,
  fn: async () => {
    const host = Deno.env.get('FIRESTORE_EMULATOR_HOST') || '';
    assert(/^127\.0\.0\.1:\d+$/.test(host), 'Loopback emulator required');
    const db = getFirestore(initializeApp({ projectId: 'demo-anime-community' }));
    db.settings({ host, ssl: false });
    const roots = db.collection('episodeComments').doc('canon_anime_clasico#ep_4').collection('comments');
    const time = Timestamp.fromMillis(1_700_000_000_000);
    const newer = Timestamp.fromMillis(1_700_000_001_000);
    const batch = db.batch();
    const refs = Array.from({ length: 22 }, (_, i) => roots.doc('thread_' + String(i).padStart(2, '0')));
    for (const ref of refs) batch.set(ref, { authorName: 'Sofi', text: 'Comentario', likes: 4, createdAt: time });
    batch.set(roots.doc('spoiler'), { text: 'Final secreto', spoiler: true, createdAt: newer,
      episodeTitle: 'Anime clásico', episodeUrl: 'https://animeav1.com/media/anime-clasico/4/' });
    batch.set(roots.doc('removed'), { text: 'Eliminado', deleted: true, createdAt: newer });
    const unrelated = db.doc('privateData/test/comments/secret');
    batch.set(unrelated, { text: 'Privado', createdAt: newer });
    try {
      await batch.commit();
      const first = await readCommunityComments(db, {});
      assert(first.next, 'Missing next cursor');
      assert(first.entries[0]?.thread === 'spoiler' && first.entries[0].text === ''
        && first.entries[0].spoiler && first.entries[0].title === 'Anime clásico', 'Spoiler preview leaked or lost context');
      await db.doc(first.next.split('|')[2]).delete();
      const second = await readCommunityComments(db, { cursor: first.next });
      assert(second.next === null, 'Unexpected extra page');
      const entries = [...first.entries, ...second.entries];
      assert(entries.length === 23 && new Set(entries.map(entry => entry.thread)).size === 23, 'Lost or duplicated threads');
      assert(entries.every(entry => entry.episode === 'canon_anime_clasico#ep_4' && entry.number === 4), 'Unexpected thread path');
      assert(entries.some(entry => entry.title === 'anime clasico' && entry.likes === 4), 'Legacy entry missing');
    } finally {
      const cleanup = db.batch().delete(unrelated).delete(roots.doc('spoiler')).delete(roots.doc('removed'));
      for (const ref of refs) cleanup.delete(ref);
      await cleanup.commit();
      await db.terminate();
    }
  }
});
