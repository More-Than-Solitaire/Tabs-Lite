import { useEffect, useState } from 'preact/hooks';
import type { Auth, User } from 'firebase/auth';
import { doc, getDoc, Timestamp } from 'firebase/firestore/lite';
import { app, db, EMULATOR, useEmulators } from '../firebase';
import { errorCode, isCancelledSignIn } from '../model/errors';
import { countMetric, failureOutcome } from '../sentry';

/**
 * Tabs Lite accounts on the web, mirroring the app's AccountRepository: Firebase sign-in (Google or an
 * emailed link), the account's Pro entitlement (`entitlements/{uid}`, written only by the backend)
 * and account deletion. Firebase Auth is loaded on demand so pages don't pay for it until someone
 * has signed in on this browser.
 */

export interface Entitlement {
  active: boolean;
  expiresAt: Date | null;
  /** Granted manually with no end date */
  hasNoEndDate: boolean;
  hasPlaySubscription: boolean;
  hasStripeSubscription: boolean;
}

export interface AccountState {
  /** False until Firebase Auth has restored any saved session */
  ready: boolean;
  user: { uid: string; email: string | null; displayName: string | null } | null;
  entitlement: Entitlement | null;
  isPlus: boolean;
  /** False while a signed-in account's Pro entitlement is first loading, so `isPlus` isn't final yet */
  plusKnown: boolean;
}

/** Where emailed sign-in links continue to. Must be an authorized domain in Firebase Auth. */
const SIGN_IN_PATH = '/sign-in/';
const PENDING_EMAIL_KEY = 'tabslite:pendingSignInEmail';
/** Set while signed in, so the next visit loads Auth right away to restore the session. */
const SIGNED_IN_HINT_KEY = 'tabslite:signedIn';

let state: AccountState = { ready: false, user: null, entitlement: null, isPlus: false, plusKnown: false };
const listeners = new Set<(s: AccountState) => void>();
let authPromise: Promise<Auth> | null = null;

function setState(change: Partial<AccountState>) {
  state = { ...state, ...change };
  listeners.forEach((l) => l(state));
}

export function getAccount(): AccountState {
  return state;
}

/** The account once any saved session is restored. Doesn't load Auth if nobody signed in here. */
export function whenAccountReady(): Promise<AccountState> {
  if (state.ready) return Promise.resolve(state);
  return new Promise((resolve) => {
    const unsubscribe = subscribeAccount((s) => {
      if (!s.ready) return;
      unsubscribe();
      resolve(s);
    });
  });
}

