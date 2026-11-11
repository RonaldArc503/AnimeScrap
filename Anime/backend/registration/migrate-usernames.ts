import { cert, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';
import { ensureUsername, generatedUsername, usernameSource, validUsername } from './usernames.ts';

// Dry-run by default. Credentials stay on the operator's machine.
const credentialPath = Deno.args[0];
const backupPath = Deno.args[1];
const apply = Deno.args.includes('--apply');
if (!credentialPath || !backupPath) throw new Error('Usage: migrate-usernames.ts <credential.json> <private-backup.json> [--apply]');
const key = JSON.parse(await Deno.readTextFile(credentialPath));
if (key.project_id !== 'animelatinorc') throw new Error('Unexpected Firebase project');
const app = initializeApp({ credential: cert(key), projectId: key.project_id });
const db = getFirestore(app); db.settings({ preferRest: true });
const auth = getAuth(app);
const accounts = [];
let cursor: string | undefined;
do {
  const page = await auth.listUsers(1000, cursor);
  accounts.push(...page.users);
  cursor = page.pageToken;
} while (cursor);
const profiles = await db.collection('users').get();
const byUid = new Map(accounts.map(account => [account.uid, account]));
const uids = new Set([...byUid.keys(), ...profiles.docs.map(doc => doc.id)]);
const ordered = [...uids].sort((a, b) => {
  const name = (uid: string) => profiles.docs.find(doc => doc.id === uid)?.get('displayName') || byUid.get(uid)?.displayName || '';
  return Number(validUsername(name(b))) - Number(validUsername(name(a))) || a.localeCompare(b);
});
const claimed = new Map((await db.collection('adminUsernames').get()).docs.map(doc => [doc.id, doc.get('uid')]));
const plan = [];
for (const uid of ordered) {
  const profile = profiles.docs.find(doc => doc.id === uid)?.data();
  const account = byUid.get(uid);
  const original = await usernameSource(profile, uid, account?.displayName || '');
  let username = original;
  let attempt = validUsername(original) ? 1 : 0;
  while (!validUsername(username) || (claimed.has(username.toLowerCase()) && claimed.get(username.toLowerCase()) !== uid)) {
    username = await generatedUsername(original, uid, attempt++);
  }
  claimed.set(username.toLowerCase(), uid);
  plan.push({ uid, username, previousProfile: profile || null, previousAuthDisplayName: account?.displayName || null });
}
if (apply) {
  await Deno.writeTextFile(backupPath, JSON.stringify({ project: key.project_id, at: new Date().toISOString(), plan }, null, 2), { createNew: true });
  for (const entry of plan) {
    const account = byUid.get(entry.uid);
    const username = await ensureUsername(db, entry.uid, account?.displayName || 'Usuario', account?.email, account?.photoURL);
    if (username !== entry.username) throw new Error('Concurrent name change; inspect backup and retry dry-run');
    if (account && account.displayName !== username) await auth.updateUser(entry.uid, { displayName: username });
  }
}
const checked: Record<string, unknown>[] = apply ? (await db.collection('users').get()).docs.map(doc => ({ ...doc.data(), uid: doc.id })) : [];
if (apply) {
  const keys = checked.map(profile => String(profile.username).toLowerCase());
  if (new Set(keys).size !== keys.length || checked.some(profile => !validUsername(profile.username) || profile.displayName !== profile.username)) throw new Error('Identity verification failed');
}
console.log(JSON.stringify({ applied: apply, accounts: accounts.length, profiles: profiles.size, identifiers: plan.length,
  renamedProfiles: plan.filter(entry => entry.previousProfile?.displayName !== entry.username).length, verified: checked.length }));
await db.terminate();
