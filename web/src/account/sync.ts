import { collection, doc, getDocs, serverTimestamp, setDoc } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { FAVORITES_ID, type Playlist, type PlaylistLibrary } from '../model/playlists';
import { contentHash, contentOf, plan, TOP_TABS_SYNC_ID, type Action, type Content, type LocalPlaylist, type RemotePlaylist } from '../model/playlistSync';
import { getLibrary, subscribeLibrary, updateLibrary } from '../store/library';
import { getAccount, subscribeAccount } from './account';
import { deleteSharesOf, republish } from './sharing';

/**
 * Keeps this browser's Favorites and playlists in sync with a signed-in Plus account
 * (`users/{uid}/playlists/{syncId}`), using the same reconciliation as the app's
 * PlaylistSyncManager. Firestore Lite has no realtime listeners, so it syncs when it starts, a
 * moment after each local change, when the page regains focus, and every minute while visible.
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
    const playlists = collection(db, 'users', uid, 'playlists');
    const snapshot = await getDocs(playlists);
    const remote = snapshot.docs.filter((d) => d.id !== TOP_TABS_SYNC_ID).map((d) => parseRemote(d.id, d.data()));
    const actions = plan(toLocal(getLibrary()), remote, state.hashes);

    const writes: Promise<unknown>[] = [];
    const deletions: string[] = [];
    let library = getLibrary();
    for (const action of actions) {
      library = applyLocally(library, action);
      const write = remoteWrite(action);
      if (write) writes.push(setDoc(doc(playlists, action.syncId), write));
      updateHashes(state, action);
      if (action.kind === 'deleteLocal' || action.kind === 'uploadDeletion') deletions.push(action.syncId);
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
    // shared snapshots follow the playlists: deleted ones are unshared, edited ones republished
    try {
      for (const syncId of deletions) await deleteSharesOf(syncId);
      await republish();
    } catch (e) {
      console.warn("Couldn't update shared playlists", e);
    }
  } catch (e) {
    console.warn('Playlist sync failed', e);
    const code = (e as { code?: string })?.code;
    setStatus({
      kind: 'error',
      message: code === 'permission-denied' ? "This account can't sync right now (is Plus active?)." : "Couldn't sync. Check your connection.",
    });
    // A rejected write may mean Plus just ended: forget hashes so the next sync merges instead
    // of treating the account's copy as newer.
    if (code === 'permission-denied') saveState({ uid, hashes: {} });
  }
}

function toLocal(library: PlaylistLibrary): LocalPlaylist[] {
  const entries = (p: Playlist) => p.entries.map((e) => ({ tabId: e.tabId, transpose: e.transpose, dateAdded: e.dateAdded }));
  return [
    ...library.playlists.map((p) => ({ syncId: p.id, dateCreated: p.dateCreated, content: contentOf(p.id, p.title, p.description, entries(p)) })),
    // Favorites always exists, so it's never mistaken for deleted
    { syncId: FAVORITES_ID, dateCreated: 0, content: contentOf(FAVORITES_ID, '', '', entries(library.favorites)) },
  ];
}

function parseRemote(id: string, data: Record<string, unknown>): RemotePlaylist {
  const entries = (Array.isArray(data.entries) ? data.entries : []).flatMap((item) => {
    const e = item as Record<string, unknown>;
    return typeof e?.tabId === 'string' ? [{ tabId: e.tabId, transpose: Number(e.transpose) || 0, dateAdded: Number(e.dateAdded) || 0 }] : [];
  });
  return {
    syncId: id,
    dateCreated: Number(data.dateCreated) || 0,
    deleted: data.deleted === true,
    content: contentOf(id, typeof data.title === 'string' ? data.title : '', typeof data.description === 'string' ? data.description : '', entries),
  };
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

/** The document to write for an action, matching the app's format, or null if none. */
function remoteWrite(action: Action): Record<string, unknown> | null {
  const document = (dateCreated: number, content: Content) => ({
    title: content.title,
    description: content.description,
    dateCreated,
    updatedAt: serverTimestamp(),
    deleted: false,
    entries: content.entries.map((e) => ({ tabId: e.tabId, transpose: e.transpose, dateAdded: e.dateAdded })),
  });
  switch (action.kind) {
    case 'upload':
      return document(action.playlist.dateCreated, action.playlist.content);
    case 'merge':
      return document(action.dateCreated, action.merged);
    case 'uploadDeletion':
      if (action.syncId === FAVORITES_ID) return null; // Favorites can't be deleted
      return { title: '', description: '', entries: [], deleted: true, updatedAt: serverTimestamp() };
    default:
      return null;
  }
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

/** Sync state for this account; a different account starts fresh, so it merges instead of deleting. */
function loadState(uid: string): SyncState {
  try {
    const saved = JSON.parse(localStorage.getItem(STATE_KEY) ?? 'null') as SyncState | null;
    if (saved?.uid === uid && saved.hashes) return saved;
  } catch {
    // corrupt or disabled storage
  }
  return { uid, hashes: {} };
}

function saveState(state: SyncState) {
  try {
    localStorage.setItem(STATE_KEY, JSON.stringify(state));
  } catch {
    // storage full or disabled
  }
}
