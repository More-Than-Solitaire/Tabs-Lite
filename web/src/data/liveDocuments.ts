/**
 * The account's playlist, tag and saved search documents as they change, with the full Firestore SDK, whose listeners read
 * every document once and then only the ones that change. The rest of the site uses Firestore Lite, which
 * is much smaller but can't listen, so import this only on demand, for accounts that sync.
 */
import { collection, connectFirestoreEmulator, getFirestore, limit, onSnapshot, query, setLogLevel, where, type DocumentData, type Query } from 'firebase/firestore';
import { app, EMULATOR, useEmulators } from '../firebase';
import { MAX_PLAYLISTS, PLAYLISTS } from '../model/remotePlaylists';
import { MAX_SYNCED_SEARCHES, savedSearchesCollection } from '../model/remoteSavedSearches';
import { MAX_SYNCED_TAGS, tagsCollection } from '../model/remoteTags';

setLogLevel('error'); // as for Firestore Lite in firebase.ts
const db = getFirestore(app);
if (useEmulators) connectFirestoreEmulator(db, EMULATOR.host, EMULATOR.firestorePort);

/** Gets the documents by ID, now and whenever one changes, or null while there's no connection */
type OnDocs = (docs: Map<string, DocumentData> | null) => void;

/**
 * Calls `onDocs` with the live (not deleted) playlist documents of `uid`. Tombstones are kept for good, so they aren't read here: the sync
 * reads the ones it needs by ID. `onError` means it has stopped. Returns a function that stops it.
 */
export const listenToPlaylists = (uid: string, onDocs: OnDocs, onError: (e: unknown) => void) =>
  listen(query(collection(db, PLAYLISTS), where('ownerUid', '==', uid), where('deleted', '==', false), limit(MAX_PLAYLISTS)), MAX_PLAYLISTS, onDocs, onError);

/** As `listenToPlaylists`, for the tags of `uid` */
export const listenToTags = (uid: string, onDocs: OnDocs, onError: (e: unknown) => void) =>
  listen(query(collection(db, tagsCollection(uid)), where('deleted', '==', false), limit(MAX_SYNCED_TAGS)), MAX_SYNCED_TAGS, onDocs, onError);

/** As `listenToPlaylists`, for the saved searches of `uid` */
export const listenToSavedSearches = (uid: string, onDocs: OnDocs, onError: (e: unknown) => void) =>
  listen(query(collection(db, savedSearchesCollection(uid)), where('deleted', '==', false), limit(MAX_SYNCED_SEARCHES)), MAX_SYNCED_SEARCHES, onDocs, onError);

/** Listens to `documents`, which has at most `max` */
function listen(documents: Query, max: number, onDocs: OnDocs, onError: (e: unknown) => void): () => void {
  const stop = onSnapshot(
    documents,
    // so losing the connection and getting it back are noticed though no document changed
    { includeMetadataChanges: true },
    (snapshot) => {
      if (snapshot.metadata.fromCache) return onDocs(null);
      // documents past the limit would look like ones the account doesn't have
      if (snapshot.size >= max) {
        stop();
        return onError(new Error('Too many documents to sync'));
      }
      onDocs(new Map(snapshot.docs.map((d) => [d.id, d.data()])));
    },
    onError,
  );
  return stop;
}
