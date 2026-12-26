import { beforeEach, expect, it, vi } from 'vitest';

const getDoc = vi.hoisted(() => vi.fn());
const auth = vi.hoisted(() => ({
  onUser: (_: unknown) => {},
  fails: false,
  currentUser: null as unknown,
  updatePassword: vi.fn(),
  reauthenticateWithPopup: vi.fn(),
}));
vi.mock('../src/firebase', () => ({ app: {}, db: {}, EMULATOR: {}, useEmulators: false }));
vi.mock('firebase/firestore/lite', () => ({
  doc: vi.fn(),
  getDoc,
  Timestamp: class {
    constructor(private millis: number) {}
    toDate = () => new Date(this.millis);
  },
}));
vi.mock('firebase/auth', () => ({
  getAuth: () => {
    if (auth.fails) throw new Error('Failed to fetch dynamically imported module');
    return auth;
  },
  updatePassword: auth.updatePassword,
  reauthenticateWithPopup: auth.reauthenticateWithPopup,
  GoogleAuthProvider: class {},
  connectAuthEmulator: vi.fn(),
  onAuthStateChanged: (_: unknown, listener: (user: unknown) => void) => (auth.onUser = listener),
}));

const HOUR = 60 * 60 * 1000;
const user = (uid: string) => ({ uid, email: null, displayName: null });
const offline = () => getDoc.mockRejectedValue(new Error('offline'));
let storage: Map<string, string>;
let page: EventTarget;

async function online(expiresIn: number, sources = {}) {
  const { Timestamp } = (await import('firebase/firestore/lite')) as unknown as { Timestamp: new (millis: number) => unknown };
  const data = { active: true, expiresAt: new Timestamp(Date.now() + expiresIn), sources };
  getDoc.mockResolvedValue({ exists: () => true, data: () => data });
}

/** Opens the page afresh, keeping what the browser stored, with `uid`'s session restored */
async function open(uid: string) {
  vi.resetModules();
  page = new EventTarget();
  vi.stubGlobal('window', page);
  const account = await import('../src/account/account');
  account.initAccount();
  await account.loadAuth();
  auth.onUser(user(uid));
  await vi.waitFor(() => expect(account.getAccount().plusKnown).toBe(true));
  return account;
}

beforeEach(() => {
  storage = new Map();
  vi.stubGlobal('location', { href: 'https://tabslite.com/' });
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => storage.set(key, value),
    removeItem: (key: string) => storage.delete(key),
  });
  vi.spyOn(console, 'warn').mockImplementation(() => {});
});

it('keeps Pro when the page opens offline, until it expires', async () => {
  await online(HOUR);
  expect((await open('a')).getAccount().isPlus).toBe(true);
  offline();
  expect((await open('a')).getAccount().isPlus).toBe(true);
  vi.useFakeTimers({ now: Date.now() + 2 * HOUR, toFake: ['Date'] });
  expect((await open('a')).getAccount().isPlus).toBe(false);
  vi.useRealTimers();
});

it('shows saved Pro before the session is restored, and before the entitlement loads', async () => {
  await online(HOUR);
  await open('a');
  vi.resetModules();
  page = new EventTarget();
  vi.stubGlobal('window', page);
  getDoc.mockReturnValue(new Promise(() => {})); // a dead connection: nothing ever answers
  const account = await import('../src/account/account');
  account.initAccount();
  // nobody is signed in yet, so nothing is read as the account
  expect(account.getAccount()).toMatchObject({ isPlus: true, plusKnown: true, ready: false, user: null });
  await account.loadAuth();
  auth.onUser(user('a'));
  expect(account.getAccount()).toMatchObject({ isPlus: true, plusKnown: true, ready: true, user: { uid: 'a' } });
  // the saved Pro was another account's
  auth.onUser(user('b'));
  expect(account.getAccount()).toMatchObject({ isPlus: false, plusKnown: false, user: { uid: 'b' } });
});

it("doesn't wait forever for an account without saved Pro, and takes a late answer", async () => {
  vi.resetModules();
  page = new EventTarget();
  vi.stubGlobal('window', page);
  vi.useFakeTimers();
  try {
    let answer = (_: unknown) => {};
    getDoc.mockReturnValue(new Promise((resolve) => (answer = resolve)));
    const account = await import('../src/account/account');
    account.initAccount();
    await account.loadAuth();
    auth.onUser(user('a'));
    await vi.advanceTimersByTimeAsync(7000);
    expect(account.getAccount().plusKnown).toBe(false);
    await vi.advanceTimersByTimeAsync(2000);
    expect(account.getAccount()).toMatchObject({ plusKnown: true, isPlus: false });
    await online(HOUR);
    answer(await getDoc());
    await vi.advanceTimersByTimeAsync(0);
    expect(account.getAccount().isPlus).toBe(true);
  } finally {
    vi.useRealTimers();
  }
});

it('turns Pro off when it runs out while the page is open, unless it was renewed', async () => {
  await online(300);
  const account = await open('a');
  expect(account.getAccount().isPlus).toBe(true);
  await online(HOUR);
  const reads = getDoc.mock.calls.length;
  await vi.waitFor(() => expect(getDoc.mock.calls.length).toBeGreaterThan(reads));
  expect(account.getAccount().isPlus).toBe(true);

  await online(300);
  await account.refreshEntitlement();
  expect(account.getAccount().isPlus).toBe(true);
  await vi.waitFor(() => expect(account.getAccount().isPlus).toBe(false));
});

