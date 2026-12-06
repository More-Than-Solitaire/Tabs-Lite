import { initializeApp } from 'firebase/app';
import { connectFirestoreEmulator, getFirestore } from 'firebase/firestore/lite';

const apiKey = import.meta.env.VITE_FIREBASE_API_KEY;
if (!apiKey) {
  throw new Error('VITE_FIREBASE_API_KEY is not set (see web/.env).');
}

/**
 * Local development against the Firebase emulators (`VITE_USE_EMULATORS=true` in `.env.local`):
 * Firestore on 8080, Auth on 9099, Functions on 5001, as in the backend repo's firebase.json.
 */
export const useEmulators = import.meta.env.VITE_USE_EMULATORS === 'true';

export const projectId = useEmulators ? import.meta.env.VITE_EMULATOR_PROJECT_ID || 'demo-tabslite' : 'tabslite';

export const app = initializeApp({
  apiKey,
  projectId,
  // Hosting serves the Auth helper pages (/__/auth/handler) used by Google sign-in.
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN || 'tabslite.firebaseapp.com',
  appId: import.meta.env.VITE_FIREBASE_APP_ID || undefined,
});

/** Firestore Lite: plain REST reads, no realtime listeners or offline cache. */
export const db = getFirestore(app);

if (useEmulators) connectFirestoreEmulator(db, '127.0.0.1', 8080);
