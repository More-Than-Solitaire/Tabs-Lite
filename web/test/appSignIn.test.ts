import { afterEach, beforeEach, expect, it, vi } from 'vitest';

const account = vi.hoisted(() => ({
  callFunction: vi.fn(),
  sendEmailLink: vi.fn(),
  signInWithToken: vi.fn(),
  describeAuthError: () => 'It failed',
  subscribeAccount: vi.fn(),
}));
vi.mock('../src/account/account', () => account);
vi.mock('../src/sentry', () => ({ reportError: vi.fn() }));

const started = { secret: 'BCDFGHJK.x', userCode: 'BCDFGHJK', expiresInSeconds: 600, pollIntervalSeconds: 5 };
const KEY = 'tabslite:appSignIn';
let storage: Map<string, string>;
let page: EventTarget & { visibilityState: string };
let answer: () => unknown;

/** Opens the app afresh, keeping what it stored */
async function open() {
  vi.clearAllTimers();
  vi.resetModules();
  page = Object.assign(new EventTarget(), { visibilityState: 'visible' });
  vi.stubGlobal('document', page);
  const app = await import('../src/account/appSignIn');
  app.resumeAppSignIn();
  return app;
}

const polls = () => account.callFunction.mock.calls.filter(([name]) => name === 'pollTvSignIn').length;

beforeEach(() => {
  vi.useFakeTimers();
  vi.clearAllMocks();
  storage = new Map();
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => storage.set(key, value),
    removeItem: (key: string) => storage.delete(key),
  });
  answer = () => ({ status: 'pending' });
  account.callFunction.mockImplementation(async (name: string) => (name === 'startTvSignIn' ? started : answer()));
});
afterEach(() => void vi.useRealTimers());

it('emails a link with the code, and signs in once it is approved', async () => {
  const app = await open();
  await app.startAppSignIn('a@example.com');
  expect(account.sendEmailLink).toHaveBeenCalledWith('a@example.com', 'BCDFGHJK');
  await vi.advanceTimersByTimeAsync(5000);
  expect(account.signInWithToken).not.toHaveBeenCalled();
  answer = () => ({ status: 'approved', token: 't' });
  await vi.advanceTimersByTimeAsync(5000);
  expect(account.signInWithToken).toHaveBeenCalledExactlyOnceWith('t');
  expect(storage.has(KEY)).toBe(false);
  const asked = polls();
  await vi.advanceTimersByTimeAsync(20_000);
  expect(polls()).toBe(asked);
});

it('carries on after iOS closed the app while its user was in Mail', async () => {
  await (await open()).startAppSignIn(null);
  answer = () => ({ status: 'approved', token: 't' });
  await open();
  await vi.advanceTimersByTimeAsync(0);
  expect(account.signInWithToken).toHaveBeenCalledExactlyOnceWith('t');
});

it('asks only while the app is showing, and at once on coming back', async () => {
  await (await open()).startAppSignIn(null);
  page.visibilityState = 'hidden';
  await vi.advanceTimersByTimeAsync(30_000);
  expect(polls()).toBe(0);
  page.visibilityState = 'visible';
  page.dispatchEvent(new Event('visibilitychange'));
  await vi.advanceTimersByTimeAsync(0);
  expect(polls()).toBe(1);
});

it('keeps waiting through a lost connection, and stops at an expired code', async () => {
  await (await open()).startAppSignIn(null);
  answer = () => {
    throw new TypeError('Failed to fetch');
  };
  await vi.advanceTimersByTimeAsync(5000);
  expect(storage.has(KEY)).toBe(true);
  answer = () => ({ status: 'expired' });
  await vi.advanceTimersByTimeAsync(5000);
  expect(storage.has(KEY)).toBe(false);
});

it("doesn't wait for a link that couldn't be sent", async () => {
  account.sendEmailLink.mockRejectedValueOnce(new Error('no'));
  await expect((await open()).startAppSignIn('a@example.com')).rejects.toThrow('no');
  expect(storage.has(KEY)).toBe(false);
});
