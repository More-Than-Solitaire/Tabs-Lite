import { collection, doc, getDocs, query, runTransaction, serverTimestamp, setDoc, where } from 'firebase/firestore/lite';
import { fetchTabs, normalizeTabId } from '../data/tabs';
import { db } from '../firebase';
import { FAVORITES_ID, newPlaylistId, type Playlist, type PlaylistLibrary } from '../model/playlists';
import { contentHash, contentOf, plan, type Action, type Content, type LocalPlaylist } from '../model/playlistSync';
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
import { getAccount, subscribeAccount } from './account';
import { updateShares } from './sharing';

/**
 * Keeps this browser's Favorites and playlists in sync with a signed-in Pro account (its documents
 * in `playlists/{id}`, see model/remotePlaylists.ts), using the same reconciliation as the app's
 * PlaylistSyncer. Firestore Lite has no realtime listeners, so it syncs when it starts, a moment
 * after each local change, when the page regains focus, and every minute while visible.
 */

const STATE_KEY = 'tabslite:syncState';
const LOCAL_CHANGE_DEBOUNCE_MS = 1500;
const POLL_MS = 60_000;

interface SyncState {
  uid: string;
  /** Content hash each playlist had when it was last in sync, by sync ID */
  hashes: Record<string, string>;
  lastSynced?: number;
}

export type SyncStatus = { kind: 'off' } | { kind: 'syncing' } | { kind: 'synced'; at: number } | { kind: 'error'; message: string };

let status: SyncStatus = { kind: 'off' };
const statusListeners = new Set<(s: SyncStatus) => void>();
let activeUid: string | null = null;
let running: Promise<void> = Promise.resolve();
let debounce: ReturnType<typeof setTimeout> | undefined;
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

function onAccount(account: ReturnType<typeof getAccount>) {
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
    const state = loadState(uid);
    const favoritesId = await resolveFavoritesId(uid);
    const playlists = collection(db, PLAYLISTS);
    const snapshot = await getDocs(query(playlists, where('ownerUid', '==', uid)));
    const remoteDocs = new Map(snapshot.docs.map((d) => [toLocalId(favoritesId, d.id), d.data()]));
    const remote = [...remoteDocs].map(([id, data]) => parseRemote(id, data));
    const actions = plan(toLocal(getLibrary()), remote, state.hashes);

    const writes: Promise<unknown>[] = [];
    const written = new Map<string, Record<string, unknown>>();
    let library = getLibrary();
    for (const action of actions) {
      library = applyLocally(library, action);
      const write = await remoteWrite(uid, action, remoteDocs.get(action.syncId));
      const remoteId = toRemoteId(favoritesId, action.syncId);
      if (write) {
        writes.push(setDoc(doc(playlists, remoteId), write, { merge: true }));
        written.set(remoteId, { ...written.get(remoteId), ...write });
      }
      updateHashes(state, action);
    }
    if (library !== getLibrary()) {
      applyingRemote = true;
      try {
        updateLibrary(() => library);
      } finally {
        applyingRemote = false;
      }
    }
    await Promise.all(writes);
    state.lastSynced = Date.now();
    saveState(state);
    setStatus({ kind: 'synced', at: state.lastSynced });
    // deleted playlists stop being shared, and tabs added to ones shared with people are shared too
    const docs = new Map(snapshot.docs.map((d) => [d.id, { ...d.data(), ...written.get(d.id) }]));
    written.forEach((data, id) => docs.has(id) || docs.set(id, data));
    void updateShares(uid, docs).catch((e) => console.warn("Couldn't update shared playlists", e));
  } catch (e) {
    console.warn('Playlist sync failed', e);
    const code = (e as { code?: string })?.code;
    setStatus({
      kind: 'error',
      message: code === 'permission-denied' ? "This account can't sync right now (is Pro active?)." : "Couldn't sync. Check your connection.",
    });
    // A rejected write may mean Pro just ended: forget hashes so the next sync merges instead
    // of treating the account's copy as newer.
    if (code === 'permission-denied') saveState({ uid, hashes: {} });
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
    default:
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
    default:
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
  try {
    const tabs = await fetchTabs(missing);
    for (const id of missing) {
      const tab = tabs.get(normalizeTabId(id));
      if (tab) names.set(id, { songName: tab.songName, artistName: tab.artistName });
    }
  } catch (e) {
    console.warn("Couldn't load tab names for a shared playlist", e);
  }
  return names;
}

function updateHashes(state: SyncState, action: Action) {
  switch (action.kind) {
    case 'upload':
      state.hashes[action.syncId] = contentHash(action.playlist.content);
      break;
    case 'applyRemote':
      state.hashes[action.syncId] = contentHash(action.playlist.content);
      break;
    case 'merge':
      state.hashes[action.syncId] = contentHash(action.merged);
      break;
    case 'markSynced':
      state.hashes[action.syncId] = action.hash;
      break;
    case 'deleteLocal':
    case 'uploadDeletion':
    case 'forget':
      delete state.hashes[action.syncId];
      break;
  }
}

/**
 * Sync state for this account. A different account starts fresh, so it merges instead of
 * deleting, and the playlists here get new IDs: their old IDs are the previous account's
 * documents, which this account can't write.
 */
function loadState(uid: string): SyncState {
  let saved: SyncState | null = null;
  try {
    saved = JSON.parse(localStorage.getItem(STATE_KEY) ?? 'null') as SyncState | null;
  } catch {
    // corrupt or disabled storage
  }
  if (saved?.uid === uid && saved.hashes) return saved;
  if (saved?.uid) {
    applyingRemote = true;
    try {
      updateLibrary((library) => ({ ...library, playlists: library.playlists.map((p) => ({ ...p, id: newPlaylistId() })) }));
    } finally {
      applyingRemote = false;
    }
  }
  const fresh = { uid, hashes: {} };
  saveState(fresh);
  return fresh;
}

function saveState(state: SyncState) {
  try {
    localStorage.setItem(STATE_KEY, JSON.stringify(state));
  } catch {
    // storage full or disabled
  }
}
