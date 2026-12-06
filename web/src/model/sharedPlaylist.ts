/**
 * Playlists shared as https://tabslite.com/playlist/{shareId}, ported from the app's
 * `SharedPlaylist` (data/sync/SharedPlaylist.kt). The document is sharedPlaylists/{shareId}:
 * { ownerUid, syncId, title, description, entries: [{ tabId, transpose, songName, artistName }],
 * hash, updatedAt }. Shared links use the same path as local playlists, so the ID's shape decides
 * which one a URL means. Keep the hash in step with the app: both sides republish when it differs.
 */
import { appendEntry, createPlaylist, type Playlist, type PlaylistLibrary } from './playlists';
import { sha256Hex } from './sha256';

export const SHARED_PLAYLISTS = 'sharedPlaylists';
const LINK_PREFIX = 'https://tabslite.com/playlist/';

export interface SharedEntry {
  tabId: string;
  transpose: number;
  songName: string;
  artistName: string;
}

/** The published content of a shared playlist (`SharedPlaylist.Snapshot`). */
export interface Snapshot {
  title: string;
  description: string;
  entries: SharedEntry[];
}

export interface SharedPlaylist extends Snapshot {
  id: string;
}

/** A snapshot the signed-in account has published (`SharedPlaylist.Published`). */
export interface Published {
  shareId: string;
  /** The sync ID (local playlist ID) it was published from */
  syncId: string;
  /** The [snapshotHash] of what's currently published */
  hash: string;
}

/** Share IDs are 20-character Firestore auto-IDs; local playlist IDs are `favorites` or UUIDs. */
export function isShareId(id: string): boolean {
  return /^[A-Za-z0-9]{20}$/.test(id);
}

export function shareLink(shareId: string): string {
  return LINK_PREFIX + shareId;
}

/** Same canonical form and SHA-256 as the app's `Snapshot.hash`. */
export function snapshotHash(snapshot: Snapshot): string {
  let canonical = `${snapshot.title}\u0000${snapshot.description}`;
  for (const e of snapshot.entries) canonical += `\u0000${e.tabId}|${e.transpose}|${e.songName}|${e.artistName}`;
  return sha256Hex(canonical);
}

/**
 * The snapshot to publish for a playlist. Names come from `names` (tabs loaded from Firestore),
 * falling back to `previous` (what's published now) so a tab that failed to load doesn't blank
 * its name; they're blank only if neither knows the tab, as in the app.
 */
export function snapshotOf(
  playlist: Playlist,
  names: Map<string, { songName: string; artistName: string }>,
  previous?: Snapshot,
): Snapshot {
  const old = new Map(previous?.entries.map((e) => [e.tabId, e]));
  return {
    title: playlist.title,
    description: playlist.description,
    entries: playlist.entries.map((e) => {
      const name = names.get(e.tabId) ?? old.get(e.tabId);
      return { tabId: e.tabId, transpose: e.transpose, songName: name?.songName ?? '', artistName: name?.artistName ?? '' };
    }),
  };
}

/**
 * Which published snapshots are out of date and what to publish instead. Snapshots of playlists
 * that aren't in this browser are left alone: the playlist may just not have synced here yet.
 */
export function planRepublish(published: Published[], local: Map<string, Snapshot>): [string, Snapshot][] {
  return published.flatMap((share): [string, Snapshot][] => {
    const current = local.get(share.syncId);
    return current && snapshotHash(current) !== share.hash ? [[share.shareId, current]] : [];
  });
}

/** The Firestore fields for a snapshot (the caller adds `updatedAt`, and `ownerUid`/`syncId` on create). */
export function toDocument(snapshot: Snapshot): Record<string, unknown> {
  return {
    title: snapshot.title,
    description: snapshot.description,
    entries: snapshot.entries.map((e) => ({ tabId: e.tabId, transpose: e.transpose, songName: e.songName, artistName: e.artistName })),
    hash: snapshotHash(snapshot),
  };
}

export function parseSharedPlaylist(id: string, data: Record<string, unknown>): SharedPlaylist {
  const str = (v: unknown) => (typeof v === 'string' ? v : '');
  const entries = Array.isArray(data.entries) ? data.entries : [];
  return {
    id,
    title: str(data.title),
    description: str(data.description),
    entries: entries
      .filter((e): e is Record<string, unknown> => !!e && typeof e === 'object' && typeof (e as { tabId?: unknown }).tabId === 'string')
      .map((e) => ({
        tabId: e.tabId as string,
        transpose: Number.isInteger(e.transpose) ? (e.transpose as number) : 0,
        songName: str(e.songName),
        artistName: str(e.artistName),
      })),
  };
}

/** Save a shared playlist as a new local playlist (fresh ID), keeping each entry's transpose. */
export function copySharedPlaylist(library: PlaylistLibrary, shared: SharedPlaylist, now = Date.now()): [PlaylistLibrary, string] {
  const [withPlaylist, created] = createPlaylist(library, shared.title || 'Shared playlist', shared.description, now);
  const filled = shared.entries.reduce((p, e) => appendEntry(p, e.tabId, e.transpose, now), created);
  return [{ ...withPlaylist, playlists: withPlaylist.playlists.map((p) => (p.id === created.id ? filled : p)) }, created.id];
}
