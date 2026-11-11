import { validateCredential, type ServiceCredential } from './firebase.ts';
import { GatewayError } from './policy.ts';
async function rpc(name: string, data: unknown = {}) {
  const url = Deno.env.get('SUPABASE_URL');
  const role = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY');
  if (!url || !role) throw new GatewayError('NOT_CONFIGURED', 'Servicio no configurado.', 503);
  const response = await fetch(`${url}/rest/v1/rpc/${name}`, { method: 'POST',
    headers: { apikey: role, Authorization: `Bearer ${role}`, 'Content-Type': 'application/json' }, body: JSON.stringify(data), signal: AbortSignal.timeout(10000) });
  if (!response.ok) throw new GatewayError('VAULT_UNAVAILABLE', 'No se pudo acceder a la configuración privada.', 503);
  return response.json();
}
let cached: ServiceCredential | undefined;
let validUntil = 0;
export async function loadCredential(): Promise<ServiceCredential | null> {
  if (cached && Date.now() < validUntil) return cached;
  const secret = await rpc('animerx_read_firebase_credential');
  if (!secret) return null;
  cached = validateCredential(JSON.parse(secret)); validUntil = Date.now() + 300000;
  return cached;
}
export async function storeCredential(key: ServiceCredential) {
  await rpc('animerx_store_firebase_credential', { credential: key });
  cached = key; validUntil = Date.now() + 300000;
}
