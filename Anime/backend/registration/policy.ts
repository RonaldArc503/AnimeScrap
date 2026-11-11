export class GatewayError extends Error {
  constructor(public code: string, message: string, public status = 400) { super(message); }
}
export function admissionDecision(policy: Record<string, unknown> | undefined, runtime: Record<string, unknown> | undefined, member: Record<string, unknown> | undefined, operation: string) {
  if (!runtime?.ready || runtime.source !== 'supabase' || !runtime.acceptingRequests ||
      !Number.isSafeInteger(runtime.count) || Number(runtime.count) < 0) {
    throw new GatewayError('NOT_READY', 'El registro está en mantenimiento. Inténtalo más tarde.', 503);
  }
  if (!policy || typeof policy.enabled !== 'boolean' || typeof policy.capacityEnabled !== 'boolean' ||
      !Number.isSafeInteger(policy.maxUsers) || Number(policy.maxUsers) < 1) {
    throw new GatewayError('NOT_READY', 'No se pudo comprobar la política de registro.', 503);
  }
  if (!policy.enabled) throw new GatewayError('REGISTRATION_CLOSED', String(policy.message || 'Los registros están cerrados.'), 403);
  if (member && ['reserved', 'active'].includes(String(member.state))) {
    if (member.operation !== operation) throw new GatewayError('ACCOUNT_EXISTS', 'La cuenta ya existe o tiene un registro pendiente. Inicia sesión.', 409);
    return 'existing';
  }
  if (member?.state === 'deleted') throw new GatewayError('ACCOUNT_DELETED', 'Esta identidad fue eliminada. Contacta al administrador.', 403);
  if (policy.capacityEnabled && Number(runtime.count) >= Number(policy.maxUsers)) {
    throw new GatewayError('CAPACITY_REACHED', String(policy.message || 'Se alcanzó el máximo de usuarios.'), 403);
  }
  return 'reserve';
}
export function emailRequest(value: Record<string, unknown>) {
  const email = typeof value.email === 'string' ? value.email.trim().toLowerCase() : '';
  const displayName = typeof value.displayName === 'string' ? value.displayName : '';
  const authPassword = typeof value.authPassword === 'string' ? value.authPassword : '';
  const requestId = typeof value.requestId === 'string' ? value.requestId : '';
  if (displayName !== '' && !/^[A-Za-z0-9]{1,20}$/.test(displayName)) {
    throw new GatewayError('INVALID_USERNAME', 'El usuario solo permite letras A-Z y números, sin espacios, símbolos ni guiones. Máximo 20 caracteres.');
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) || email.length > 254 ||
      !/^[0-9a-f]{64}$/.test(authPassword) || !/^[0-9a-f-]{36}$/.test(requestId)) {
    throw new GatewayError('INVALID_INPUT', 'Revisa el correo, nombre y contraseña del registro.');
  }
  return { email, displayName, authPassword, requestId };
}
export async function hash(value: string) {
  return [...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value)))].map(b => b.toString(16).padStart(2, '0')).join('');
}
