/** Searching the songs already on this device by name, for the filter in Favorites and playlists and for searching offline. */
import { SEARCH_KINDS, type SearchKind } from './songSearch';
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
