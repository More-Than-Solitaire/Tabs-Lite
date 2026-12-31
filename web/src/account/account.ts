import { useEffect } from 'preact/hooks';
import type { Auth, User } from 'firebase/auth';
import { doc, getDoc, Timestamp } from 'firebase/firestore/lite';
import { app, db, EMULATOR, useEmulators } from '../firebase';
import { errorCode, isCancelledSignIn, isPasskeyAlreadyHere } from '../model/errors';
import { proEndsAt, type ProOwner } from '../model/sponsorship';
import { countMetric, failureOutcome } from '../sentry';
import { createStore, useStore } from '../store/state';

/**
 * Tabs Lite accounts on the web, mirroring the app's AccountRepository: Firebase sign-in (Google, an
 * emailed link, or a passkey through `passkeys.ts`), the account's Pro entitlement (`entitlements/{uid}`, written only by the backend)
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
  /** Bought in the Roku app, which only Roku can cancel. Missing in ones saved before it existed. */
  hasRokuSubscription?: boolean;
  /** Whether any store, grant or sponsor ever gave the account Pro. Missing in ones saved before it existed. */
  hasSources?: boolean;
  /** Whether the account publishes without review and reviews what others submit, with or without Pro */
  isAdmin?: boolean;
}

/** An entitlement also says whose Pro it is: the account's own, or sponsored for everyone or for this account */
export interface Entitlement extends ProOwner {}

export interface AccountState {
  /** False until Firebase Auth has restored any saved session */
  ready: boolean;
  user: { uid: string; email: string | null; displayName: string | null } | null;
  entitlement: Entitlement | null;
  isPlus: boolean;
  /** Whether to offer publishing without review, and the review page. The backend checks it again. */
  isAdmin: boolean;
  /** False while a signed-in account's Pro entitlement is first loading, so `isPlus` isn't final yet */
  plusKnown: boolean;
  /** Set while Firebase Auth couldn't be downloaded, so someone may be signed in though `user` is null */
  restoreFailed?: boolean;
}

/** Where emailed sign-in links continue to. Must be an authorized domain in Firebase Auth. */
const SIGN_IN_PATH = '/sign-in/';
/** The query parameter of an emailed link that carries the installed app's code (see `sendEmailLink`) */
export const APP_CODE_PARAM = 'app';
const PENDING_EMAIL_KEY = 'tabslite:pendingSignInEmail';
/** Set while signed in, so the next visit loads Auth right away to restore the session. */
const SIGNED_IN_HINT_KEY = 'tabslite:signedIn';
/** How soon restoring the session is tried again when Auth couldn't be downloaded (then on `online` and focus). */
const RESTORE_RETRY_MS = 5000;
/** The signed-in account's last known Pro entitlement, so Pro works until it expires when it can't be loaded (offline). */
const ENTITLEMENT_KEY = 'tabslite:entitlement';

const store = createStore<AccountState>({ ready: false, user: null, entitlement: null, isPlus: false, isAdmin: false, plusKnown: false });
let authPromise: Promise<Auth> | null = null;
/** Whether the entitlement couldn't be loaded the last time, so it's tried again on `online` and focus */
let entitlementFailed = false;
/** How long the entitlement may take to load before the page goes on without it, in ms; a late answer still counts */
const ENTITLEMENT_WAIT_MS = 8000;
/** The least time between checks for new Pro on returning to the page: each one is a billed read */
const PRO_CHECK_INTERVAL_MS = 5 * 60 * 1000;
/** When the entitlement was last asked for, in epoch ms */
let entitlementCheckedAt = 0;

function setState(change: Partial<AccountState>) {
  store.set({ ...store.get(), ...change });
}

export function getAccount(): AccountState {
  return store.get();
}

/** The account once any saved session is restored. Doesn't load Auth if nobody signed in here. */
export function whenAccountReady(): Promise<AccountState> {
  return whenAccount((s) => s.ready);
}

/** Resolves once it's known whether someone is signed in and whether they have Pro */
export function whenPlusKnown(): Promise<AccountState> {
  return whenAccount((s) => s.ready && s.plusKnown);
}

/** Resolves with the account state as soon as [matches] is true of it */
function whenAccount(matches: (s: AccountState) => boolean): Promise<AccountState> {
  if (matches(store.get())) return Promise.resolve(store.get());
  return new Promise((resolve) => {
    const unsubscribe = subscribeAccount((s) => {
      if (!matches(s)) return;
      unsubscribe();
      resolve(s);
    });
  });
}

export function subscribeAccount(listener: (s: AccountState) => void): () => void {
  return store.subscribe(listener);
}

