/** Searching the songs already on this device by name, for the filter in Favorites and playlists and for searching offline. */
import { SEARCH_KINDS, type SearchKind } from './songSearch';
import { isFavorite, type Playlist, type PlaylistLibrary } from './playlists';
import { findByText, fold, matchesClauses, parseSearchText, withoutSyntax, type SearchedSong } from './searchText';
import type { Tab } from './tab';
import { fullTypeOf, typeOf } from './versions';

/**
 * Whether a song matches what was typed, which can say where to look (`searchText.ts`). A blank query matches everything.
 */
export function matchesSong(query: string, song: SearchedSong): boolean {
  return matchesClauses(parseSearchText(query), song, true);
}

/** The search filter a tab comes under, or null for one that has none (a banjo tab) */
export function kindOf(tab: Pick<Tab, 'type' | 'instrument'>): SearchKind | null {
  const instrument = fullTypeOf(tab).match(/^(Ukulele|Bass|Drum)\b/)?.[1];
  if (instrument) return instrument === 'Drum' ? 'Drums' : (instrument as SearchKind);
  return SEARCH_KINDS.find((kind) => kind === typeOf(tab)) ?? null;
}

/** A tab saved on this device that the search box suggests, to open without searching for it */
export interface SavedSuggestion {
  tab: Tab;
  /** The playlist it opens in (Favorites is one), so its transpose applies and the next song follows; null if it's in none */
  place: { playlistId: string; index: number } | null;
  inFavorites: boolean;
  inPlaylist: boolean;
}

/** The most saved songs the search box suggests, which leaves room for searches above a phone's keyboard */
const MAX_SUGGESTIONS = 4;

/**
 * The saved songs `query` finds, one version of each: those in a playlist first, then in Favorites, then the most voted, as
 * the app suggests them. None for a blank query.
 */
export function suggestSaved(tabs: readonly Tab[], query: string, library: PlaylistLibrary): SavedSuggestion[] {
  if (!parseSearchText(query).length) return [];
  const newestFirst = [...library.playlists].sort((a, b) => b.dateCreated - a.dateCreated);
  const placeIn = (playlist: Playlist, tab: Tab) => {
    const index = playlist.entries.findIndex((e) => e.tabId === tab.id);
    return index < 0 ? null : { playlistId: playlist.id, index };
  };
  const found = tabs
    .filter((tab) => matchesSong(query, tab))
    .map((tab): SavedSuggestion => {
      const inOwn = newestFirst.map((p) => placeIn(p, tab)).find((place) => place !== null) ?? null;
      return { tab, place: inOwn ?? placeIn(library.favorites, tab), inFavorites: isFavorite(library, tab.id), inPlaylist: inOwn !== null };
    });
  const rank = (s: SavedSuggestion) => (s.inPlaylist ? 0 : s.inFavorites ? 1 : 2);
  found.sort((a, b) => rank(a) - rank(b) || b.tab.votes - a.tab.votes);
  const songs = new Set<string>();
  return found
    .filter(({ tab }) => {
      const song = tab.songId || tab.id;
      return !songs.has(song) && songs.add(song);
    })
    .slice(0, MAX_SUGGESTIONS);
}

/** The most saved tabs a search lists */
const MAX_RESULTS = 50;

/** The tabs among `tabs` that `query` finds, of `kinds`: those whose song starts with it first, then by name. */
export function searchSaved(tabs: readonly Tab[], query: string, kinds: readonly SearchKind[]): Tab[] {
  if (!parseSearchText(query).length) return [];
  const q = fold(withoutSyntax(query)).trim();
  const rank = (tab: Tab) => (fold(tab.songName).startsWith(q) ? 0 : 1);
  const ofKinds = tabs.filter((tab) => kinds.some((kind) => kind === kindOf(tab)));
  return findByText(ofKinds, query, (tab) => tab)
    .sort((a, b) => rank(a) - rank(b) || a.songName.localeCompare(b.songName) || b.votes - a.votes)
    .slice(0, MAX_RESULTS);
}

/** The user's tagged songs `tabs` of `kinds` that `query` finds, by song and artist; all of them for a blank one */
export function taggedSongs(tabs: readonly Tab[], query: string, kinds: readonly SearchKind[] = SEARCH_KINDS): Tab[] {
  const byNames = (a: Tab, b: Tab) => a.songName.localeCompare(b.songName) || a.artistName.localeCompare(b.artistName);
  // with every kind, also the ones without a filter
  const ofKinds = kinds.length === SEARCH_KINDS.length ? tabs : tabs.filter((tab) => kinds.some((kind) => kind === kindOf(tab)));
  return [...findByText(ofKinds, query, (tab) => tab)].sort(byNames);
}
