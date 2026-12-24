/**
 * The Firestore side of connecting a phone to the TV page (`/cast`): one `castPairings/{code}` document per code,
 * which the TV creates, the phone writes its WebRTC offer to, and the TV answers in. It uses the full Firestore SDK
 * for its listener, so only the TV page imports this (as `livePlaylists.ts` is only imported on demand).
 */
import { initializeApp, type FirebaseApp } from 'firebase/app';
import {
  browserLocalPersistence,
  connectAuthEmulator,
  indexedDBLocalPersistence,
  inMemoryPersistence,
  initializeAuth,
  signInAnonymously,
} from 'firebase/auth';
import {
  connectFirestoreEmulator,
  deleteDoc,
  doc,
  getFirestore,
  onSnapshot,
  serverTimestamp,
  setDoc,
  setLogLevel,
  Timestamp,
  updateDoc,
  type Firestore,
} from 'firebase/firestore';
import { loadAuth, whenAccountReady } from '../account/account';
import { app, EMULATOR, useEmulators } from '../firebase';
import { newCastCode, PAIRING_LIFETIME_MS } from '../model/castCode';
import { errorCode } from '../model/errors';

setLogLevel('error'); // as for Firestore Lite in firebase.ts

/** The collection of pairing documents, as in the backend's rules */
const CAST_PAIRINGS = 'castPairings';
/** How many codes to try before giving up: a collision is one in hundreds of millions, so more means something else is wrong */
const CREATE_ATTEMPTS = 5;

/** The Firestore the page signals through and the uid it's signed in as */
interface Signaling {
  db: Firestore;
  uid: string;
}

/** A code the TV shows, with its document */
export interface Pairing {
  code: string;
  /** When the document stops being valid, in ms since the epoch */
  expiresAt: number;
}

let signaling: Promise<Signaling> | null = null;

/**
 * The account signed in on this browser, or else an anonymous one. The anonymous one lives in a Firebase app of its
 * own, so the rest of the site never sees it as somebody signed in.
 */
function getSignaling(): Promise<Signaling> {
  signaling ??= (async () => {
    const account = await whenAccountReady();
    if (account.user) {
      await loadAuth();
      return { db: firestoreFor(app), uid: account.user.uid };
    }
    const tvApp = initializeApp(app.options, 'tv-cast');
    // kept on the TV, so reloading the page doesn't make another anonymous account
    const auth = initializeAuth(tvApp, { persistence: [indexedDBLocalPersistence, browserLocalPersistence, inMemoryPersistence] });
    if (useEmulators) connectAuthEmulator(auth, `http://${EMULATOR.host}:${EMULATOR.authPort}`, { disableWarnings: true });
    await auth.authStateReady();
    const user = auth.currentUser ?? (await signInAnonymously(auth)).user;
    return { db: firestoreFor(tvApp), uid: user.uid };
  })();
  // so the next code tries again
  signaling.catch(() => (signaling = null));
  return signaling;
}

/** The apps whose Firestore is already pointed at the emulator, which may only be done once */
const onEmulator = new WeakSet<FirebaseApp>();

/** The full SDK's Firestore for `firebaseApp`, on the emulator in development */
function firestoreFor(firebaseApp: FirebaseApp): Firestore {
  const db = getFirestore(firebaseApp);
  // the TV page doesn't load livePlaylists.ts, the only other module that connects it
  if (useEmulators && !onEmulator.has(firebaseApp)) {
    onEmulator.add(firebaseApp);
    connectFirestoreEmulator(db, EMULATOR.host, EMULATOR.firestorePort);
  }
  return db;
}

/** Served by Hosting itself, and never from the service worker's cache, whose copy has an old date */
const CLOCK_URL = '/.well-known/assetlinks.json';

/** How far the server's clock is ahead of this device's, in ms, or 0 if it can't be told: TVs' clocks can be wrong. */
async function clockOffset(): Promise<number> {
  try {
    const response = await fetch(CLOCK_URL, { method: 'HEAD', cache: 'no-store' });
    return (Date.parse(response.headers.get('date') ?? '') || Date.now()) - Date.now();
  } catch {
    return 0;
  }
}

/** Creates a pairing document with a new code, never overwriting another TV's. Throws if Firestore refuses. */
export async function createPairing(): Promise<Pairing> {
  const { db, uid } = await getSignaling();
  // the rules compare when it expires with their own clock, and refuse a time too far from it
  const offset = await clockOffset();
  for (let attempt = 1; ; attempt++) {
    const code = newCastCode();
    const expiresAt = Date.now() + PAIRING_LIFETIME_MS;
    const ref = doc(db, CAST_PAIRINGS, code);
    try {
      // no read first: the rules refuse reading a code that doesn't exist. Setting one that does is an update, which
      // they refuse too, so a refusal means another TV has the code.
      await setDoc(ref, { tvUid: uid, createdAt: serverTimestamp(), expiresAt: Timestamp.fromMillis(expiresAt + offset) });
      return { code, expiresAt };
    } catch (e) {
      const taken = errorCode(e) === 'permission-denied';
      if (!taken || attempt >= CREATE_ATTEMPTS) throw e;
    }
  }
}

/**
 * Calls `onOffer` with the phone's offer (the JSON text it wrote) once it's there, and `onError` if listening fails.
 * Returns a function that stops listening.
 */
export async function listenForOffer(code: string, onOffer: (offer: string) => void, onError: (e: unknown) => void): Promise<() => void> {
  const { db } = await getSignaling();
  let answered = false;
  return onSnapshot(
    doc(db, CAST_PAIRINGS, code),
    (snapshot) => {
      const offer = snapshot.get('offer');
      if (answered || typeof offer !== 'string') return;
      answered = true;
      onOffer(offer);
    },
    onError,
  );
}

/** Writes the TV's answer (JSON text) for the phone to read */
export async function sendAnswer(code: string, answer: string): Promise<void> {
  const { db } = await getSignaling();
  await updateDoc(doc(db, CAST_PAIRINGS, code), { answer });
}

/** Deletes the pairing document of `code`, which the phone no longer needs; best effort, since it expires anyway */
export async function deletePairing(code: string): Promise<void> {
  try {
    const { db } = await getSignaling();
    await deleteDoc(doc(db, CAST_PAIRINGS, code));
  } catch (e) {
    console.warn("Couldn't delete a cast pairing", e);
  }
}
