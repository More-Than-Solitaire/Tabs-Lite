import { initializeApp } from 'firebase/app';
import { connectFirestoreEmulator, getFirestore, setLogLevel } from 'firebase/firestore/lite';

const apiKey = import.meta.env.VITE_FIREBASE_API_KEY;
if (!apiKey) {
  throw new Error('VITE_FIREBASE_API_KEY is not set (see web/.env).');
}

/** Local development against the Firebase emulators (`VITE_USE_EMULATORS=true` in `.env.local`). */
export const useEmulators = import.meta.env.VITE_USE_EMULATORS === 'true';

/** Where the emulators listen, as in the backend repo's firebase.json. */
export const EMULATOR = { host: '127.0.0.1', firestorePort: 8080, authPort: 9099, functionsPort: 5001 };

export const projectId = useEmulators ? import.meta.env.VITE_EMULATOR_PROJECT_ID || 'demo-tabslite' : 'tabslite';

export const app = initializeApp({
  apiKey,
  projectId,
  // Hosting serves the Auth helper pages (/__/auth/handler) used by Google sign-in.
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN || 'tabslite.firebaseapp.com',
  // the project's number, which push messages need
  messagingSenderId: '442430777802',
  appId: import.meta.env.VITE_FIREBASE_APP_ID || undefined,
});

/*
 * Its warnings quote the failed request, with the account's ID in it, and warnings are sent to Sentry.
 * Whatever asked for it gets the error anyway.
 */
setLogLevel('error');

/** Firestore Lite: plain REST reads, no realtime listeners or offline cache. */
export const db = getFirestore(app);

if (useEmulators) connectFirestoreEmulator(db, EMULATOR.host, EMULATOR.firestorePort);