/**
 * The account state, re-rendering on changes. Pass `load` on pages that need Auth even when
 * nobody has signed in on this browser yet (Account, Sign in).
 */
export function useAccount(load = false): AccountState {
  useEffect(() => {
    if (load) loadAuth().catch(() => {});
  }, [load]);
  return useStore(store);
}

/** Start restoring a saved session if this browser has signed in before. */
export function initAccount() {
  const restore = () => loadAuth().catch(() => {});
  const retry = () => {
    if (store.get().restoreFailed) void restore();
    else if (entitlementFailed) void refreshEntitlement();
  };
  window.addEventListener('online', retry);
  window.addEventListener('focus', () => {
    retry();
    checkForNewPro();
  });
  let hint = false;
  try {
    hint = localStorage.getItem(SIGNED_IN_HINT_KEY) === '1';
  } catch {
    // storage disabled
  }
  // Auth asks the server before it restores the session, which takes up to a minute on a dead connection. Only what
  // the pages show starts from the saved Pro: `user` stays null, as nothing can be read as the account yet.
  const saved = hint ? readSavedEntitlement() : null;
  if (isCurrent(saved)) setState({ entitlement: saved, isPlus: true, plusKnown: true });
  if (hint || isEmailSignInUrl(location.href)) void loadAuth().catch(() => setTimeout(restore, RESTORE_RETRY_MS));
  else setState({ ready: true, plusKnown: true });
}

/** Loads the entitlement again if the account had no Pro, so Pro granted or bought elsewhere shows without a reload. */
function checkForNewPro() {
  if (!store.get().user || !store.get().plusKnown || store.get().isPlus) return;
  if (Date.now() - entitlementCheckedAt >= PRO_CHECK_INTERVAL_MS) void refreshEntitlement();
}

