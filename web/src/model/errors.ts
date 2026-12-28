/**
 * Which failures are worth a Sentry issue, and how pages are named in Sentry. Kept free of the SDK
 * so it can be tested.
 */

/** Thrown when something isn't saved on this device and the browser is offline. */
export class OfflineError extends Error {
  constructor() {
    super("You're offline, and this isn't saved on this device.");
    this.name = 'OfflineError';
  }
}

/** The Firebase error code of a failure (`permission-denied`, `auth/popup-blocked`, …), if it has one. */
export function errorCode(error: unknown): string | undefined {
  const code = (error as { code?: unknown } | null | undefined)?.code;
  return typeof code === 'string' ? code : undefined;
}

/** What Firebase Auth reports when the user closes the sign-in popup, or opens a second one */
const CANCELLED_SIGN_IN_CODES = ['auth/popup-closed-by-user', 'auth/cancelled-popup-request'];

/** Whether a sign-in failed only because the user gave it up. */
export function isCancelledSignIn(error: unknown): boolean {
  return CANCELLED_SIGN_IN_CODES.includes(errorCode(error) ?? '') || isPasskeyError(error, 'NotAllowedError');
}

/** Whether a passkey couldn't be added because this device has one for the account. */
export function isPasskeyAlreadyHere(error: unknown): boolean {
  return isPasskeyError(error, 'InvalidStateError');
}

/** Whether `error` is the browser's `name` from a passkey prompt; it also uses these names for the microphone and others */
function isPasskeyError(error: unknown, name: string): boolean {
  return (error as { name?: unknown } | null | undefined)?.name === name && !!errorCode(error)?.startsWith('ERROR_');
}

/** Whether Firestore refused because the document is gone or this account may not use it. */
export function isDeniedOrMissing(error: unknown): boolean {
  const code = errorCode(error);
  return code === 'permission-denied' || code === 'not-found';
}

/** Firebase error codes for failures that aren't bugs: offline, or the user closed a popup */
const EXPECTED_CODES = new Set(['unavailable', 'cancelled', 'auth/network-request-failed', 'auth/user-cancelled', ...CANCELLED_SIGN_IN_CODES]);

/** What browsers say when a request or a lazily loaded chunk couldn't be fetched */
const NETWORK_MESSAGES = [
  'failed to fetch',
  'networkerror when attempting to fetch resource',
  'load failed',
  'network request failed',
  // Chrome's, for an answer that was cut off
  'network error',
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
      const { name, message } = current as { name?: unknown; message?: unknown };
      if (current instanceof OfflineError || name === 'AbortError') return true;
      if (EXPECTED_CODES.has(errorCode(current) ?? '')) return true;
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
  const match = path.match(/^\/(tab|song|artist|playlist|saved-search)\/[^/]+\/?$/);
  if (match) return `/${match[1]}/:id`;
  return path.length > 1 ? path.replace(/\/+$/, '') : path;
}
