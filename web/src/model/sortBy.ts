/** The orders a list of songs can be shown in, as `SortBy` in the app; keep them in step. */
import type { SongPlays } from './playHistory';
import type { Tab } from './tab';

/**
 * An order for songs. `playlistOrder` is the one the user put a playlist's songs in, and `newlyAdded` another list from the server,
 * of the songs last submitted to Tabs Lite, rather than the same songs in another order.
 */
export type SortBy = 'playlistOrder' | 'dateAdded' | 'songName' | 'artistName' | 'popularity' | 'notPlayedRecently' | 'mostPlayed' | 'newlyAdded';

/** What the user picks each order by */
export const SORT_NAMES: Record<SortBy, string> = {
  playlistOrder: 'Playlist order',
  dateAdded: 'Date added',
  songName: 'Title',
  artistName: 'Artist name',
  popularity: 'Popularity',
  notPlayedRecently: 'Not played recently',
  mostPlayed: 'Most played',
  newlyAdded: 'Newly added',
};

/** Every order Favorites can have, the default first */
export const FAVORITES_SORTS = ['dateAdded', 'songName', 'artistName', 'popularity', 'notPlayedRecently', 'mostPlayed'] as const satisfies readonly SortBy[];
/** The orders Popular songs can have */
export const POPULAR_SORTS = ['newlyAdded', 'songName', 'artistName', 'popularity'] as const satisfies readonly SortBy[];
/** An order Popular songs can have */
export type PopularSortBy = (typeof POPULAR_SORTS)[number];

/** Whether `sortBy` needs a play history */
export const usesPlayHistory = (sortBy: SortBy): boolean => sortBy === 'notPlayedRecently' || sortBy === 'mostPlayed';

/** The orders Favorites can have, the default first, with the ones that need a play history only while one is kept */
export const favoritesSorts = (keepsPlayHistory: boolean): SortBy[] => FAVORITES_SORTS.filter((s) => keepsPlayHistory || !usesPlayHistory(s));

/** The orders a playlist can have: its own, which is the default, and those of Favorites */
export const playlistSorts = (keepsPlayHistory: boolean): SortBy[] => ['playlistOrder', ...favoritesSorts(keepsPlayHistory)];

/** `chosen`, or the default of `options` if it isn't there, such as one that needs the play history that was turned off */
export const availableSort = (chosen: SortBy, options: readonly SortBy[]): SortBy => (options.includes(chosen) ? chosen : options[0]);

/** What songs are sorted by; `votes` and `songId` are missing while the song's tab isn't known */
export type SortedTab = Pick<Tab, 'id' | 'songName' | 'artistName'> & Partial<Pick<Tab, 'votes' | 'songId'>>;

/** A song of a list, with when it was added, in ms since the epoch */
interface SortedEntry {
  tabId: string;
  dateAdded: number;
}

/**
 * The order `sortBy` puts `entries` in, as their indexes. `tab` returns an entry's tab, or undefined if it isn't known. By when they
 * were last played, a song `plays` doesn't have counts from when it was added, so a new one isn't first.
 */
export function sortedIndexes<E extends SortedEntry>(entries: readonly E[], sortBy: SortBy, tab: (entry: E) => SortedTab | undefined, plays: SongPlays | null = null): number[] {
  const songs = entries.map((entry, index) => {
    const known = tab(entry);
    const played = plays?.of(known?.id ?? entry.tabId, known?.songId);
    return { index, added: entry.dateAdded, tab: known, lastPlayed: played?.lastAt ?? entry.dateAdded, count: played?.count ?? 0 };
  });
  type Song = (typeof songs)[number];
  const byName = (field: 'songName' | 'artistName') => (a: Song, b: Song) => (a.tab?.[field] ?? '').localeCompare(b.tab?.[field] ?? '');
  const orders: Partial<Record<SortBy, (a: Song, b: Song) => number>> = {
    dateAdded: (a, b) => b.added - a.added,
    songName: byName('songName'),
    artistName: byName('artistName'),
    popularity: (a, b) => (b.tab?.votes ?? 0) - (a.tab?.votes ?? 0),
    notPlayedRecently: (a, b) => a.lastPlayed - b.lastPlayed || a.added - b.added,
    mostPlayed: (a, b) => b.count - a.count || b.lastPlayed - a.lastPlayed,
  };
  const order = orders[sortBy];
  return (order ? songs.sort(order) : songs).map((song) => song.index);
}
