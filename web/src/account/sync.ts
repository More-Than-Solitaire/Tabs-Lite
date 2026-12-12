import { collection, doc, getDocs, query, runTransaction, serverTimestamp, setDoc, where } from 'firebase/firestore/lite';
import { fetchTabs, normalizeTabId } from '../data/tabs';
import { db } from '../firebase';
import { FAVORITES_ID, newPlaylistId, type Playlist, type PlaylistLibrary } from '../model/playlists';
import { contentHash, contentOf, plan, switchAccount, writtenHash, type Action, type Content, type LocalPlaylist, type SavedState } from '../model/playlistSync';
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
  /** The content each playlist had when it was last in sync, by sync ID: the base of a merge */
  contents?: Record<string, Content>;
  lastSynced?: number;
  /** The sync states of accounts this browser switched away from, by uid (see switchAccount) */
  saved?: Record<string, SavedState[]>;
}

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
    if (rejected.uid !== uid) rejected = { uid, hashes: {} };
    const actions = plan(toLocal(getLibrary()), remote, state.hashes, rejected.hashes, state.contents);

    // each write's outcome, caught at once so a refusal isn't reported as unhandled meanwhile
    const writes: { action: Action; remoteId: string; data: Record<string, unknown>; outcome: Promise<{ error?: unknown }> }[] = [];
    let library = getLibrary();
    for (const action of actions) {
      library = applyLocally(library, action);
      const write = await remoteWrite(uid, action, remoteDocs.get(action.syncId));
      const remoteId = toRemoteId(favoritesId, action.syncId);
      if (write) {
        const outcome = setDoc(doc(playlists, remoteId), write, { merge: true }).then(
          () => ({}),
          (error: unknown) => ({ error }),
        );
        writes.push({ action, remoteId, data: write, outcome });
      } else updateHashes(state, action);
    }
    if (library !== getLibrary()) {
      applyingRemote = true;
      try {
        updateLibrary(() => library);
      } finally {
        applyingRemote = false;
      }
    }

    // A refused write (Pro may have just ended) leaves the playlist's sync state as it was, so the
    // next sync sees this browser's change as unsent, and still has the base to merge against.
    const outcomes = await Promise.all(writes.map((w) => w.outcome));
    const written = new Map<string, Record<string, unknown>>();
    let failure: { error?: unknown } | undefined;
    for (const [i, outcome] of outcomes.entries()) {
      const { action, remoteId, data } = writes[i];
      if (!('error' in outcome)) {
        delete rejected.hashes[action.syncId];
        updateHashes(state, action);
        written.set(remoteId, { ...written.get(remoteId), ...data });
      } else {
        failure ??= outcome;
        const hash = writtenHash(action);
        if (hash !== null && errorCode(outcome.error) === 'permission-denied') rejected.hashes[action.syncId] = hash;
      }
    }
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

function errorCode(e: unknown): string | undefined {
  return (e as { code?: string })?.code;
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
  const synced = (content: Content) => {
    state.hashes[action.syncId] = contentHash(content);
    state.contents = { ...state.contents, [action.syncId]: content };
  };
  switch (action.kind) {
    case 'upload':
      synced(action.playlist.content);
      break;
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

/**
 * Sync state for this account. When a different account synced last, the playlists here are
 * merged into this one as the app does it (see switchAccount in model/playlistSync.ts): they get
 * this account's IDs (their old IDs are the previous account's documents, which this account can't
 * write), the ones they had when it last synced here or new ones, and the previous account's sync
 * state is kept for when it returns, so switching accounts and back doesn't duplicate playlists.
 */
function loadState(uid: string): SyncState {
  let saved: SyncState | null = null;
  try {
    saved = JSON.parse(localStorage.getItem(STATE_KEY) ?? 'null') as SyncState | null;
  } catch {
    // corrupt or disabled storage
  }
  if (saved?.uid === uid && saved.hashes) return saved;
  if (!saved?.uid) {
    // the first account to sync here: nothing to switch from
    const fresh = { uid, hashes: {} };
    saveState(fresh);
    return fresh;
  }

  const previous = saved.uid;
  const current = Object.entries(saved.hashes ?? {}).map(([syncId, hash]) => ({ syncId, hash, content: saved.contents?.[syncId] }));
  const others = { ...saved.saved };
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
  others[previous] = change.saved;

  applyingRemote = true;
  try {
    updateLibrary((library) => ({ ...library, playlists: library.playlists.map((p) => ({ ...p, id: change.renames[p.id] ?? p.id })) }));
  } finally {
    applyingRemote = false;
  }
  const state: SyncState = {
    uid,
    hashes: Object.fromEntries(change.syncStates.map((s) => [s.syncId, s.hash])),
    contents: Object.fromEntries(change.syncStates.flatMap((s) => (s.content ? [[s.syncId, s.content]] : []))),
    saved: others,
  };
  saveState(state);
  return state;
}

function saveState(state: SyncState) {
  try {
    localStorage.setItem(STATE_KEY, JSON.stringify(state));
  } catch {
    // storage full or disabled
  }
}
