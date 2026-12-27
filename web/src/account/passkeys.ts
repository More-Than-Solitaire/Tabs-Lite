import { useEmulators } from '../firebase';
import { errorCode } from '../model/errors';
import { passkeyName } from '../model/passkeyName';
import { callFunction, getAccount, loadAuth, measureSignIn, startSession } from './account';

/**
 * Passkeys: signing in with this device's fingerprint, face or PIN. Firebase Auth has none, so the backend's `passkeys.ts`
 * checks them and answers with a token for the account. One is added to an account that exists; it never makes one.
 */

/** One of the account's passkeys, as the backend lists it */
export interface Passkey {
  id: string;
  name: string;
  /** Epoch ms */
  createdAt: number;
  /** Epoch ms, to within a day, or null if it was never used */
  lastUsedAt: number | null;
}

/** The only site passkeys work on, as they belong to it (the backend's `RP_ID`) */
const PASSKEY_HOST = 'tabslite.com';

/** The person has to show it's them, by signing in again, before adding a passkey */
export class SignInAgainError extends Error {}

/** Whether passkeys can be used in this browser and on this copy of the site (not on a preview). */
export function passkeysAvailable(): boolean {
  return typeof PublicKeyCredential === 'function' && location.hostname === (useEmulators ? 'localhost' : PASSKEY_HOST);
}

/** Asks for a passkey of any account, and returns the backend's token for that account. */
async function askForPasskey(): Promise<string> {
  const { options } = await callFunction<{ options: string }>('startPasskeySignIn');
  const { startAuthentication } = await import('@simplewebauthn/browser');
  const response = await startAuthentication({ optionsJSON: JSON.parse(options) });
  const { token } = await callFunction<{ token: string }>('finishPasskeySignIn', { response: JSON.stringify(response) });
  return token;
}

/** Signs in to whichever account the passkey the user picks belongs to. */
export async function signInWithPasskey(): Promise<void> {
  await measureSignIn('passkey', async () => startSession(await askForPasskey()));
}

/** Whether the signed-in account can confirm it's them with Google */
export async function canConfirmWithGoogle(): Promise<boolean> {
  const { currentUser } = await loadAuth();
  return !!currentUser?.providerData.some((p) => p.providerId === 'google.com');
}

/** Signs the same account in again with Google, so a passkey can be added. */
export async function confirmWithGoogle(): Promise<void> {
  const { currentUser } = await loadAuth();
  if (!currentUser) throw new Error('Sign in first.');
  const { reauthenticateWithPopup, GoogleAuthProvider } = await import('firebase/auth');
  await reauthenticateWithPopup(currentUser, new GoogleAuthProvider());
}

/** Signs the same account in again with one of its passkeys, so another can be added. */
export async function confirmWithPasskey(): Promise<void> {
  const uid = getAccount().user?.uid;
  const token = await askForPasskey();
  // signing in with another account's passkey would switch accounts in the middle of adding one
  if (tokenUid(token) !== uid) throw new Error('That passkey is for another account.');
  await startSession(token);
}

/** The account a custom token signs in to */
function tokenUid(token: string): unknown {
  const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
  return (JSON.parse(atob(payload)) as { uid?: unknown }).uid;
}

/** Adds a passkey of this device to the signed-in account. Throws SignInAgainError if they signed in too long ago. */
export async function addPasskey(): Promise<Passkey> {
  try {
    const { options } = await callFunction<{ options: string }>('startPasskeyRegistration');
    const { startRegistration } = await import('@simplewebauthn/browser');
    const response = await startRegistration({ optionsJSON: JSON.parse(options) });
    const name = passkeyName(navigator.userAgent);
    return (await callFunction<{ passkey: Passkey }>('finishPasskeyRegistration', { response: JSON.stringify(response), name })).passkey;
  } catch (e) {
    const isTooOld = errorCode(e) === 'functions/failed-precondition' && (e as { details?: unknown }).details === 'recent-login';
    throw isTooOld ? new SignInAgainError('Sign in again to add a passkey.') : e;
  }
}

/** The signed-in account's passkeys, oldest first. */
export async function listPasskeys(): Promise<Passkey[]> {
  return (await callFunction<{ passkeys: Passkey[] }>('listPasskeys')).passkeys;
}

/** Stops a passkey from signing in to the account. The device still offers it until it's deleted there. */
export async function removePasskey(id: string): Promise<void> {
  await callFunction('deletePasskey', { id });
}
