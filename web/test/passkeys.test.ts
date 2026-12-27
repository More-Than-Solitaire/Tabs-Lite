import { beforeEach, expect, it, vi } from 'vitest';

const account = vi.hoisted(() => ({
  callFunction: vi.fn(),
  getAccount: () => ({ user: { uid: 'alice' } }),
  loadAuth: vi.fn(),
  measureSignIn: vi.fn(async (_method: string, signIn: () => Promise<void>) => signIn()),
  startSession: vi.fn(),
}));
const browser = vi.hoisted(() => ({ startAuthentication: vi.fn(), startRegistration: vi.fn() }));
vi.mock('../src/account/account', () => account);
vi.mock('../src/firebase', () => ({ useEmulators: false }));
vi.mock('@simplewebauthn/browser', () => browser);

import { addPasskey, confirmWithPasskey, passkeysAvailable, SignInAgainError, signInWithPasskey } from '../src/account/passkeys';

/** A custom token for `uid` */
const tokenFor = (uid: string) => `h.${btoa(JSON.stringify({ uid })).replace(/=/g, '')}.s`;
let answers: Record<string, () => unknown>;

beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal('navigator', { userAgent: 'Chrome Windows' });
  vi.stubGlobal('location', { hostname: 'tabslite.com' });
  vi.stubGlobal('PublicKeyCredential', class {});
  answers = {
    startPasskeySignIn: () => ({ options: '{"challenge":"c"}' }),
    finishPasskeySignIn: () => ({ token: tokenFor('alice') }),
    startPasskeyRegistration: () => ({ options: '{"challenge":"r"}' }),
    finishPasskeyRegistration: () => ({ passkey: { id: '1' } }),
  };
  account.callFunction.mockImplementation(async (name: string) => answers[name]());
  browser.startAuthentication.mockResolvedValue({ id: 'answer' });
  browser.startRegistration.mockResolvedValue({ id: 'made' });
});

it('signs in with the token for the passkey picked', async () => {
  await signInWithPasskey();
  expect(browser.startAuthentication).toHaveBeenCalledWith({ optionsJSON: { challenge: 'c' } });
  expect(account.callFunction).toHaveBeenLastCalledWith('finishPasskeySignIn', { response: '{"id":"answer"}' });
  expect(account.startSession).toHaveBeenCalledExactlyOnceWith(tokenFor('alice'));
  expect(account.measureSignIn).toHaveBeenCalledWith('passkey', expect.anything());
});

it("doesn't switch accounts when confirming with another account's passkey", async () => {
  await confirmWithPasskey();
  expect(account.startSession).toHaveBeenCalledTimes(1);
  answers.finishPasskeySignIn = () => ({ token: tokenFor('bob') });
  await expect(confirmWithPasskey()).rejects.toThrow('another account');
  expect(account.startSession).toHaveBeenCalledTimes(1);
});

it('adds a passkey named after the browser, and says when to sign in again', async () => {
  expect(await addPasskey()).toEqual({ id: '1' });
  expect(account.callFunction).toHaveBeenLastCalledWith('finishPasskeyRegistration', { response: '{"id":"made"}', name: 'Chrome on Windows' });

  const refuse = (details?: string) => () => {
    throw Object.assign(new Error('no'), { code: 'functions/failed-precondition', details });
  };
  answers.startPasskeyRegistration = refuse('recent-login');
  await expect(addPasskey()).rejects.toBeInstanceOf(SignInAgainError);
  answers.startPasskeyRegistration = refuse();
  await expect(addPasskey()).rejects.not.toBeInstanceOf(SignInAgainError);
});

it('is only offered on the site passkeys belong to, in a browser that has them', () => {
  expect(passkeysAvailable()).toBe(true);
  vi.stubGlobal('location', { hostname: 'tabslite--pr-1.web.app' });
  expect(passkeysAvailable()).toBe(false);
  vi.stubGlobal('location', { hostname: 'tabslite.com' });
  vi.stubGlobal('PublicKeyCredential', undefined);
  expect(passkeysAvailable()).toBe(false);
});
