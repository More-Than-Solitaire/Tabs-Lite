/**
 * Which failures are worth a Sentry issue, and how pages are named in Sentry. Kept free of the SDK
 * so it can be tested.
 */

/** Firebase error codes for failures that aren't bugs: offline, or the user closed a popup */
const EXPECTED_CODES = new Set([
  'unavailable',
  'cancelled',
  'auth/network-request-failed',
  'auth/popup-closed-by-user',
  'auth/cancelled-popup-request',
  'auth/user-cancelled',
]);

/** What browsers say when a request or a lazily loaded chunk couldn't be fetched */
const NETWORK_MESSAGES = [
  'failed to fetch',
  'networkerror when attempting to fetch resource',
  'load failed',
  'network request failed',
  'importing a module script failed',
  'error loading dynamically imported module',
];

/**
 * Whether [error], or anything that caused it, is expected (offline, aborted, a chunk from an older
 * deploy) rather than a bug. Everything is expected while [online] is false.
 */
export function isExpected(error: unknown, online = true): boolean {
  if (!online) return true;
  let current: unknown = error;
  for (let depth = 0; depth < 10 && current != null; depth++) {
    if (typeof current === 'object') {
      const { name, code, message } = current as { name?: unknown; code?: unknown; message?: unknown };
      if (name === 'AbortError' || name === 'OfflineError') return true;
      if (typeof code === 'string' && EXPECTED_CODES.has(code)) return true;
      if (typeof message === 'string' && isNetworkMessage(message)) return true;
      current = (current as { cause?: unknown }).cause;
    } else {
      return typeof current === 'string' && isNetworkMessage(current);
    }
  }
  return false;
}

function isNetworkMessage(message: string): boolean {
  const lower = message.toLowerCase();
  return NETWORK_MESSAGES.some((m) => lower.includes(m));
}

/**
 * The page's route with IDs replaced, so every tab is one transaction name in Sentry, e.g.
 * `/tab/:id` for `/tab/1234`.
 */
export function routeName(path: string): string {
  const match = path.match(/^\/(tab|song|artist|playlist)\/[^/]+\/?$/);
  if (match) return `/${match[1]}/:id`;
  return path.length > 1 ? path.replace(/\/+$/, '') : path;
}