export function loadAuth(): Promise<Auth> {
  if (!authPromise) {
    authPromise = import('firebase/auth').then(({ getAuth, connectAuthEmulator, onAuthStateChanged }) => {
      const auth = getAuth(app);
      if (useEmulators) connectAuthEmulator(auth, `http://${EMULATOR.host}:${EMULATOR.authPort}`, { disableWarnings: true });
      onAuthStateChanged(auth, (user) => onUser(user));
      return auth;
    });
    authPromise.catch((e) => {
      console.warn("Couldn't load Firebase Auth", e);
      authPromise = null; // so the next call tries again
      // don't keep pages waiting for the session: they go on signed out until it's restored
      if (!store.get().ready) setState({ ready: true, plusKnown: true, restoreFailed: true });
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
    entitlementFailed = false;
    saveEntitlement(null);
    setState({ ready: true, restoreFailed: false, user: null, entitlement: null, isPlus: false, isAdmin: false, plusKnown: true });
    return;
  }
  const signedIn = { ready: true, restoreFailed: false, user: { uid: user.uid, email: user.email, displayName: user.displayName } };
  const saved = savedEntitlement(user.uid);
  // a token refresh for the same account keeps what's known; a new account waits for its entitlement, unless its Pro was saved
  if (store.get().user?.uid === user.uid) setState(signedIn);
  else if (isCurrent(saved)) setState({ ...signedIn, entitlement: saved, isPlus: true, isAdmin: saved?.isAdmin === true, plusKnown: true });
  else setState({ ...signedIn, entitlement: null, isPlus: false, isAdmin: false, plusKnown: false });
  await refreshEntitlement();
}

/** Reloads the Pro entitlement, e.g. after a purchase. If it can't be loaded, the last known one still applies. */
export async function refreshEntitlement(): Promise<void> {
  const uid = store.get().user?.uid;
  if (!uid) return;
  entitlementCheckedAt = Date.now();
  const goOn = setTimeout(() => store.get().user?.uid === uid && !store.get().plusKnown && useSavedEntitlement(uid), ENTITLEMENT_WAIT_MS);
  try {
    const snapshot = await getDoc(doc(db, 'entitlements', uid));
    if (store.get().user?.uid !== uid) return;
    const entitlement = snapshot.exists() ? parseEntitlement(snapshot.data()) : null;
    entitlementFailed = false;
    saveEntitlement(entitlement && { uid, ...entitlement });
    setState({ entitlement, isPlus: isCurrent(entitlement), isAdmin: entitlement?.isAdmin === true, plusKnown: true });
    watchExpiry(entitlement);
  } catch (e) {
    console.warn("Couldn't load the Pro entitlement", e);
    if (store.get().user?.uid === uid) useSavedEntitlement(uid);
  } finally {
    clearTimeout(goOn);
  }
}

/** Goes on with the entitlement last known for `uid`, the signed-in account, as it couldn't be loaded; it's tried again later. */
function useSavedEntitlement(uid: string) {
  entitlementFailed = true;
  // until `plusKnown`, the state may still be another account's
  const entitlement = savedEntitlement(uid) ?? (store.get().plusKnown ? store.get().entitlement : null);
  setState({ entitlement, isPlus: isCurrent(entitlement), isAdmin: entitlement?.isAdmin === true, plusKnown: true });
  watchExpiry(entitlement);
}

/** The longest a timer is set for: a longer one than about 24 days would go off at once */
const MAX_TIMER_MS = 24 * 60 * 60 * 1000;
let expiryTimer: ReturnType<typeof setTimeout> | undefined;

/** Turns Pro off when `entitlement` runs out while the page is open, unless it turns out to have been renewed. */
function watchExpiry(entitlement: Entitlement | null) {
  clearTimeout(expiryTimer);
  if (!isCurrent(entitlement) || !entitlement?.expiresAt) return;
  const left = proEndsAt(entitlement.expiresAt, entitlement.renews).getTime() - Date.now();
  expiryTimer = setTimeout(() => (left > MAX_TIMER_MS ? watchExpiry(entitlement) : void refreshEntitlement()), Math.min(left, MAX_TIMER_MS));
}

function saveEntitlement(entitlement: (Entitlement & { uid: string }) | null) {
  try {
    if (entitlement) localStorage.setItem(ENTITLEMENT_KEY, JSON.stringify(entitlement));
    else localStorage.removeItem(ENTITLEMENT_KEY);
  } catch {
    // storage full or disabled: Pro needs a connection when the page loads
  }
}

/** The entitlement last loaded for `uid` in this browser, if any. */
function savedEntitlement(uid: string): Entitlement | null {
  const saved = readSavedEntitlement();
  if (saved?.uid !== uid) return null;
  const { uid: _, ...entitlement } = saved;
  return entitlement;
}

/** The entitlement last loaded in this browser and the account it's for, if any. */
function readSavedEntitlement(): (Entitlement & { uid: string }) | null {
  try {
    const saved = JSON.parse(localStorage.getItem(ENTITLEMENT_KEY) ?? 'null') as (Entitlement & { uid: string }) | null;
    if (!saved) return null;
    const date = (value: Date | null | undefined) => (value ? new Date(value) : null); // JSON has dates as text
    return {
      ...saved,
      expiresAt: date(saved.expiresAt),
      sponsoredUntil: date(saved.sponsoredUntil),
      ownProUntil: date(saved.ownProUntil),
      accountSponsorship: saved.accountSponsorship && { ...saved.accountSponsorship, until: new Date(saved.accountSponsorship.until) },
    };
  } catch {
    return null;
  }
}

/** The stores an entitlement can come from: the keys of `sources`, as the backend's `entitlements.ts` writes them. */
const SOURCE = { play: 'google_play', appStore: 'app_store', stripe: 'stripe', roku: 'roku', manual: 'manual', sponsor: 'sponsor', accountSponsor: 'account_sponsor' } as const;

export function parseEntitlement(data: Record<string, unknown>): Entitlement {
  const sources = (data.sources ?? {}) as Record<string, Record<string, unknown> | undefined>;
  const manual = sources[SOURCE.manual];
  const expires = data.expiresAt;
  const activeUntil = (source?: Record<string, unknown>) =>
    source?.active === true && source.expiresAt instanceof Timestamp ? source.expiresAt.toDate() : null;
  const own = Object.keys(sources).filter((key) => key !== SOURCE.sponsor && key !== SOURCE.accountSponsor).map((key) => activeUntil(sources[key])?.getTime() ?? 0);
  const accountSponsor = sources[SOURCE.accountSponsor];
  const { id, name } = accountSponsor ?? {};
  const accountUntil = activeUntil(accountSponsor);
  return {
    active: data.active === true,
    expiresAt: expires instanceof Timestamp ? expires.toDate() : null,
    hasNoEndDate: manual?.active === true && manual?.unlimited === true,
    hasPlaySubscription: SOURCE.play in sources,
    hasStripeSubscription: SOURCE.stripe in sources,
    hasRokuSubscription: SOURCE.roku in sources,
    hasSources: Object.keys(sources).length > 0,
    isAdmin: data.admin === true,
    sponsoredUntil: activeUntil(sources[SOURCE.sponsor]),
    accountSponsorship: accountUntil && typeof id === 'string' ? { id, name: typeof name === 'string' ? name : null, until: accountUntil } : null,
    isSponsor: sources[SOURCE.sponsor]?.isSponsor === true,
    renews: [SOURCE.play, SOURCE.appStore, SOURCE.stripe, SOURCE.roku].some((key) => key in sources),
    ownProUntil: Math.max(0, ...own) ? new Date(Math.max(...own)) : null,
  };
}

/** Whether `e` gives Pro at `now` */
export function isCurrent(e: Entitlement | null, now = new Date()): boolean {
  return !!e && e.active && !!e.expiresAt && proEndsAt(e.expiresAt, e.renews) > now;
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
export async function measureSignIn(method: string, signIn: () => Promise<void>): Promise<void> {
  try {
    await signIn();
    countMetric('account.sign_in', { method, outcome: 'success' });
  } catch (e) {
    countMetric('account.sign_in', { method, outcome: isCancelledSignIn(e) ? 'cancelled' : failureOutcome(e) });
    throw e;
  }
}

/** Signs in with a custom token from the backend, for the installed app on an iPhone (`appSignIn.ts`). */
export async function signInWithToken(token: string): Promise<void> {
  await measureSignIn('app_code', () => startSession(token));
}

/** Signs in with a custom token from the backend, without counting it as a sign-in. */
export async function startSession(token: string): Promise<void> {
  const auth = await loadAuth();
  const { signInWithCustomToken } = await import('firebase/auth');
  await signInWithCustomToken(auth, token);
}

/** Emails a sign-in link. With `appCode`, the code of an installed app waiting to be signed in, the link leads to approving it. */
export async function sendEmailLink(email: string, appCode?: string): Promise<void> {
  const auth = await loadAuth();
  const { sendSignInLinkToEmail } = await import('firebase/auth');
  await sendSignInLinkToEmail(auth, email.trim(), {
    url: location.origin + SIGN_IN_PATH + (appCode ? `?${APP_CODE_PARAM}=${appCode}` : ''),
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

/** The shortest password an account can have here, in characters (Firebase itself allows 6). */
export const MIN_PASSWORD_LENGTH = 8;

/** Firebase's ID for signing in with Google, among an account's sign-in methods */
const GOOGLE_PROVIDER = 'google.com';

/**
 * Sets or replaces the signed-in account's password, for signing in on a Roku. An account that signed in a
 * while ago has to do it again first: with Google here, otherwise this fails with `auth/requires-recent-login`.
 */
export async function setPassword(password: string): Promise<void> {
  const { currentUser } = await loadAuth();
  if (!currentUser) throw new Error('Sign in first.');
  const { updatePassword, reauthenticateWithPopup, GoogleAuthProvider } = await import('firebase/auth');
  try {
    await updatePassword(currentUser, password);
  } catch (e) {
    const usesGoogle = currentUser.providerData.some((p) => p.providerId === GOOGLE_PROVIDER);
    if (errorCode(e) !== 'auth/requires-recent-login' || !usesGoogle) throw e;
    await reauthenticateWithPopup(currentUser, new GoogleAuthProvider());
    await updatePassword(currentUser, password);
  }
}

let beforeSignOut: (() => Promise<void>) | null = null;

/** Runs `work` before each sign-out, for what can only be done as the account. Signing out waits for it, and goes on if it fails. */
export function onBeforeSignOut(work: () => Promise<void>): void {
  beforeSignOut = work;
}

export async function signOut(): Promise<void> {
  const auth = await loadAuth();
  await beforeSignOut?.().catch((e: unknown) => console.warn("Couldn't finish up before signing out", e));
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
  if (isPasskeyAlreadyHere(e)) return 'This device already has a passkey for your account.';
  switch (errorCode(e)) {
    case 'auth/popup-blocked':
      return 'The sign-in window was blocked. Allow pop-ups for this site and try again.';
    case 'auth/invalid-email':
      return "That email address doesn't look right.";
    case 'auth/invalid-action-code':
    case 'auth/expired-action-code':
      return 'This sign-in link has expired or was already used. Ask for a new one.';
    case 'auth/weak-password':
    case 'auth/password-does-not-meet-requirements':
      return 'Choose a longer or less common password.';
    case 'auth/requires-recent-login':
      return 'For your security, sign out and sign in again before changing the password.';
    case 'auth/user-mismatch':
      return 'Choose the Google account you signed in with.';
    case 'auth/unauthorized-domain':
      return "Sign-in isn't set up for this website address yet.";
    case 'auth/network-request-failed':
      return 'No connection. Check your internet and try again.';
    default:
      return e instanceof Error ? e.message : String(e);
  }
}
