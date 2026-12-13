import { FieldPath, Timestamp, type Firestore } from 'firebase-admin/firestore';
import { GatewayError } from './policy.ts';

const PAGE_SIZE = 20;
const THREAD_PATH = /^episodeComments\/(canon_[a-z0-9_]{1,100}#ep_(0|[1-9][0-9]{0,9}))\/comments\/([A-Za-z0-9_-]{1,128})$/;

function parseCursor(value: unknown) {
  if (value == null) return null;
  if (typeof value !== 'string') throw new GatewayError('INVALID_INPUT', 'Página no válida.');
  const [seconds, nanos, path, extra] = value.split('|');
  if (!/^\d{1,12}$/.test(seconds) || !/^\d{1,9}$/.test(nanos) || !path || extra !== undefined ||
      path.length > 1200 || !/^(?:[^/]+\/[^/]+\/)*comments\/[^/]+$/.test(path) ||
      Number(seconds) > 253402300799) {
    throw new GatewayError('INVALID_INPUT', 'Página no válida.');
  }
  return { time: new Timestamp(Number(seconds), Number(nanos)), path };
}

export async function readCommunityComments(db: Firestore, input: Record<string, unknown>) {
  const cursor = parseCursor(input.cursor);
  let query = db.collectionGroup('comments')
    .where('createdAt', '>=', new Timestamp(0, 0))
    .where(FieldPath.documentId(), '>=', db.doc('episodeComments/canon_'))
    .where(FieldPath.documentId(), '<', db.doc('episodeComments/canon_\uf8ff'))
    .orderBy('createdAt', 'desc').orderBy(FieldPath.documentId(), 'desc');
  if (cursor) query = query.startAfter(cursor.time, db.doc(cursor.path));
  const result = await query.limit(PAGE_SIZE + 1).get();
  const page = result.docs.slice(0, PAGE_SIZE);
  const entries = page.flatMap(doc => {
    const path = THREAD_PATH.exec(doc.ref.path);
    const data = doc.data();
    const number = path ? Number(path[2]) : -1;
    if (!path || number > 2147483647 || data.deleted === true ||
        !(data.createdAt instanceof Timestamp) || typeof data.text !== 'string') return [];
    const title = typeof data.episodeTitle === 'string' && data.episodeTitle.trim()
      ? data.episodeTitle.trim().slice(0, 200) : path[1].slice(6).split('#ep_')[0].replaceAll('_', ' ');
    return [{
      episode: path[1], thread: path[3], number, title,
      url: typeof data.episodeUrl === 'string' ? data.episodeUrl : '',
      author: typeof data.authorName === 'string' ? data.authorName.slice(0, 40) : 'Usuario',
      text: data.spoiler === true ? '' : data.text.slice(0, 1000),
      spoiler: data.spoiler === true,
      likes: typeof data.likes === 'number' ? Math.max(0, data.likes) : 0,
      createdAt: data.createdAt.toMillis(),
    }];
  });
  const last = page.at(-1);
  const date = last?.get('createdAt');
  const next = result.size > PAGE_SIZE && last && date instanceof Timestamp
    ? [date.seconds, date.nanoseconds, last.ref.path].join('|') : null;
  return { entries, next };
}
