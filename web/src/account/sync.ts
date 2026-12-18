import { doc, getDoc, runTransaction, serverTimestamp, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { errorCode } from '../model/errors';
import { FAVORITES_ID, newPlaylistId, type Playlist, type PlaylistLibrary } from '../model/playlists';
import {
  changedSince,
  changesLocal,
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
import { getLibrary, reloadLibrary, subscribeLibrary, updateLibrary } from '../store/library';
import { getAccount, subscribeAccount, type AccountState } from './account';
import { loadNames, updateShares } from './sharing';

/**
 * Keeps this browser's Favorites and playlists in sync with a signed-in Pro account (its documents
 * in `playlists/{id}`, see model/remotePlaylists.ts), using the same reconciliation as the app's
 * PlaylistSyncer: it listens to the account's documents, and syncs when they change and a moment
 * after each local change.
 */

const STATE_KEY = 'tabslite:syncState';
const LOCAL_CHANGE_DEBOUNCE_MS = 1500;
/** How often to try again after the listener or a sync failed, while the page is visible (and when it regains focus). */
const RETRY_MS = 60_000;

const NO_CONNECTION: SyncStatus = { kind: 'error', message: "Couldn't sync. Check your connection." };

/** Listening to one account's playlists, from when it starts until the account changes or it fails. */
interface Session {
  uid: string;
  /** Stops listening, once it has started */
  stop: Promise<() => void>;
  /** The account's playlist documents as the server has them now, by ID, or null while that isn't known */
  docs: Map<string, DocumentData> | null;
}
let session: Session | null = null;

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
  const retry = () => {
    if (!session || status.kind === 'error') void requestSync();
  };
  window.addEventListener('focus', retry);
  setInterval(() => document.visibilityState === 'visible' && retry(), RETRY_MS);
}

function onAccount(account: AccountState) {
  const uid = account.user && account.isPlus ? account.user.uid : null;
  if (uid === activeUid) return;
  activeUid = uid;
  disconnect();
  if (uid) connect(uid);
  else setStatus({ kind: 'off' });
}

/** Starts listening to the account's playlists, which syncs once they've loaded and whenever they change. */
function connect(uid: string) {
  setStatus({ kind: 'syncing' });
  const onDocs = (docs: Map<string, DocumentData> | null) => {
    if (session !== started) return;
    started.docs = docs;
    if (docs) void requestSync();
    else setStatus(NO_CONNECTION);
  };
  const onError = (e: unknown) => {
    if (session !== started) return;
    console.warn('Listening to playlists failed', e);
    disconnect();
    setStatus(syncError(e));
  };
  // the full Firestore SDK is large, so it's only downloaded by accounts that sync
  const stop = import('../data/livePlaylists').then(({ listenToPlaylists }) => listenToPlaylists(uid, onDocs, onError));
  const started: Session = { uid, stop, docs: null };
  session = started;
  stop.catch(onError);
}

function disconnect() {
  const stopping = session;
  session = null;
  stopping?.stop.then((stop) => stop()).catch(() => {});
}

function syncError(e: unknown): SyncStatus {
  return errorCode(e) === 'permission-denied' ? { kind: 'error', message: "This account can't sync right now (is Pro active?)." } : NO_CONNECTION;
}

/** Runs a sync now (queued behind any sync in progress), or starts listening again if that had failed. */
export function requestSync(): Promise<void> {
  const uid = activeUid;
  if (!uid) return Promise.resolve();
  if (!session) connect(uid); // syncs once the playlists have loaded
  running = running.then(() => (activeUid === uid ? syncOnce(uid) : undefined));
  return running;
}

async function syncOnce(uid: string) {
  const current = session;
  if (!current?.docs) return; // not known yet, or offline: it syncs when they arrive
  setStatus({ kind: 'syncing' });
  try {
    // in step with the stored sync state: a playlist missing from an outdated library would look deleted here
    reloadLibrary();
    const saved = readState();
    const state = saved?.uid === uid ? saved : switchToAccount(uid, saved);
    const favoritesId = await resolveFavoritesId(uid);
    const serverDocs = current.docs;
    if (session !== current || !serverDocs) return; // signed out or offline meanwhile
    const remoteDocs = new Map([...serverDocs].map(([id, data]) => [toLocalId(favoritesId, id), data]));
    const local = toLocal(getLibrary());
    // the listener only has live playlists: read the ones here it doesn't list, which are tombstones (deleted on
    // another device) or have no document (not uploaded yet, so they're uploaded)
    const unlisted = await readUnlisted(local.map((p) => p.syncId).filter((id) => !remoteDocs.has(id)), favoritesId);
    if (session !== current) return;
    unlisted.forEach((data, id) => remoteDocs.set(id, data));
    const remote = [...remoteDocs].map(([id, data]) => parseRemote(id, data));
    if (rejected.uid !== uid) rejected = { uid, hashes: {} };
    const actions = plan(local, remote, state.hashes, rejected.hashes, state.contents);

    const { written, failure } = await carryOut(actions, local, uid, favoritesId, remoteDocs, state);
    state.lastSynced = Date.now();
    saveState(state);
    // the listener may take a moment to show this browser's own writes
    if (current.docs === serverDocs) current.docs = new Map([...serverDocs, ...[...written].map(([id, data]) => [id, { ...serverDocs.get(id), ...data }] as const)]);
    // deleted playlists stop being shared, and tabs added to ones shared with people are shared too
    const docs = new Map([...serverDocs].map(([id, data]) => [id, { ...data, ...written.get(id) }]));
    written.forEach((data, id) => docs.has(id) || docs.set(id, data));
    void updateShares(uid, docs).catch((e) => console.warn("Couldn't update shared playlists", e));
    if (failure) throw failure.error;
    if (session === current) setStatus({ kind: 'synced', at: state.lastSynced });
  } catch (e) {
    if (session !== current) return; // it failed because it was stopped
    console.warn('Playlist sync failed', e);
    setStatus(syncError(e));
  }
}

/**
 * The account's documents of the playlists `syncIds` (local IDs), read one by one: those that exist, by local ID. Usually
 * there are none or a few: new playlists, and ones just deleted elsewhere.
 */
async function readUnlisted(syncIds: string[], favoritesId: string): Promise<Map<string, DocumentData>> {
  const found = await Promise.all(
    syncIds.map(async (id) => {
      const snapshot = await getDoc(doc(db, PLAYLISTS, toRemoteId(favoritesId, id)));
      return snapshot.exists() ? ([id, snapshot.data()] as const) : null;
    }),
  );
  return new Map(found.filter((entry) => entry !== null));
}

/** The account's copy of a playlist changed since the sync was planned, so it's merged by the next one. */
class ConflictError extends Error {}

/** Writes `fields` to the account's playlist `id`, unless its content there is no longer `existing`'s (undefined: no document). */
async function writePlaylist(id: string, fields: DocumentData, existing: DocumentData | undefined): Promise<void> {
  const contentIn = (data: DocumentData | undefined) => {
    const playlist = data && parseRemote(id, data);
    return playlist && `${playlist.deleted} ${contentHash(playlist.content)}`;
  };
  const ref = doc(db, PLAYLISTS, id);
  await runTransaction(db, async (transaction) => {
    if (contentIn((await transaction.get(ref)).data()) !== contentIn(existing)) throw new ConflictError();
    transaction.set(ref, { ...fields, updatedAt: serverTimestamp() }, { merge: true });
  });
}

/**
 * Carries out `actions`, planned from `local`: writes them to the account, applies them to the library, and
 * records in `state` and `rejected` where that leaves each playlist. Returns the fields written, by
 * document ID, and the first write that failed.
 */
async function carryOut(
  actions: Action[],
  local: LocalPlaylist[],
  uid: string,
  favoritesId: string,
  remoteDocs: Map<string, DocumentData>,
  state: SyncState,
): Promise<{ written: Map<string, DocumentData>; failure?: { error: unknown } }> {
  const writes: { action: Action; remoteId: string; data: DocumentData; failed: Promise<{ error: unknown } | null> }[] = [];
  for (const action of actions) {
    const data = await remoteWrite(uid, action, remoteDocs.get(action.syncId));
    if (!data) continue;
    const remoteId = toRemoteId(favoritesId, action.syncId);
    // caught at once, so a refusal isn't reported as unhandled while the other writes are started
    const failed = writePlaylist(remoteId, data, remoteDocs.get(action.syncId)).then(
      () => null,
      (error: unknown) => ({ error }),
    );
    writes.push({ action, remoteId, data, failed });
  }
  // A refused write (Pro may have just ended) leaves the playlist's sync state as it was, so the
  // next sync sees this browser's change as unsent, and still has the base to merge against.
  const written = new Map<string, DocumentData>();
  const unsynced = new Set<Action>();
  const notApplied = new Set<Action>();
  let failure: { error: unknown } | undefined;
  for (const { action, remoteId, data, failed } of writes) {
    const refusal = await failed;
    if (!refusal) {
      delete rejected.hashes[action.syncId];
      written.set(remoteId, data);
      continue;
    }
    unsynced.add(action);
    const denied = errorCode(refusal.error) === 'permission-denied';
    // unless it was only denied, what it was planned from may be out of date
    if (!denied) notApplied.add(action);
    // after a conflict, the listener brings the new copy, which starts the next sync
    if (!(refusal.error instanceof ConflictError)) failure ??= refusal;
    const hash = writtenHash(action);
    if (hash !== null && denied) rejected.hashes[action.syncId] = hash;
  }

  // A playlist edited while the network work above was awaited is left as it is, and so is its sync
  // state: the edit starts another sync, which merges it.
  const edited = changedSince(local, toLocal(getLibrary()));
  for (const action of actions) if (changesLocal(action) && edited.has(action.syncId)) notApplied.add(action);
  applyFromSync((library) => actions.filter((a) => !notApplied.has(a)).reduce(applyLocally, library));
  for (const action of actions) if (!notApplied.has(action) && !unsynced.has(action)) updateHashes(state, action);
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
  const document = async (dateCreated: number, content: Content) => playlistDocument(uid, dateCreated, content, await namesFor(content, existing));
  switch (action.kind) {
    case 'upload':
      return document(action.playlist.dateCreated, action.playlist.content);
    case 'merge':
      return document(action.dateCreated, action.merged);
    case 'uploadDeletion':
      if (action.syncId === FAVORITES_ID) return null; // Favorites can't be deleted
      return tombstone(uid);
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
