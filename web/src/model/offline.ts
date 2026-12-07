/**
 * Which tabs this browser keeps for offline reading. Pure functions only, so they're unit tested
 * directly; the IndexedDB side is in `store/offline.ts`.
 *
 * Like the app, every tab in Favorites or a playlist is downloaded and kept. Other tabs the user
 * opened are kept too, up to [MAX_OTHER_TABS], dropping the ones used longest ago.
 */
import type { PlaylistLibrary } from './playlists';

/** Tabs outside the library that stay saved, most recently used first. */
export const MAX_OTHER_TABS = 200;

/** Saved tabs older than this are refreshed in the background when they're opened online. */
export const REFRESH_AFTER_MS = 7 * 24 * 60 * 60 * 1000;

export interface SavedTabInfo {
  id: string;
  /** Epoch milliseconds when the tab was last opened or listed. */
  usedAt: number;
}

/** Every tab ID in Favorites and the playlists, without duplicates. */
export function libraryTabIds(library: PlaylistLibrary): string[] {
  const ids = new Set<string>();
  for (const playlist of [library.favorites, ...library.playlists]) {
    for (const entry of playlist.entries) ids.add(entry.tabId);
  }
  return [...ids];
}

/** Library tabs that aren't saved yet, in library order. */
export function missingTabIds(libraryIds: string[], savedIds: Iterable<string>): string[] {
  const saved = new Set(savedIds);
  return libraryIds.filter((id) => !saved.has(id));
}

/** Saved tabs to delete: those outside the library, beyond the [max] most recently used. */
export function tabsToEvict(saved: SavedTabInfo[], libraryIds: Iterable<string>, max = MAX_OTHER_TABS): string[] {
  const keep = new Set(libraryIds);
  return saved
    .filter((t) => !keep.has(t.id))
    .sort((a, b) => b.usedAt - a.usedAt)
    .slice(max)
    .map((t) => t.id);
}

export function needsRefresh(savedAt: number, now = Date.now()): boolean {
  return now - savedAt > REFRESH_AFTER_MS;
}
