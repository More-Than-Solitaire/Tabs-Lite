/**
 * Playlists shared as https://tabslite.com/playlist/{id}, ported from the app's `SharedPlaylist`
 * (data/sync/SharedPlaylist.kt). A shared playlist is the owner's synced `playlists/{id}` document
 * with `visibility: 'link'` (see remotePlaylists.ts), so the link always shows the current playlist.
 * Shared links use the same path as local playlists: a playlist in this browser's library opens
 * as its own, any other as a shared one.
 */
import { isObject, str } from './parse';
import { appendEntry, createPlaylist, type PlaylistLibrary } from './playlists';

const LINK_PREFIX = 'https://tabslite.com/playlist/';

export interface SharedEntry {
  tabId: string;
  transpose: number;
  songName: string;
  artistName: string;
  /** When its owner added it, in ms since the epoch; 0 if that isn't known */
  dateAdded: number;
}

/** What someone opening a shared playlist sees (`SharedPlaylist.Snapshot`). */
export interface Snapshot {
  title: string;
  description: string;
  entries: SharedEntry[];
}

export interface SharedPlaylist extends Snapshot {
  id: string;
}

export function shareLink(id: string): string {
  return LINK_PREFIX + id;
}

/** The entries of a playlist document that name a tab. */
export function entriesOf(data: Record<string, unknown>): (Record<string, unknown> & { tabId: string })[] {
  const entries: unknown[] = Array.isArray(data.entries) ? data.entries : [];
  return entries.filter((e): e is Record<string, unknown> & { tabId: string } => isObject(e) && typeof e.tabId === 'string');
}

export function parseSharedPlaylist(id: string, data: Record<string, unknown>): SharedPlaylist {
  return {
    id,
    title: str(data.title),
    description: str(data.description),
    entries: entriesOf(data).map((e) => ({
      tabId: e.tabId,
      transpose: Number.isInteger(e.transpose) ? (e.transpose as number) : 0,
      songName: str(e.songName),
      artistName: str(e.artistName),
      dateAdded: Number(e.dateAdded) || 0,
    })),
  };
}

/** Save a shared playlist as a new local playlist (fresh ID), keeping each entry's transpose. */
export function copySharedPlaylist(library: PlaylistLibrary, shared: SharedPlaylist, now = Date.now()): [PlaylistLibrary, string] {
  const [withPlaylist, created] = createPlaylist(library, shared.title || 'Shared playlist', shared.description, now);
  const filled = shared.entries.reduce((p, e) => appendEntry(p, e.tabId, e.transpose, now), created);
  return [{ ...withPlaylist, playlists: withPlaylist.playlists.map((p) => (p.id === created.id ? filled : p)) }, created.id];
}
