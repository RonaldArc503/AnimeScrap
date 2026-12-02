import type { Firestore } from 'firebase-admin/firestore';
import { GatewayError } from './policy.ts';

export async function deleteEpisodeThread(db: Firestore, uid: string, input: Record<string, unknown>) {
  const episode = input.episode;
  const comment = input.comment;
  if (typeof episode !== 'string' || !/^canon_[a-z0-9_]{1,100}#ep_(0|[1-9][0-9]{0,9})$/.test(episode) ||
      typeof comment !== 'string' || !/^[A-Za-z0-9_-]{1,128}$/.test(comment)) {
    throw new GatewayError('INVALID_INPUT', 'El identificador del comentario no es válido.');
  }

  const thread = db.doc('episodeComments/' + episode + '/comments/' + comment);
  const deletion = db.doc('adminRuntime/episodeCommentDeletion/episodes/' + episode + '/threads/' + comment);
  const mustDelete = await db.runTransaction(async tx => {
    const [entry, job] = await Promise.all([tx.get(thread), tx.get(deletion)]);
    if (job.get('complete') === true || (!job.exists && !entry.exists)) return false;
    const owner = job.exists ? job.get('ownerId') : entry.get('authorId');
    if (owner !== uid) throw new GatewayError('FORBIDDEN', 'Solo el autor puede eliminar el comentario.', 403);
    if (!job.exists) {
      // Hide the thread and freeze replies and votes before deleting descendants.
      tx.set(deletion, { ownerId: uid, complete: false });
      const createdAt = entry.get('createdAt') ?? entry.createTime;
      tx.set(thread, { createdAt, likes: 0, deleted: true });
    }
    return true;
  });
  if (!mustDelete) return;

  const notices = db.collection('episodeReplyNotifications').doc(uid).collection('items')
    .where('threadKey', '==', episode + '|' + comment);
  while (true) {
    const page = await notices.limit(200).get();
    if (page.empty) break;
    const batch = db.batch();
    page.docs.forEach(doc => batch.delete(doc.ref));
    await batch.commit();
  }
  await db.recursiveDelete(thread);
  // Reserve the ID without storing any user details. Concurrent retries must not delete a reused ID.
  await deletion.set({ complete: true });
}
