/** Searching the songs already on this device by name, for the filter in Favorites and playlists and for searching offline. */
import { SEARCH_KINDS, type SearchKind } from './songSearch';
import { isFavorite, type Playlist, type PlaylistLibrary } from './playlists';
import type { Tab } from './tab';
import { fullTypeOf, typeOf } from './versions';

/** `text` without case, accents or punctuation, so "Beyonce" finds "Beyoncé" and "dont" finds "Don't" */
const fold = (text: string): string =>
  text
    .normalize('NFD')
    .replace(/[\p{M}'’]/gu, '')
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();

/** Whether every word of `query` starts a word of the song's or artist's name. A blank query matches everything. */
export function matchesSong(query: string, song: Pick<Tab, 'songName' | 'artistName'>): boolean {
  const name = ` ${fold(`${song.songName} ${song.artistName}`)}`;
  return fold(query)
    .split(' ')
    .every((word) => !word || name.includes(` ${word}`));
}

/** The search filter a tab comes under, or null for one that has none (a banjo tab) */
function kindOf(tab: Pick<Tab, 'type' | 'instrument'>): SearchKind | null {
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
  if (!fold(query)) return [];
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
  const q = fold(query);
  if (!q) return [];
  const rank = (tab: Tab) => (fold(tab.songName).startsWith(q) ? 0 : 1);
  return tabs
    .filter((tab) => matchesSong(query, tab) && kinds.some((kind) => kind === kindOf(tab)))
    .sort((a, b) => rank(a) - rank(b) || a.songName.localeCompare(b.songName) || b.votes - a.votes)
    .slice(0, MAX_RESULTS);
}
