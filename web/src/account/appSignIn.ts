import { useEffect, useState } from 'preact/hooks';
import { errorCode, isExpected } from '../model/errors';
import { reportError } from '../sentry';
import { callFunction, describeAuthError, sendEmailLink, signInWithToken, subscribeAccount } from './account';

/**
 * Signing in to the site installed on an iPhone's or iPad's Home Screen. iOS gives it storage apart from Safari's, where
 * emailed links open, so a link can't sign it in. It asks for a code as a TV does (the backend's tvSignIn.ts), the
 * link takes the code to Safari, and once it's approved there (`/app`) the installed app gets a token for the account.
 */

/** A sign-in waiting to be approved in Safari */
export interface AppSignIn {
  /** The 8 letters to check or type in Safari */
  code: string;
  /** Where the link was sent, or null if the code is typed in Safari instead */
  email: string | null;
}

/** What's stored while waiting: iOS often closes the app while its user is in Mail. The secret only works once, for 10 minutes. */
interface Stored extends AppSignIn {
  secret: string;
  /** Epoch ms */
  expiresAt: number;
  pollMs: number;
}

export interface AppSignInState {
  waiting: AppSignIn | null;
  /** Why the last one didn't work, or '' */
  problem: string;
}

const KEY = 'tabslite:appSignIn';
const EXPIRED = 'That code has expired. Try again.';

let current: Stored | null = null;
let state: AppSignInState = { waiting: null, problem: '' };
let timer: ReturnType<typeof setInterval> | undefined;
let polling = false;
const listeners = new Set<(s: AppSignInState) => void>();

/** Waits for `next` from now on, or for nothing, and says `problem` */
function wait(next: Stored | null, problem = '') {
  current = next;
  clearInterval(timer);
  if (next) timer = setInterval(() => void poll(), next.pollMs);
  try {
    if (next) localStorage.setItem(KEY, JSON.stringify(next));
    else localStorage.removeItem(KEY);
  } catch {
    // storage disabled: it's forgotten if the app closes
  }
  state = { waiting: next && { code: next.code, email: next.email }, problem };
  listeners.forEach((l) => l(state));
}

/** Gets a code and emails the link that carries it to `email`, or with null only shows it. Throws if either fails. */
export async function startAppSignIn(email: string | null): Promise<void> {
  const { secret, userCode, expiresInSeconds, pollIntervalSeconds } = await callFunction<{
    secret: string;
    userCode: string;
    expiresInSeconds: number;
    pollIntervalSeconds: number;
  }>('startTvSignIn');
  if (email) await sendEmailLink(email, userCode);
  wait({ secret, code: userCode, email, expiresAt: Date.now() + expiresInSeconds * 1000, pollMs: pollIntervalSeconds * 1000 });
}

/** Stops waiting, to sign in another way */
export function cancelAppSignIn(): void {
  wait(null);
}

/** Goes on waiting for a sign-in started before the app was closed. Call it once, at startup. */
export function resumeAppSignIn(): void {
  // back from Safari: iOS stopped the timer meanwhile
  document.addEventListener('visibilitychange', () => void poll());
  subscribeAccount(({ user }) => user && current && wait(null));
  try {
    const stored = JSON.parse(localStorage.getItem(KEY) ?? 'null') as Stored | null;
    if (stored) wait(stored);
  } catch {
    return;
  }
  void poll();
}

/** Asks whether the code was approved, and signs in if so */
async function poll(): Promise<void> {
  const asked = current;
  if (!asked || polling || document.visibilityState !== 'visible') return;
  polling = true;
  try {
    // asked even once it has expired here, as the device's clock may be wrong; only the server's answer counts
    const answer = await callFunction<{ status: 'pending' | 'expired' } | { status: 'approved'; token: string }>('pollTvSignIn', { secret: asked.secret });
    if (current !== asked) return;
    if (answer.status === 'expired') wait(null, EXPIRED);
    if (answer.status !== 'approved') return;
    try {
      await signInWithToken(answer.token);
      wait(null);
    } catch (e) {
      // the code is used up, so asking again can't help
      if (!isExpected(e, navigator.onLine)) reportError(e, 'account.app_sign_in');
      wait(null, describeAuthError(e) || EXPIRED);
    }
  } catch (e) {
    // no connection for now: the next poll may get through
    if (!isExpected(e, navigator.onLine) && errorCode(e) !== 'functions/unavailable') reportError(e, 'account.app_sign_in');
    if (current === asked && Date.now() > asked.expiresAt) wait(null, EXPIRED);
  } finally {
    polling = false;
  }
}

/** The sign-in being waited for, kept up to date */
export function useAppSignIn(): AppSignInState {
  const [s, set] = useState(state);
  useEffect(() => {
    set(state);
    listeners.add(set);
    return () => void listeners.delete(set);
  }, []);
  return s;
}
