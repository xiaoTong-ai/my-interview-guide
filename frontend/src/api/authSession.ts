let csrfToken: string | null = null;

export const AUTH_EXPIRED_EVENT = 'interview:auth-expired';

export function setCsrfToken(token: string | null) {
  csrfToken = token;
}

export function authHeaders(): Record<string, string> {
  return csrfToken ? { 'X-CSRF-Token': csrfToken } : {};
}

export function notifyAuthExpired() {
  setCsrfToken(null);
  window.dispatchEvent(new Event(AUTH_EXPIRED_EVENT));
}

