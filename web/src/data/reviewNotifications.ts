import { useEffect, useState } from 'preact/hooks';
import { doc, getDoc } from 'firebase/firestore/lite';
import { callFunction, getAccount, loadAuth, onBeforeSignOut, subscribeAccount, useAccount } from '../account/account';
import { db } from '../firebase';
import { isObject, str } from '../model/parse';
import { countMetric, reportError } from '../sentry';
import { hasServiceWorker } from '../serviceWorker';
import { createStore, useStore } from '../store/state';
import { stored } from '../store/stored';
import { refreshReviewResponses } from './reviewResponses';

/**
 * Telling the user what moderators answered: with notifications, which each browser turns on for itself, and by email,
 * which is on for the account unless they turn it off. The service worker (`sw/sw.js`) shows the notifications.
 */

/** The public half of the key pair browsers check push messages against; without one there are no notifications */
const VAPID_KEY: string = import.meta.env.VITE_FIREBASE_VAPID_KEY ?? '';
/** What the page and the service worker tell each other (`sw/sw.js` has the same names). Paths in `/__/` are never served from a cache. */
const SHARED_CACHE = 'review-notifications';
/** Holds the ID of the account whose answers may be shown */
const ACCOUNT_ENTRY = '/__/account';
/** Exists once an answer arrived that the page hasn't fetched yet */
const ARRIVED_ENTRY = '/__/arrived';
/** The backend hears from a browser that's still registered at most this often, in ms */
const SEND_AGAIN_MS = 24 * 60 * 60 * 1000;
/** How long signing out waits for this browser to be unregistered, in ms */
const SIGN_OUT_WAIT_MS = 3000;
/** How long registering waits for the service worker, in ms: it never gets ready if it couldn't be installed */
const WORKER_WAIT_MS = 15_000;

/** This browser's registration, which outlives sign-outs so the next sign-in goes on with it */
interface PushDevice {
  /** Whether the user turned notifications on here */
  on: boolean;
  /** The installation ID Firebase may still know this browser by; empty if none */
  fid: string;
  /** The account the backend last registered `fid` for; empty if none */
  uid: string;
  /** When it did, in epoch ms */
  sentAt: number;
}

const NO_DEVICE: PushDevice = { on: false, fid: '', uid: '', sentAt: 0 };
const device = stored<PushDevice>(
  'tabslite:reviewPush',
  (v) => (isObject(v) ? { on: v.on === true, fid: str(v.fid), uid: str(v.uid), sentAt: typeof v.sentAt === 'number' ? v.sentAt : 0 } : NO_DEVICE),
  () => NO_DEVICE,
);
const changeDevice = (change: Partial<PushDevice>) => device.update((d) => ({ ...d, ...change }));

/** `unsupported` where the site can't have notifications, and `blocked` where the user turned them off in the browser */
export type PushStatus = 'unsupported' | 'blocked' | 'on' | 'off';

/** Whether this browser shows review notifications, or could. */
export function pushStatus(): PushStatus {
  if (!VAPID_KEY || !hasServiceWorker() || !('PushManager' in window) || !('Notification' in window) || !('caches' in window)) return 'unsupported';
  if (Notification.permission === 'denied') return 'blocked';
  return device.get().on && Notification.permission === 'granted' ? 'on' : 'off';
}

/** [pushStatus], re-rendering when it changes. */
export function usePushStatus(): PushStatus {
  device.use();
  const [, setChecks] = useState(0);
  useEffect(() => {
    // back from the browser's settings
    const check = () => setChecks((n) => n + 1);
    document.addEventListener('visibilitychange', check);
    return () => document.removeEventListener('visibilitychange', check);
  }, []);
  return pushStatus();
}

let lastWork: Promise<unknown> = Promise.resolve();
/** Runs `work` once what was started before is done, as registering and unregistering at once could end either way. */
function inTurn<T>(work: () => Promise<T>): Promise<T> {
  const result = lastWork.then(work);
  lastWork = result.catch(() => {});
  return result;
}

const wait = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

/** The service worker, once it can receive messages. */
async function readyWorker(): Promise<ServiceWorkerRegistration> {
  const registration = await Promise.race([navigator.serviceWorker.ready, wait(WORKER_WAIT_MS)]);
  if (!registration) throw new Error('The service worker never got ready');
  return registration;
}

/** Tells the service worker whose answers it may show; with null, nobody's. */
async function setWorkerAccount(uid: string | null): Promise<void> {
  if (!uid) await caches.delete(SHARED_CACHE);
  else await (await caches.open(SHARED_CACHE)).put(ACCOUNT_ENTRY, new Response(uid));
}

/** Registers this browser for the answers of `uid`, the signed-in account, unless the backend heard of it lately. */
async function registerDevice(uid: string): Promise<void> {
  await setWorkerAccount(uid);
  const registration = await readyWorker();
  const { registerForPush, unregisterFromPush } = await import('./pushMessaging');
  // blocking notifications ends the browser's subscription, but the SDK would go on as if it were there
  if (device.get().fid && !(await registration.pushManager.getSubscription())) {
    await unregisterFromPush();
    changeDevice({ fid: '', uid: '' });
  }
  const fid = await registerForPush(registration, VAPID_KEY);
  const sent = device.get();
  if (sent.fid === fid && sent.uid === uid && Date.now() - sent.sentAt < SEND_AGAIN_MS) return;
  changeDevice({ fid });
  await callFunction('registerPushDevice', { fid, platform: 'web' });
  changeDevice({ uid, sentAt: Date.now() });
}

