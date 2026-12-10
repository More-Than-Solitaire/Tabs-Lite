/**
 * The Firestore shape of synced and shared playlists, ported from the app's `RemotePlaylists`
 * (data/sync/RemotePlaylists.kt), so keep them in step. Every playlist an account syncs is one
 * document in `playlists/{id}`:
 * { ownerUid, visibility?, title, description, dateCreated, updatedAt, deleted,
 *   entries: [{ tabId, transpose, dateAdded, songName, artistName }] }.
 * `visibility: 'link'` lets anyone with https://tabslite.com/playlist/{id} open it; without it the
 * playlist is private. Favorites has a random ID like any other playlist, stored in
 * `users/{uid}.favoritesPlaylistId`; locally it keeps the ID `favorites`.
 */
import { FAVORITES_ID } from './playlists';
import { contentOf, type Content, type RemotePlaylist } from './playlistSync';
import { parseSharedPlaylist, type SharedPlaylist } from './sharedPlaylist';

export const PLAYLISTS = 'playlists';
export const USERS = 'users';
export const FAVORITES_ID_FIELD = 'favoritesPlaylistId';
export const PRIVATE = 'private';
export const LINK = 'link';

export type Names = Map<string, { songName: string; artistName: string }>;

/** Playlist IDs are 32 lowercase hex characters, the only shape the rules accept. */
export function isPlaylistId(id: string): boolean {
  return /^[0-9a-f]{32}$/.test(id);
}

/** The document ID for a local playlist ID: the same, except for Favorites. */
export function toRemoteId(favoritesId: string, id: string): string {
  return id === FAVORITES_ID ? favoritesId : id;
}

/** The local playlist ID for a document ID. */
export function toLocalId(favoritesId: string, documentId: string): string {
  return documentId === favoritesId ? FAVORITES_ID : documentId;
}

/**
 * The fields to write for a playlist, merged into its document so its visibility is kept (the
 * caller adds `updatedAt`). Names are copied in so people opening a shared link can see them;
 * they're blank for tabs `names` doesn't know.
 */
export function playlistDocument(ownerUid: string, dateCreated: number, content: Content, names: Names): Record<string, unknown> {
  return {
    ownerUid,
    title: content.title,
    description: content.description,
    dateCreated,
    deleted: false,
    entries: content.entries.map((e) => ({
      tabId: e.tabId,
      transpose: e.transpose,
      dateAdded: e.dateAdded,
      songName: names.get(e.tabId)?.songName ?? '',
      artistName: names.get(e.tabId)?.artistName ?? '',
    })),
  };
}

/** The fields that mark a playlist as deleted. It also stops being shared. */
export function tombstone(ownerUid: string): Record<string, unknown> {
  return { ownerUid, title: '', description: '', entries: [], deleted: true, visibility: PRIVATE };
}

/** Reads one of the account's playlist documents for syncing; `id` is the local ID. */
export function parseRemote(id: string, data: Record<string, unknown>): RemotePlaylist {
  const entries = entriesOf(data).map((e) => ({ tabId: e.tabId as string, transpose: Number(e.transpose) || 0, dateAdded: Number(e.dateAdded) || 0 }));
  return {
    syncId: id,
    dateCreated: Number(data.dateCreated) || 0,
    deleted: data.deleted === true,
    content: contentOf(id, typeof data.title === 'string' ? data.title : '', typeof data.description === 'string' ? data.description : '', entries),
  };
}

/** The non-blank song and artist names already in a playlist document, by tab ID. */
export function namesOf(data: Record<string, unknown> | undefined): Names {
  const names: Names = new Map();
  for (const e of data ? entriesOf(data) : []) {
    const songName = typeof e.songName === 'string' ? e.songName : '';
    const artistName = typeof e.artistName === 'string' ? e.artistName : '';
    if (songName || artistName) names.set(e.tabId as string, { songName, artistName });
  }
  return names;
}

/** Whether a playlist document is shared with a link. */
export function isShared(data: Record<string, unknown> | undefined): boolean {
  return data?.visibility === LINK && data.deleted !== true;
}

/** Reads a playlist someone shared, or null if it's deleted or no longer shared. */
export function parseShared(id: string, data: Record<string, unknown>): SharedPlaylist | null {
  return isShared(data) ? parseSharedPlaylist(id, data) : null;
}

function entriesOf(data: Record<string, unknown>): Record<string, unknown>[] {
  return (Array.isArray(data.entries) ? data.entries : []).filter(
    (e): e is Record<string, unknown> => !!e && typeof e === 'object' && typeof (e as { tabId?: unknown }).tabId === 'string',
  );
}
