/**
 * The account's playlist documents as they change, with the full Firestore SDK, whose listeners read
 * every document once and then only the ones that change. The rest of the site uses Firestore Lite, which
 * is much smaller but can't listen, so import this only on demand, for accounts that sync.
 */
import { collection, connectFirestoreEmulator, getFirestore, limit, onSnapshot, query, setLogLevel, where, type DocumentData } from 'firebase/firestore';
import { app, EMULATOR, useEmulators } from '../firebase';
import { MAX_PLAYLISTS, PLAYLISTS } from '../model/remotePlaylists';

setLogLevel('error'); // as for Firestore Lite in firebase.ts
const db = getFirestore(app);
if (useEmulators) connectFirestoreEmulator(db, EMULATOR.host, EMULATOR.firestorePort);

/**
 * Calls `onDocs` with the live (not deleted) playlist documents of `uid` by ID, now and whenever one
 * changes, or with null while there's no connection. Tombstones are kept for good, so they aren't read here: the sync
 * reads the ones it needs by ID. `onError` means it has stopped. Returns a function
 * that stops it.
 */
export function listenToPlaylists(uid: string, onDocs: (docs: Map<string, DocumentData> | null) => void, onError: (e: unknown) => void): () => void {
  const stop = onSnapshot(
    query(collection(db, PLAYLISTS), where('ownerUid', '==', uid), where('deleted', '==', false), limit(MAX_PLAYLISTS)),
    // so losing the connection and getting it back are noticed though no document changed
    { includeMetadataChanges: true },
    (snapshot) => {
      if (snapshot.metadata.fromCache) return onDocs(null);
      // playlists past the limit would look like ones the account doesn't have
      if (snapshot.size >= MAX_PLAYLISTS) {
        stop();
        return onError(new Error('Too many playlists to sync'));
      }
      onDocs(new Map(snapshot.docs.map((d) => [d.id, d.data()])));
    },
    onError,
  );
  return stop;
}
