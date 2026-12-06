/**
 * Playlists shared from the app as https://tabslite.com/playlist/{shareId}. The document is
 * sharedPlaylists/{shareId}: { ownerUid, syncId, title, description, entries: [{ tabId,
 * transpose, songName, artistName }], hash, updatedAt }. Shared links use the same path as local
 * playlists, so the ID's shape decides which one a URL means.
 */
import { appendEntry, createPlaylist, type PlaylistLibrary } from './playlists';

export interface SharedEntry {
  tabId: string;
  transpose: number;
  songName: string;
  artistName: string;
}

export interface SharedPlaylist {
  id: string;
  title: string;
  description: string;
  entries: SharedEntry[];
}

/** Share IDs are 20-character Firestore auto-IDs; local playlist IDs are `favorites` or UUIDs. */
export function isShareId(id: string): boolean {
  return /^[A-Za-z0-9]{20}$/.test(id);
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
