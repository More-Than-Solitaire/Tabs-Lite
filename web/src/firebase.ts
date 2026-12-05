import { initializeApp } from 'firebase/app';
import { getFirestore } from 'firebase/firestore/lite';

const apiKey = import.meta.env.VITE_FIREBASE_API_KEY;
if (!apiKey) {
  throw new Error('VITE_FIREBASE_API_KEY is not set. Copy web/.env.example to web/.env.local and fill it in.');
}

const app = initializeApp({
  apiKey,
  projectId: 'tabslite',
  appId: import.meta.env.VITE_FIREBASE_APP_ID || undefined,
});

/** Firestore Lite: plain REST reads, no realtime listeners or offline cache. */
export const db = getFirestore(app);
