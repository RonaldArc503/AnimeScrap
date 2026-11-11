import { cert, getApps, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';
export const PROJECT = 'animelatinorc';
export type ServiceCredential = { type: string; project_id: string; private_key: string; client_email: string };
export function validateCredential(value: unknown): ServiceCredential {
  const key = value as ServiceCredential;
  if (!key || key.type !== 'service_account' || key.project_id !== PROJECT ||
      !key.private_key?.includes('BEGIN PRIVATE KEY') || !key.client_email?.endsWith('.iam.gserviceaccount.com')) throw new Error('INVALID_SERVICE_CREDENTIAL');
  return key;
}
export function services(key: ServiceCredential) {
  validateCredential(key);
  const app = getApps()[0] || initializeApp({ credential: cert({ projectId: key.project_id, clientEmail: key.client_email, privateKey: key.private_key }), projectId: PROJECT });
  const db = getFirestore(app);
  // Use HTTP/1 REST in Deno rather than Node's native HTTP/2 gRPC channel.
  if (!getApps().some(a => (a as unknown as { restConfigured?: boolean }).restConfigured)) {
    db.settings({ preferRest: true });
    (app as unknown as { restConfigured: boolean }).restConfigured = true;
  }
  return { auth: getAuth(app), db };
}