export function subscribeAccount(listener: (s: AccountState) => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/**
 * The account state, re-rendering on changes. Pass `load` on pages that need Auth even when
 * nobody has signed in on this browser yet (Account, Sign in).
 */
export function useAccount(load = false): AccountState {
  const [s, set] = useState(state);
  useEffect(() => {
    if (load) loadAuth();
    set(state);
    return subscribeAccount(set);
  }, [load]);
  return s;
}

/** Start restoring a saved session if this browser has signed in before. */
export function initAccount() {
  let hint = false;
  try {
    hint = localStorage.getItem(SIGNED_IN_HINT_KEY) === '1';
  } catch {
    // storage disabled
  }
  if (hint || isEmailSignInUrl(location.href)) loadAuth();
  else setState({ ready: true, plusKnown: true });
}

export function loadAuth(): Promise<Auth> {
  if (!authPromise) {
    authPromise = import('firebase/auth').then(({ getAuth, connectAuthEmulator, onAuthStateChanged }) => {
      const auth = getAuth(app);
      if (useEmulators) connectAuthEmulator(auth, `http://${EMULATOR.host}:${EMULATOR.authPort}`, { disableWarnings: true });
      onAuthStateChanged(auth, (user) => onUser(user));
      return auth;
    });
  }
  return authPromise;
}

async function onUser(user: User | null) {
  try {
    if (user) localStorage.setItem(SIGNED_IN_HINT_KEY, '1');
    else localStorage.removeItem(SIGNED_IN_HINT_KEY);
  } catch {
    // storage disabled
  }
  if (!user) {
    setState({ ready: true, user: null, entitlement: null, isPlus: false, plusKnown: true });
    return;
  }
  // a token refresh for the same account keeps what's known; a new account waits for its entitlement
  const plusKnown = state.user?.uid === user.uid && state.plusKnown;
  setState({ ready: true, plusKnown, user: { uid: user.uid, email: user.email, displayName: user.displayName } });
  await refreshEntitlement();
}

/** Reloads the Pro entitlement, e.g. after a purchase or when the page regains focus. */
export async function refreshEntitlement(): Promise<void> {
  const uid = state.user?.uid;
  if (!uid) return;
  try {
    const snapshot = await getDoc(doc(db, 'entitlements', uid));
    if (state.user?.uid !== uid) return;
    const entitlement = snapshot.exists() ? parseEntitlement(snapshot.data()) : null;
    setState({ entitlement, isPlus: isCurrent(entitlement), plusKnown: true });
  } catch (e) {
    console.warn("Couldn't load the Pro entitlement", e);
    if (state.user?.uid === uid) setState({ plusKnown: true });
  }
}

/** The stores an entitlement can come from: the keys of `sources`, as the backend's `entitlements.ts` writes them. */
const SOURCE = { play: 'google_play', stripe: 'stripe', manual: 'manual' } as const;

export function parseEntitlement(data: Record<string, unknown>): Entitlement {
  const sources = (data.sources ?? {}) as Record<string, Record<string, unknown> | undefined>;
  const manual = sources[SOURCE.manual];
  const expires = data.expiresAt;
  return {
    active: data.active === true,
    expiresAt: expires instanceof Timestamp ? expires.toDate() : null,
    hasNoEndDate: manual?.active === true && manual?.unlimited === true,
    hasPlaySubscription: SOURCE.play in sources,
    hasStripeSubscription: SOURCE.stripe in sources,
  };
}

export function isCurrent(e: Entitlement | null, now = new Date()): boolean {
  return !!e && e.active && !!e.expiresAt && e.expiresAt > now;
}

// ---- Signing in ----

export async function signInWithGoogle(): Promise<void> {
  await measureSignIn('google', async () => {
    const auth = await loadAuth();
    const { GoogleAuthProvider, signInWithPopup } = await import('firebase/auth');
    await signInWithPopup(auth, new GoogleAuthProvider());
  });
}

/** Counts how sign-ins turn out (the same metric as the app's), passing on any error */
async function measureSignIn(method: string, signIn: () => Promise<void>): Promise<void> {
  try {
    await signIn();
    countMetric('account.sign_in', { method, outcome: 'success' });
  } catch (e) {
    countMetric('account.sign_in', { method, outcome: isCancelledSignIn(e) ? 'cancelled' : failureOutcome(e) });
    throw e;
  }
}

export async function sendEmailLink(email: string): Promise<void> {
  const auth = await loadAuth();
  const { sendSignInLinkToEmail } = await import('firebase/auth');
  await sendSignInLinkToEmail(auth, email.trim(), {
    url: location.origin + SIGN_IN_PATH,
    handleCodeInApp: true,
    // Lets the link open the app on Android, like links the app sends.
    android: { packageName: 'com.gbros.tabslite', installApp: false },
  });
  try {
    localStorage.setItem(PENDING_EMAIL_KEY, email.trim());
  } catch {
    // storage disabled: the sign-in page will ask for the address
  }
}

export function isEmailSignInUrl(url: string): boolean {
  const params = new URL(url).searchParams;
  return params.get('mode') === 'signIn' && !!params.get('oobCode');
}

/** The address this browser asked for a link for, if any. */
export function pendingEmail(): string | null {
  try {
    return localStorage.getItem(PENDING_EMAIL_KEY);
  } catch {
    return null;
  }
}

export async function completeEmailSignIn(email: string, url = location.href): Promise<void> {
  await measureSignIn('email_link', async () => {
    const auth = await loadAuth();
    const { signInWithEmailLink } = await import('firebase/auth');
    await signInWithEmailLink(auth, email.trim(), url);
  });
  try {
    localStorage.removeItem(PENDING_EMAIL_KEY);
  } catch {
    // storage disabled
  }
}

const RETURN_KEY = 'tabslite:returnAfterSignIn';
/** How long a page waits to be returned to after signing in. */
const RETURN_FOR_MS = 60 * 60 * 1000;

/** Come back to `url` (a same-origin path) once signed in, e.g. an invite link that needs an account. */
export function returnAfterSignIn(url: string) {
  try {
    localStorage.setItem(RETURN_KEY, JSON.stringify({ url, at: Date.now() }));
  } catch {
    // storage disabled: the page stays on the account page
  }
}

/** The page to go back to now that the account is signed in, if one asked to be, once. */
export function takeReturnAfterSignIn(now = Date.now()): string | null {
  try {
    const saved = JSON.parse(localStorage.getItem(RETURN_KEY) ?? 'null') as { url?: unknown; at?: unknown } | null;
    localStorage.removeItem(RETURN_KEY);
    const fresh = typeof saved?.at === 'number' && now - saved.at < RETURN_FOR_MS;
    return fresh && typeof saved?.url === 'string' && saved.url.startsWith('/') && !saved.url.startsWith('//') ? saved.url : null;
  } catch {
    return null;
  }
}

export async function signOut(): Promise<void> {
  const auth = await loadAuth();
  await auth.signOut();
}

/** Calls a backend callable function as the signed-in user. */
export async function callFunction<T = unknown>(name: string, data?: unknown): Promise<T> {
  await loadAuth();
  const { getFunctions, httpsCallable, connectFunctionsEmulator } = await import('firebase/functions');
  const functions = getFunctions(app);
  if (useEmulators && !connectedFunctionsEmulator) {
    connectFunctionsEmulator(functions, EMULATOR.host, EMULATOR.functionsPort);
    connectedFunctionsEmulator = true;
  }
  const result = await httpsCallable(functions, name)(data);
  return result.data as T;
}
let connectedFunctionsEmulator = false;

/**
 * Permanently deletes the account and everything stored for it on the server (the backend's
 * `deleteAccount`), then signs out. Playlists in this browser are kept.
 */
export async function deleteAccount(): Promise<void> {
  await callFunction('deleteAccount');
  await signOut();
}

/** Readable text for a Firebase error code, or `''` for a sign-in the user gave up. */
export function describeAuthError(e: unknown): string {
  if (isCancelledSignIn(e)) return '';
  switch (errorCode(e)) {
    case 'auth/popup-blocked':
      return 'The sign-in window was blocked. Allow pop-ups for this site and try again.';
    case 'auth/invalid-email':
      return "That email address doesn't look right.";
    case 'auth/invalid-action-code':
    case 'auth/expired-action-code':
      return 'This sign-in link has expired or was already used. Ask for a new one.';
    case 'auth/unauthorized-domain':
      return "Sign-in isn't set up for this website address yet.";
    case 'auth/network-request-failed':
      return 'No connection. Check your internet and try again.';
    default:
      return e instanceof Error ? e.message : String(e);
  }
}