it('shows new Pro on returning to the page, checking at most every 5 minutes and only without Pro', async () => {
  const MINUTE = 60 * 1000;
  const start = Date.now();
  vi.useFakeTimers({ now: start, toFake: ['Date'] });
  try {
    getDoc.mockResolvedValue({ exists: () => false });
    const account = await open('a');
    expect(account.getAccount().isPlus).toBe(false);
    await online(24 * HOUR);
    const reads = getDoc.mock.calls.length;

    vi.setSystemTime(start + 4 * MINUTE);
    page.dispatchEvent(new Event('focus'));
    expect(getDoc.mock.calls.length).toBe(reads);

    vi.setSystemTime(start + 6 * MINUTE);
    page.dispatchEvent(new Event('focus'));
    page.dispatchEvent(new Event('focus'));
    await vi.waitFor(() => expect(account.getAccount().isPlus).toBe(true));
    expect(getDoc.mock.calls.length).toBe(reads + 1);

    vi.setSystemTime(start + 60 * MINUTE);
    page.dispatchEvent(new Event('focus'));
    expect(getDoc.mock.calls.length).toBe(reads + 1);

    auth.onUser(null);
    page.dispatchEvent(new Event('focus'));
    expect(getDoc.mock.calls.length).toBe(reads + 1);
  } finally {
    vi.useRealTimers();
  }
});

it('keeps a subscription on for 10 minutes past its end, while its renewal arrives', async () => {
  const MINUTE = 60 * 1000;
  const stripe = { stripe: { active: true } };
  await online(-5 * MINUTE, stripe);
  const account = await open('a');
  expect(account.getAccount().isPlus).toBe(true);
  await online(-11 * MINUTE, stripe);
  await account.refreshEntitlement();
  expect(account.getAccount().isPlus).toBe(false);
  // Pro that nothing renews ends when it says
  await online(-5 * MINUTE, { manual: { active: true } });
  await account.refreshEntitlement();
  expect(account.getAccount().isPlus).toBe(false);

  // the renewal is read at the end of the grace, if not before
  await online(300 - 10 * MINUTE, stripe);
  await account.refreshEntitlement();
  expect(account.getAccount().isPlus).toBe(true);
  await online(HOUR, stripe);
  const reads = getDoc.mock.calls.length;
  await vi.waitFor(() => expect(getDoc.mock.calls.length).toBeGreaterThan(reads));
  expect(account.getAccount().isPlus).toBe(true);
});

it("doesn't give one account's Pro to another, or keep it after signing out", async () => {
  await online(HOUR);
  const account = await open('a');
  offline();
  auth.onUser(user('b'));
  await vi.waitFor(() => expect(account.getAccount().plusKnown).toBe(true));
  expect(account.getAccount().isPlus).toBe(false);
  auth.onUser(null);
  expect((await open('a')).getAccount().isPlus).toBe(false);
});

it('tries again when the connection is back, and only after a failure', async () => {
  offline();
  const account = await open('a');
  expect(account.getAccount().isPlus).toBe(false);
  await online(HOUR);
  page.dispatchEvent(new Event('online'));
  await vi.waitFor(() => expect(account.getAccount().isPlus).toBe(true));
  const reads = getDoc.mock.calls.length;
  page.dispatchEvent(new Event('focus'));
  expect(getDoc.mock.calls.length).toBe(reads);
});

it('goes on signed out when Auth fails to load, then restores the session', async () => {
  await online(HOUR);
  storage.set('tabslite:signedIn', '1');
  vi.resetModules();
  page = new EventTarget();
  vi.stubGlobal('window', page);
  auth.fails = true;
  const account = await import('../src/account/account');
  account.initAccount();
  expect(await account.whenAccountReady()).toMatchObject({ user: null, plusKnown: true, restoreFailed: true });
  expect(storage.get('tabslite:signedIn')).toBe('1');

  auth.fails = false;
  page.dispatchEvent(new Event('online'));
  await account.loadAuth();
  auth.onUser(user('a'));
  await vi.waitFor(() => expect(account.getAccount()).toMatchObject({ user: { uid: 'a' }, isPlus: true, restoreFailed: false }));
});

it('sets a password, asking a Google account that signed in long ago to sign in again', async () => {
  const account = await open('alice');
  const signedInWith = (...ids: string[]) => (auth.currentUser = { providerData: ids.map((providerId) => ({ providerId })) });
  const tooOld = Object.assign(new Error('too old'), { code: 'auth/requires-recent-login' });

  signedInWith('google.com');
  auth.updatePassword.mockRejectedValueOnce(tooOld).mockResolvedValueOnce(undefined);
  await account.setPassword('correct horse');
  expect(auth.reauthenticateWithPopup).toHaveBeenCalledTimes(1);
  expect(auth.updatePassword).toHaveBeenCalledTimes(2);

  // an account that uses emailed links can't do that in a popup
  signedInWith('password');
  auth.updatePassword.mockRejectedValueOnce(tooOld);
  await expect(account.setPassword('correct horse')).rejects.toBe(tooOld);
  expect(auth.reauthenticateWithPopup).toHaveBeenCalledTimes(1);
  expect(account.describeAuthError(tooOld)).toContain('sign in again');
});

it('knows an admin without Pro, offline too, until someone else signs in', async () => {
  // what the backend writes for an account that never had Pro
  getDoc.mockResolvedValue({ exists: () => true, data: () => ({ active: false, sources: {}, admin: true }) });
  expect((await open('a')).getAccount()).toMatchObject({ isAdmin: true, isPlus: false, entitlement: { hasSources: false } });
  offline();
  const account = await open('a');
  expect(account.getAccount().isAdmin).toBe(true);

  await online(HOUR);
  auth.onUser(user('b'));
  expect(account.getAccount().isAdmin).toBe(false);
  await vi.waitFor(() => expect(account.getAccount().isPlus).toBe(true));
  expect(account.getAccount().isAdmin).toBe(false);
});
