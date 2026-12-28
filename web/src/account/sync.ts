import { doc, runTransaction } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { FAVORITES_ID, newPlaylistId, type Playlist, type PlaylistLibrary } from '../model/playlists';
import { contentOf, type Action, type Content, type LocalPlaylist } from '../model/playlistSync';
import { FAVORITES_ID_FIELD, isShared, namesOf, parseRemote, playlistDocument, PLAYLISTS, toLocalId, toRemoteId, tombstone, USERS, type Names } from '../model/remotePlaylists';
import { colorOf as tagColorOf, contentOf as tagContentOf, parseRemoteTag, tagDocument, tagsCollection, tagTombstone } from '../model/remoteTags';
import { hasMembers } from '../model/sharing';
import { applySyncedSearches, contentOf as searchContentOf, parseRemoteSearch, savedSearchesCollection, searchDocument, searchTombstone, toSynced as toSyncedSearch } from '../model/remoteSavedSearches';
import { recentlyPlayed, RECENTLY_PLAYED_ID, replaceTags } from '../model/searchDefinition';
import { applySyncedTags, toSynced } from '../model/tags';
import { getLibrary, reloadLibrary, subscribeLibrary, updateLibrary } from '../store/library';
import { getSavedSearches, reloadSavedSearches, subscribeSavedSearches, updateSavedSearches } from '../store/savedSearches';
import { getTags, reloadTags, subscribeTags, updateTags } from '../store/tags';
import { DocumentSync, type SyncStatus } from './documentSync';
import { loadNames, updateShares } from './sharing';

export type { SyncStatus };

/** Favorites and playlists: the account's documents in `playlists/{id}` (model/remotePlaylists.ts). `open` finds the ID of its Favorites. */
const playlistSync = new DocumentSync<string>(
  {
    name: 'Playlist',
    stateKey: 'tabslite:syncState',
    open: resolveFavoritesId,
    collection: () => PLAYLISTS,
    toLocalId,
    toRemoteId,
    // the full Firestore SDK is large, so it's only downloaded by accounts that sync
    listen: (uid, onDocs, onError) => import('../data/liveDocuments').then(({ listenToPlaylists }) => listenToPlaylists(uid, onDocs, onError)),
    local: () => toLocal(getLibrary()),
    reloadLocal: reloadLibrary,
    subscribeLocal: subscribeLibrary,
    applyLocal: (actions) => {
      updateLibrary((library) => actions.reduce(applyLocally, library));
      return {};
    },
    renameLocal: (ids) => void updateLibrary((library) => ({ ...library, playlists: library.playlists.map((p) => ({ ...p, id: ids[p.id] ?? p.id })) })),
    parse: parseRemote,
    document: async (uid, dateCreated, content, existing) => playlistDocument(uid, dateCreated, content, await namesFor(content, existing)),
    tombstone: (uid, syncId) => (syncId === FAVORITES_ID ? null : tombstone(uid)),
    // deleted playlists stop being shared, and tabs added to ones shared with people are shared too
    onSynced: (uid, docs) => void updateShares(uid, docs).catch((e) => console.warn("Couldn't update shared playlists", e)),
  },
  onStatus,
);

/** The user's tags: the account's documents in `tags/{uid}/items/{id}` (model/remoteTags.ts) */
const tagSync = new DocumentSync<null>(
  {
    name: 'Tag',
    stateKey: 'tabslite:tagSyncState',
    open: async () => null,
    collection: tagsCollection,
    toLocalId: (_, id) => id,
    toRemoteId: (_, id) => id,
    listen: (uid, onDocs, onError) => import('../data/liveDocuments').then(({ listenToTags }) => listenToTags(uid, onDocs, onError)),
    local: () => getTags().map(toSynced),
    reloadLocal: reloadTags,
    subscribeLocal: subscribeTags,
    applyLocal: (actions, planned) => {
      const { tags, skipped, syncAgain, merged } = applySyncedTags(getTags(), actions, planned);
      updateTags(() => tags);
      updateSavedSearches((searches) => replaceTags(searches, merged));
      return { skipped, syncAgain };
    },
    renameLocal: (ids) => {
      updateTags((tags) => tags.map((t) => ({ ...t, id: ids[t.id] ?? t.id })));
      updateSavedSearches((searches) => replaceTags(searches, ids));
    },
    parse: parseRemoteTag,
    document: (_, dateCreated, content) => tagDocument(dateCreated, content),
    tombstone: tagTombstone,
    // merging keeps an order, but a tag's songs have none
    normalized: (content) => tagContentOf(content.title, tagColorOf(content), content.entries),
  },
  onStatus,
);

/** The searches the user saved: the account's documents in `savedSearches/{uid}/items/{id}` (model/remoteSavedSearches.ts) */
const searchSync = new DocumentSync<null>(
  {
    name: 'Saved search',
    stateKey: 'tabslite:searchSyncState',
    open: async () => null,
    collection: savedSearchesCollection,
    toLocalId: (_, id) => id,
    toRemoteId: (_, id) => id,
    listen: (uid, onDocs, onError) => import('../data/liveDocuments').then(({ listenToSavedSearches }) => listenToSavedSearches(uid, onDocs, onError)),
    local: () => getSavedSearches().map(toSyncedSearch),
    reloadLocal: reloadSavedSearches,
    subscribeLocal: subscribeSavedSearches,
    applyLocal: (actions) => {
      updateSavedSearches((searches) => applySyncedSearches(searches, actions));
      return {};
    },
    renameLocal: (ids) => void updateSavedSearches((searches) => searches.map((s) => ({ ...s, id: ids[s.id] ?? s.id }))),
    parse: parseRemoteSearch,
    document: (_, dateCreated, content) => searchDocument(dateCreated, content),
    tombstone: searchTombstone,
    startsWith: { [RECENTLY_PLAYED_ID]: searchContentOf(recentlyPlayed()) },
  },
  onStatus,
);

const syncs = [playlistSync, tagSync, searchSync];
const statusListeners = new Set<(s: SyncStatus) => void>();

/** How syncing is going, of everything together: a problem or work in progress with any of it shows */
export function getSyncStatus(): SyncStatus {
  const statuses = syncs.map((s) => s.status);
  const unfinished = statuses.find((s) => s.kind === 'error') ?? statuses.find((s) => s.kind === 'syncing') ?? statuses.find((s) => s.kind === 'off');
  return unfinished ?? { kind: 'synced', at: Math.min(...statuses.map((s) => (s.kind === 'synced' ? s.at : Infinity))) };
}

export function subscribeSyncStatus(listener: (s: SyncStatus) => void): () => void {
  statusListeners.add(listener);
  return () => statusListeners.delete(listener);
}

function onStatus() {
  statusListeners.forEach((l) => l(getSyncStatus()));
}

export const startSync = () => syncs.forEach((s) => s.start());

/** Syncs now, or starts listening to the account again if that had failed. */
export const requestSync = async () => void (await Promise.all(syncs.map((s) => s.request())));

/** The account's Favorites document ID, once known */
let favorites: { uid: string; id: string } | null = null;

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
