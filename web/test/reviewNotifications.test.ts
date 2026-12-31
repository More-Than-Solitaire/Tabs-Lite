import { beforeEach, describe, expect, it, vi } from 'vitest';

const DAY = 24 * 60 * 60 * 1000;
const ACCOUNT = '/__/account';
const ARRIVED = '/__/arrived';
const push = vi.hoisted(() => ({ registerForPush: vi.fn(), unregisterFromPush: vi.fn() }));
const callFunction = vi.hoisted(() => vi.fn());
const getDoc = vi.hoisted(() => vi.fn());
const refreshReviewResponses = vi.hoisted(() => vi.fn());
const countMetric = vi.hoisted(() => vi.fn());
const account = vi.hoisted(() => ({
  state: { ready: true, user: null as { uid: string } | null },
  listeners: [] as (() => void)[],
  beforeSignOut: async () => {},
}));

vi.mock('../src/firebase', () => ({ db: {} }));
vi.mock('../src/sentry', () => ({ reportError: vi.fn(), countMetric }));
vi.mock('../src/serviceWorker', () => ({ hasServiceWorker: () => true }));
vi.mock('../src/data/pushMessaging', () => push);
vi.mock('../src/data/reviewResponses', () => ({ refreshReviewResponses }));
vi.mock('firebase/firestore/lite', () => ({ getDoc, doc: (_: unknown, ...path: string[]) => path.join('/') }));
vi.mock('../src/account/account', () => ({
  callFunction,
  loadAuth: async () => {},
  getAccount: () => account.state,
  useAccount: () => account.state,
  subscribeAccount: (listener: () => void) => account.listeners.push(listener),
  onBeforeSignOut: (work: () => Promise<void>) => (account.beforeSignOut = work),
}));

let storage: Map<string, string>;
let caches: Map<string, Map<string, string>>;
let permission: NotificationPermission;
/** What the user answers when the browser asks */
let answer: NotificationPermission;
let subscription: { unsubscribe: () => void } | null;
let onMessage: (event: { data: unknown }) => void;

/** Waits until everything started so far is done */
const settle = () => new Promise((resolve) => setTimeout(resolve, 20));

/** Opens the page afresh with `uid` signed in, keeping what the browser stored */
async function open(uid: string | null, vapidKey = 'key') {
  vi.resetModules();
  vi.stubEnv('VITE_FIREBASE_VAPID_KEY', vapidKey);
  account.listeners = [];
  account.beforeSignOut = async () => {};
  account.state = { ready: true, user: uid ? { uid } : null };
  const module = await import('../src/data/reviewNotifications');
  module.startReviewNotifications();
  await settle();
  return module;
}

async function signIn(uid: string | null) {
  account.state = { ready: true, user: uid ? { uid } : null };
  account.listeners.forEach((l) => l());
  await settle();
}

async function signOut() {
  await account.beforeSignOut();
  await signIn(null);
}

/** The names of the backend functions called, with what they were given */
const calls = () => callFunction.mock.calls;
const workerAccount = () => caches.get('review-notifications')?.get(ACCOUNT);

beforeEach(() => {
  vi.resetAllMocks();
  vi.useRealTimers();
  storage = new Map();
  caches = new Map();
  permission = 'default';
  answer = 'granted';
  subscription = null;
  push.registerForPush.mockImplementation(async () => {
    subscription = { unsubscribe: () => (subscription = null) };
    return 'fid';
  });
  callFunction.mockResolvedValue(undefined);
  const notification = {
    get permission() {
      return permission;
    },
    requestPermission: async () => (permission = answer),
  };
  const registration = { pushManager: { getSubscription: async () => subscription } };
  vi.stubGlobal('window', { PushManager: {}, Notification: {}, caches: {}, addEventListener: () => {} });
  vi.stubGlobal('Notification', notification);
  vi.stubGlobal('document', { addEventListener: () => {}, visibilityState: 'visible' });
  vi.stubGlobal('navigator', {
    onLine: true,
    serviceWorker: {
      ready: Promise.resolve(registration),
      getRegistration: async () => registration,
      addEventListener: (_: string, listener: typeof onMessage) => (onMessage = listener),
    },
  });
  vi.stubGlobal('localStorage', { getItem: (key: string) => storage.get(key) ?? null, setItem: (key: string, value: string) => storage.set(key, value) });
  vi.stubGlobal('caches', {
    has: async (name: string) => caches.has(name),
    delete: async (name: string) => caches.delete(name),
    open: async (name: string) => {
      const entries = caches.get(name) ?? new Map<string, string>();
      caches.set(name, entries);
      return { put: async (key: string, value: Response) => void entries.set(key, await value.text()), delete: async (key: string) => entries.delete(key) };
    },
  });
});

