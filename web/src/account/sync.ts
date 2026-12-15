import { collection, doc, getDocs, query, runTransaction, serverTimestamp, setDoc, where, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { errorCode } from '../model/errors';
import { FAVORITES_ID, newPlaylistId, type Playlist, type PlaylistLibrary } from '../model/playlists';
import {
  contentHash,
  contentOf,
  parseSyncState,
  plan,
  switchAccount,
  writtenHash,
  type Action,
  type Content,
  type LocalPlaylist,
  type SyncState,
} from '../model/playlistSync';
import {
  FAVORITES_ID_FIELD,
  isShared,
  namesOf,
  parseRemote,
  playlistDocument,
  PLAYLISTS,
  toLocalId,
  toRemoteId,
  tombstone,
  USERS,
  type Names,
} from '../model/remotePlaylists';
import { hasMembers } from '../model/sharing';
import { getLibrary, subscribeLibrary, updateLibrary } from '../store/library';
import { getAccount, subscribeAccount, type AccountState } from './account';
import { loadNames, updateShares } from './sharing';

/**
 * Keeps this browser's Favorites and playlists in sync with a signed-in Pro account (its documents
 * in `playlists/{id}`, see model/remotePlaylists.ts), using the same reconciliation as the app's
 * PlaylistSyncer. Firestore Lite has no realtime listeners, so it syncs when it starts, a moment
 * after each local change, when the page regains focus, and every minute while visible.
 */

const STATE_KEY = 'tabslite:syncState';
const LOCAL_CHANGE_DEBOUNCE_MS = 1500;
const POLL_MS = 60_000;

/**
 * The content the signed-in account refused to save, as its hash by sync ID (DELETION for a
 * deletion), so it isn't written again until the playlist changes or the page reloads
 */
let rejected: { uid: string; hashes: Record<string, string> } = { uid: '', hashes: {} };

export type SyncStatus = { kind: 'off' } | { kind: 'syncing' } | { kind: 'synced'; at: number } | { kind: 'error'; message: string };

let status: SyncStatus = { kind: 'off' };
const statusListeners = new Set<(s: SyncStatus) => void>();
let activeUid: string | null = null;
let running: Promise<void> = Promise.resolve();
let debounce: ReturnType<typeof setTimeout> | undefined;
/** Set while sync itself changes the library, so the change doesn't start another sync */
let applyingRemote = false;
/** The account's Favorites document ID, once known */
let favorites: { uid: string; id: string } | null = null;

export function getSyncStatus(): SyncStatus {
  return status;
}

export function subscribeSyncStatus(listener: (s: SyncStatus) => void): () => void {
  statusListeners.add(listener);
  return () => statusListeners.delete(listener);
}

function setStatus(s: SyncStatus) {
  status = s;
  statusListeners.forEach((l) => l(s));
}

export function startSync() {
  subscribeAccount(onAccount);
  onAccount(getAccount());

  subscribeLibrary(() => {
    if (!activeUid || applyingRemote) return;
    clearTimeout(debounce);
    debounce = setTimeout(() => requestSync(), LOCAL_CHANGE_DEBOUNCE_MS);
  });
  window.addEventListener('focus', () => requestSync());
  setInterval(() => document.visibilityState === 'visible' && requestSync(), POLL_MS);
}

function onAccount(account: AccountState) {
  const uid = account.user && account.isPlus ? account.user.uid : null;
  if (uid === activeUid) return;
  activeUid = uid;
  if (uid) requestSync();
  else setStatus({ kind: 'off' });
}

/** Runs a sync now (queued behind any sync in progress). */
export function requestSync(): Promise<void> {
  const uid = activeUid;
  if (!uid) return Promise.resolve();
  running = running.then(() => (activeUid === uid ? syncOnce(uid) : undefined));
  return running;
}

async function syncOnce(uid: string) {
  setStatus({ kind: 'syncing' });
  try {
    const saved = readState();
    const state = saved?.uid === uid ? saved : switchToAccount(uid, saved);
    const favoritesId = await resolveFavoritesId(uid);
    const snapshot = await getDocs(query(collection(db, PLAYLISTS), where('ownerUid', '==', uid)));
    const remoteDocs = new Map(snapshot.docs.map((d) => [toLocalId(favoritesId, d.id), d.data()]));
    const remote = [...remoteDocs].map(([id, data]) => parseRemote(id, data));
    if (rejected.uid !== uid) rejected = { uid, hashes: {} };
    const actions = plan(toLocal(getLibrary()), remote, state.hashes, rejected.hashes, state.contents);

    const { written, failure } = await carryOut(actions, uid, favoritesId, remoteDocs, state);
    state.lastSynced = Date.now();
    saveState(state);
    // deleted playlists stop being shared, and tabs added to ones shared with people are shared too
    const docs = new Map(snapshot.docs.map((d) => [d.id, { ...d.data(), ...written.get(d.id) }]));
    written.forEach((data, id) => docs.has(id) || docs.set(id, data));
    void updateShares(uid, docs).catch((e) => console.warn("Couldn't update shared playlists", e));
    if (failure) throw failure.error;
    setStatus({ kind: 'synced', at: state.lastSynced });
  } catch (e) {
    console.warn('Playlist sync failed', e);
    setStatus({
      kind: 'error',
      message: errorCode(e) === 'permission-denied' ? "This account can't sync right now (is Pro active?)." : "Couldn't sync. Check your connection.",
    });
  }
}

/**
 * Carries out `actions`: applies them to the library, writes them to the account, and records in
 * `state` and `rejected` where that leaves each playlist. Returns the fields written, by document
 * ID, and the first write that failed.
 */
async function carryOut(
  actions: Action[],
  uid: string,
  favoritesId: string,
  remoteDocs: Map<string, DocumentData>,
  state: SyncState,
): Promise<{ written: Map<string, DocumentData>; failure?: { error: unknown } }> {
  const playlists = collection(db, PLAYLISTS);
  const writes: { action: Action; remoteId: string; data: DocumentData; failed: Promise<{ error: unknown } | null> }[] = [];
  for (const action of actions) {
    const data = await remoteWrite(uid, action, remoteDocs.get(action.syncId));
    if (!data) {
      updateHashes(state, action);
      continue;
    }
    const remoteId = toRemoteId(favoritesId, action.syncId);
    // caught at once, so a refusal isn't reported as unhandled while the other writes are started
    const failed = setDoc(doc(playlists, remoteId), data, { merge: true }).then(
      () => null,
      (error: unknown) => ({ error }),
    );
    writes.push({ action, remoteId, data, failed });
  }
  // applied to the library as it is now, not as it was when sync started, so an edit made while
  // the network work above was awaited isn't overwritten
  applyFromSync((library) => actions.reduce(applyLocally, library));

  // A refused write (Pro may have just ended) leaves the playlist's sync state as it was, so the
  // next sync sees this browser's change as unsent, and still has the base to merge against.
  const written = new Map<string, DocumentData>();
  let failure: { error: unknown } | undefined;
  for (const { action, remoteId, data, failed } of writes) {
    const refusal = await failed;
    if (!refusal) {
      delete rejected.hashes[action.syncId];
      updateHashes(state, action);
      written.set(remoteId, { ...written.get(remoteId), ...data });
    } else {
      failure ??= refusal;
      const hash = writtenHash(action);
      if (hash !== null && errorCode(refusal.error) === 'permission-denied') rejected.hashes[action.syncId] = hash;
    }
  }
  return { written, failure };
}

/** Changes the library without it counting as a local edit, which would start another sync. */
function applyFromSync(change: (library: PlaylistLibrary) => PlaylistLibrary) {
  applyingRemote = true;
  try {
    updateLibrary(change);
  } finally {
    applyingRemote = false;
  }
}

/**
 * The document ID of the account's Favorites (`users/{uid}.favoritesPlaylistId`), choosing one if
 * the account doesn't have one yet. A transaction, so two devices syncing for the first time agree.
 */
async function resolveFavoritesId(uid: string): Promise<string> {
  if (favorites?.uid === uid) return favorites.id;
  const user = doc(db, USERS, uid);
  const id = await runTransaction(db, async (transaction) => {
    const existing = (await transaction.get(user)).get(FAVORITES_ID_FIELD);
    if (typeof existing === 'string') return existing;
    const created = newPlaylistId();
    transaction.set(user, { [FAVORITES_ID_FIELD]: created }, { merge: true });
    return created;
  });
  favorites = { uid, id };
  return id;
}

function toLocal(library: PlaylistLibrary): LocalPlaylist[] {
  const entries = (p: Playlist) => p.entries.map((e) => ({ tabId: e.tabId, transpose: e.transpose, dateAdded: e.dateAdded }));
  return [
    ...library.playlists.map((p) => ({ syncId: p.id, dateCreated: p.dateCreated, content: contentOf(p.id, p.title, p.description, entries(p)) })),
    // Favorites always exists, so it's never mistaken for deleted
    { syncId: FAVORITES_ID, dateCreated: 0, content: contentOf(FAVORITES_ID, '', '', entries(library.favorites)) },
  ];
}

function applyLocally(library: PlaylistLibrary, action: Action): PlaylistLibrary {
  switch (action.kind) {
    case 'applyRemote':
      return setLocal(library, action.syncId, action.playlist.dateCreated, action.playlist.content);
    case 'merge':
      return setLocal(library, action.syncId, action.dateCreated, action.merged);
    case 'deleteLocal':
      return action.syncId === FAVORITES_ID ? library : { ...library, playlists: library.playlists.filter((p) => p.id !== action.syncId) };
    case 'upload':
    case 'uploadDeletion':
    case 'markSynced':
    case 'forget':
      return library;
  }
}

function setLocal(library: PlaylistLibrary, syncId: string, dateCreated: number, content: Content): PlaylistLibrary {
  const entries = content.entries.map((e) => ({ ...e }));
  const now = Date.now();
  if (syncId === FAVORITES_ID) return { ...library, favorites: { ...library.favorites, entries, dateModified: now } };
  const existing = library.playlists.find((p) => p.id === syncId);
  const playlist: Playlist = { id: syncId, title: content.title, description: content.description, dateCreated, dateModified: now, entries };
  return {
    ...library,
    playlists: existing ? library.playlists.map((p) => (p.id === syncId ? playlist : p)) : [...library.playlists, playlist],
  };
}

/**
 * The fields to merge into the account's document for an action, matching the app's format, or
 * null if none. `existing` is the document as it is now.
 */
async function remoteWrite(uid: string, action: Action, existing: Record<string, unknown> | undefined): Promise<Record<string, unknown> | null> {
  const document = async (dateCreated: number, content: Content) => ({
    ...playlistDocument(uid, dateCreated, content, await namesFor(content, existing)),
    updatedAt: serverTimestamp(),
  });
  switch (action.kind) {
    case 'upload':
      return document(action.playlist.dateCreated, action.playlist.content);
    case 'merge':
      return document(action.dateCreated, action.merged);
    case 'uploadDeletion':
      if (action.syncId === FAVORITES_ID) return null; // Favorites can't be deleted
      return { ...tombstone(uid), updatedAt: serverTimestamp() };
    case 'applyRemote':
    case 'deleteLocal':
    case 'markSynced':
    case 'forget':
      return null;
  }
}

/**
 * Song and artist names to write with a playlist: the ones its document already has (the app fills
 * them in from its downloaded tabs), and for a shared playlist, any missing ones loaded here.
 */
async function namesFor(content: Content, existing: Record<string, unknown> | undefined): Promise<Names> {
  const names = namesOf(existing);
  const missing = content.entries.map((e) => e.tabId).filter((id) => !names.has(id));
  if (!missing.length || !(isShared(existing) || hasMembers(existing))) return names;
  (await loadNames(missing)).forEach((name, id) => names.set(id, name));
  return names;
}

function updateHashes(state: SyncState, action: Action) {
  const synced = (content: Content) => {
    state.hashes[action.syncId] = contentHash(content);
    state.contents = { ...state.contents, [action.syncId]: content };
  };
  switch (action.kind) {
    case 'upload':
    case 'applyRemote':
      synced(action.playlist.content);
      break;
    case 'merge':
      synced(action.merged);
      break;
    case 'markSynced':
      synced(action.content);
      break;
    case 'uploadDeletion':
      // kept until the account has the tombstone, then forgotten
      break;
    case 'deleteLocal':
    case 'forget':
      delete state.hashes[action.syncId];
      if (state.contents) delete state.contents[action.syncId];
      break;
  }
}

function readState(): SyncState | null {
  try {
    return parseSyncState(JSON.parse(localStorage.getItem(STATE_KEY) ?? 'null'));
  } catch {
    return null; // corrupt or disabled storage
  }
}

function saveState(state: SyncState) {
  try {
    localStorage.setItem(STATE_KEY, JSON.stringify(state));
  } catch {
    // storage full or disabled
  }
}

/**
 * Starts syncing with `uid` where `previous`, another account's sync state (or none), was the last
 * here, and returns the state to sync from. The playlists here are merged into this account as the
 * app does it (see switchAccount in model/playlistSync.ts): they get this account's IDs (their old
 * IDs are the previous account's documents, which this account can't write), the ones they had when
 * it last synced here or new ones, and the previous account's sync state is kept for when it
 * returns, so switching accounts and back doesn't duplicate playlists.
 */
function switchToAccount(uid: string, previous: SyncState | null): SyncState {
  if (!previous) {
    const fresh = { uid, hashes: {} };
    saveState(fresh);
    return fresh;
  }

  const current = Object.entries(previous.hashes).map(([syncId, hash]) => ({ syncId, hash, content: previous.contents?.[syncId] }));
  const others = { ...previous.saved };
  const returning = others[uid] ?? [];
  delete others[uid];
  const change = switchAccount(
    getLibrary().playlists.map((p) => p.id),
    current,
    returning,
    newPlaylistId,
  );
  const renamed = (id: string | null) => (id !== null ? (change.renames[id] ?? id) : null);
  for (const [account, states] of Object.entries(others)) others[account] = states.map((s) => ({ ...s, localSyncId: renamed(s.localSyncId) }));
  others[previous.uid] = change.saved;

  applyFromSync((library) => ({ ...library, playlists: library.playlists.map((p) => ({ ...p, id: change.renames[p.id] ?? p.id })) }));
  const state: SyncState = {
    uid,
    hashes: Object.fromEntries(change.syncStates.map((s) => [s.syncId, s.hash])),
    contents: Object.fromEntries(change.syncStates.flatMap((s) => (s.content ? [[s.syncId, s.content]] : []))),
    saved: others,
  };
  saveState(state);
  return state;
}