/** Stops messages to this browser, also when offline. With `signedIn`, the backend forgets it too. Never throws. */
async function unregisterDevice(signedIn: boolean): Promise<void> {
  const { fid } = device.get();
  changeDevice({ uid: '', sentAt: 0 });
  const steps: Promise<unknown>[] = [
    setWorkerAccount(null),
    navigator.serviceWorker.getRegistration().then(async (r) => (await r?.pushManager.getSubscription())?.unsubscribe()),
  ];
  if (fid) {
    if (signedIn) steps.push(callFunction('unregisterPushDevice', { fid }));
    // until it's done `fid` stays, and the next visit tries again
    steps.push(import('./pushMessaging').then((m) => m.unregisterFromPush()).then(() => changeDevice({ fid: '' })));
  }
  for (const step of await Promise.allSettled(steps)) {
    if (step.status === 'rejected') reportError(step.reason, 'push.unregister');
  }
}

/** How asking for notifications turned out: `denied` also when the browser's question was closed without an answer */
export type OptInOutcome = 'granted' | 'denied' | 'failed';

/** Asks the browser for permission and turns notifications on. Call it right from a click, which browsers require. */
export async function turnOnReviewNotifications(): Promise<OptInOutcome> {
  let outcome: OptInOutcome;
  try {
    outcome = (await Notification.requestPermission()) === 'granted' ? 'granted' : 'denied';
    if (outcome === 'granted') {
      changeDevice({ on: true });
      await inTurn(async () => {
        const uid = getAccount().user?.uid;
        if (!uid) throw new Error('Nobody is signed in');
        await registerDevice(uid);
      });
    }
  } catch (e) {
    outcome = 'failed';
    reportError(e, 'push.register');
    turnOffReviewNotifications();
  }
  countMetric('review_notifications.opt_in', { platform: 'web', outcome });
  return outcome;
}

/** Turns notifications off in this browser. */
export function turnOffReviewNotifications(): void {
  changeDevice({ on: false });
  void inTurn(() => unregisterDevice(!!getAccount().user));
}

/** The account [followAccount] last acted on; undefined before the first */
let followed: string | null | undefined;

/** Registers this browser again for whoever is signed in, which the web never does by itself, or finishes unregistering it. */
function followAccount() {
  const { ready, restoreFailed, user } = getAccount();
  const uid = user?.uid ?? null;
  if (!ready || restoreFailed || uid === followed) return;
  followed = uid;
  void fetchArrived();
  void inTurn(async () => {
    const { on, fid } = device.get();
    if (uid && on) {
      if (Notification.permission === 'granted') await registerDevice(uid);
    } else if (fid) await unregisterDevice(!!uid);
    else if (!uid) await setWorkerAccount(null);
  }).catch((e: unknown) => reportError(e, 'push.register'));
}

/** Fetches the moderators' answers if one arrived as a notification, rather than up to an hour later. */
async function fetchArrived(): Promise<void> {
  if (!getAccount().user) return;
  try {
    if ((await caches.has(SHARED_CACHE)) && (await (await caches.open(SHARED_CACHE)).delete(ARRIVED_ENTRY))) await refreshReviewResponses();
  } catch {
    // storage is blocked: the hourly check gets them
  }
}

/** Keeps this browser registered while notifications are on, and unregisters it before signing out. */
export function startReviewNotifications(): void {
  if (pushStatus() === 'unsupported') return;
  onBeforeSignOut(async () => {
    if (device.get().fid) await Promise.race([inTurn(() => unregisterDevice(true)), wait(SIGN_OUT_WAIT_MS)]);
  });
  subscribeAccount(followAccount);
  followAccount();
  navigator.serviceWorker.addEventListener('message', (event) => event.data === ARRIVED_ENTRY && void fetchArrived());
  document.addEventListener('visibilitychange', () => document.visibilityState === 'visible' && void fetchArrived());
}

/** Whether an account gets the answers by email */
interface EmailChoice {
  /** Whose choice it is; empty for nobody's */
  uid: string;
  /** Null until it's loaded */
  on: boolean | null;
  /** Whether it couldn't be loaded */
  failed: boolean;
}

const emailChoice = createStore<EmailChoice>({ uid: '', on: null, failed: false });

/** Loads whether the signed-in account gets the answers by email, unless that's known. */
export async function loadReviewEmails(): Promise<void> {
  const uid = getAccount().user?.uid;
  const known = emailChoice.get();
  if (!uid || (known.uid === uid && !known.failed)) return;
  emailChoice.set({ uid, on: null, failed: false });
  try {
    await loadAuth();
    const settings = await getDoc(doc(db, 'notificationSettings', uid));
    if (emailChoice.get().uid === uid && emailChoice.get().on === null) emailChoice.set({ uid, on: settings.data()?.reviewEmails !== false, failed: false });
  } catch (e) {
    reportError(e, 'review_emails.load');
    if (emailChoice.get().uid === uid) emailChoice.set({ uid, on: null, failed: true });
  }
}

/** Whether the signed-in user gets the answers by email: null while that's loading, and `failed` if it can't be. Loads it. */
export function useReviewEmails(): boolean | null | 'failed' {
  const uid = useAccount().user?.uid;
  const choice = useStore(emailChoice);
  useEffect(() => void loadReviewEmails(), [uid]);
  if (!uid || choice.uid !== uid) return null;
  return choice.failed ? 'failed' : choice.on;
}

/** Turns emails with the answers on or off for the account. Throws if it couldn't be saved, and then nothing changed. */
export async function setReviewEmails(enabled: boolean): Promise<void> {
  const uid = getAccount().user?.uid;
  if (!uid) return;
  const before = emailChoice.get();
  emailChoice.set({ uid, on: enabled, failed: false });
  try {
    await callFunction('setReviewEmails', { enabled });
  } catch (e) {
    if (emailChoice.get().uid === uid) emailChoice.set(before);
    reportError(e, 'review_emails.save');
    throw e;
  }
}