describe('turning notifications on', () => {
  it('registers this browser for the account', async () => {
    const page = await open('me');
    expect(page.pushStatus()).toBe('off');
    expect(await page.turnOnReviewNotifications()).toBe('granted');
    expect(page.pushStatus()).toBe('on');
    expect(calls()).toEqual([['registerPushDevice', { fid: 'fid', platform: 'web' }]]);
    expect(workerAccount()).toBe('me');
    expect(countMetric).toHaveBeenCalledWith('review_notifications.opt_in', { platform: 'web', outcome: 'granted' });
  });

  it('does nothing if the browser says no', async () => {
    const page = await open('me');
    answer = 'denied';
    expect(await page.turnOnReviewNotifications()).toBe('denied');
    expect(page.pushStatus()).toBe('blocked');
    expect(push.registerForPush).not.toHaveBeenCalled();
    expect(countMetric).toHaveBeenCalledWith('review_notifications.opt_in', { platform: 'web', outcome: 'denied' });
  });

  it('is off again if the backend can’t be reached', async () => {
    const page = await open('me');
    callFunction.mockRejectedValueOnce(new Error('down'));
    expect(await page.turnOnReviewNotifications()).toBe('failed');
    await settle();
    expect(page.pushStatus()).toBe('off');
    expect(subscription).toBeNull();
    expect(push.unregisterFromPush).toHaveBeenCalled();
  });

  it('isn’t offered without a key', async () => {
    expect((await open('me', '')).pushStatus()).toBe('unsupported');
  });
});

describe('later visits', () => {
  beforeEach(async () => {
    await (await open('me')).turnOnReviewNotifications();
    vi.clearAllMocks();
  });

  it('register again, telling the backend once a day', async () => {
    await open('me');
    expect(push.registerForPush).toHaveBeenCalledOnce();
    expect(calls()).toEqual([]);
    const now = Date.now();
    vi.spyOn(Date, 'now').mockReturnValue(now + DAY);
    await open('me');
    expect(calls()).toEqual([['registerPushDevice', { fid: 'fid', platform: 'web' }]]);
    vi.mocked(Date.now).mockRestore();
  });

  it('send a new installation ID at once', async () => {
    push.registerForPush.mockResolvedValue('new');
    await open('me');
    expect(calls()).toEqual([['registerPushDevice', { fid: 'new', platform: 'web' }]]);
  });

  it('start over if the browser dropped the subscription', async () => {
    subscription = null;
    await open('me');
    expect(push.unregisterFromPush).toHaveBeenCalledBefore(push.registerForPush);
    expect(calls()).toEqual([['registerPushDevice', { fid: 'fid', platform: 'web' }]]);
  });

  it('don’t register while notifications are blocked', async () => {
    permission = 'denied';
    expect((await open('me')).pushStatus()).toBe('blocked');
    expect(push.registerForPush).not.toHaveBeenCalled();
  });

  it('fetch an answer that arrived meanwhile, once', async () => {
    caches.get('review-notifications')!.set(ARRIVED, '');
    await open('me');
    expect(refreshReviewResponses).toHaveBeenCalledOnce();
    onMessage({ data: ARRIVED });
    await settle();
    expect(refreshReviewResponses).toHaveBeenCalledOnce();
  });
});

describe('turning notifications off', () => {
  it('unregisters this browser everywhere', async () => {
    const page = await open('me');
    await page.turnOnReviewNotifications();
    page.turnOffReviewNotifications();
    await settle();
    expect(page.pushStatus()).toBe('off');
    expect(calls().at(-1)).toEqual(['unregisterPushDevice', { fid: 'fid' }]);
    expect(subscription).toBeNull();
    expect(workerAccount()).toBeUndefined();
  });

  it('stops them when offline too, and finishes on the next visit', async () => {
    const page = await open('me');
    await page.turnOnReviewNotifications();
    push.unregisterFromPush.mockRejectedValueOnce(new Error('offline'));
    page.turnOffReviewNotifications();
    await settle();
    expect(subscription).toBeNull();
    await open('me');
    expect(push.unregisterFromPush).toHaveBeenCalledTimes(2);
    await open('me');
    expect(push.unregisterFromPush).toHaveBeenCalledTimes(2);
  });
});

describe('signing out', () => {
  it('unregisters first, and registers for whoever signs in next', async () => {
    const page = await open('me');
    await page.turnOnReviewNotifications();
    await account.beforeSignOut();
    expect(calls().at(-1)).toEqual(['unregisterPushDevice', { fid: 'fid' }]);
    expect(workerAccount()).toBeUndefined();
    await signIn(null);
    await signIn('you');
    expect(calls().at(-1)).toEqual(['registerPushDevice', { fid: 'fid', platform: 'web' }]);
    expect(workerAccount()).toBe('you');
  });

  it('isn’t held up by a backend that doesn’t answer', async () => {
    const page = await open('me');
    await page.turnOnReviewNotifications();
    callFunction.mockReturnValue(new Promise(() => {}));
    vi.useFakeTimers();
    const done = vi.fn();
    void account.beforeSignOut().then(done);
    await vi.advanceTimersByTimeAsync(3000);
    expect(done).toHaveBeenCalled();
  });

  it('does nothing for someone who never turned them on', async () => {
    await open('me');
    await signOut();
    expect(calls()).toEqual([]);
    expect(push.unregisterFromPush).not.toHaveBeenCalled();
  });
});

describe('review emails', () => {
  it('are on for an account that never chose', async () => {
    const page = await open('me');
    getDoc.mockResolvedValue({ data: () => undefined });
    await page.loadReviewEmails();
    await page.loadReviewEmails();
    expect(getDoc.mock.calls).toEqual([['notificationSettings/me']]);
  });

  it('are turned off through the backend, which says if it failed', async () => {
    const page = await open('me');
    await page.setReviewEmails(false);
    expect(calls()).toEqual([['setReviewEmails', { enabled: false }]]);
    callFunction.mockRejectedValue(new Error('down'));
    await expect(page.setReviewEmails(true)).rejects.toThrow('down');
  });
});
