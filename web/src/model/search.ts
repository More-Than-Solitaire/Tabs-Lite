/**
 * Pure helpers for searching the Firestore `songs` collection. Song and artist names are stored in
 * Title Case with apostrophes removed ("Dont Look Back In Anger"), and Firestore comparisons are
 * case-sensitive, so a query is tried in a few spellings.
 */

/** Capitalizes the first letter of every word and lowercases the rest. */
export function titleCase(text: string): string {
  return text.toLowerCase().replace(/(^|[\s(\-/])(\p{L})/gu, (_, sep: string, letter: string) => sep + letter.toUpperCase());
}

/** Collapses whitespace and trims. */
export function cleanQuery(text: string): string {
  return text.replace(/\s+/g, ' ').trim();
}

/** The spellings of `query` worth looking up: as typed, Title Case, and Title Case without apostrophes. */
export function queryVariants(query: string): string[] {
  const q = cleanQuery(query);
  if (!q) return [];
  const title = titleCase(q);
  return unique([q, title, title.replace(/['’]/g, '')]);
}

/**
 * Ways to read a multi-word query as "<song> <artist>", the way UG suggestions are often written
 * ("wonderwall oasis"). Returns at most `max` splits, longest song name first.
 */
export function songArtistSplits(query: string, max = 3): { song: string; artist: string }[] {
  const by = cleanQuery(query).match(/^(.+?) by (.+)$/i);
  if (by) return [{ song: normalizeName(by[1]), artist: normalizeName(by[2]) }];

  const words = cleanQuery(query).split(' ').filter(Boolean);
  const splits: { song: string; artist: string }[] = [];
  for (let i = words.length - 1; i >= 1 && splits.length < max; i--) {
    splits.push({
      song: normalizeName(words.slice(0, i).join(' ')),
      artist: normalizeName(words.slice(i).join(' ')),
    });
  }
  return splits;
}

/** Title Case without apostrophes: the form names are stored in. */
export function normalizeName(text: string): string {
  return titleCase(cleanQuery(text)).replace(/['’]/g, '');
}

/** Upper bound for a Firestore prefix range query (`>= prefix` and `< prefixEnd(prefix)`). */
export function prefixEnd(prefix: string): string {
  return prefix + '';
}

export interface SongHit {
  id: string;
  songName: string;
  artistName: string;
  /** The artist's document ID, for the artist page; empty if unknown */
  artistId?: string;
  votes: number;
  versions: number;
}

/** How well a song matches the query; higher is better. */
export function matchScore(song: SongHit, query: string): number {
  const q = normalizeName(query).toLowerCase();
  const name = song.songName.toLowerCase();
  const artist = song.artistName.toLowerCase();
  if (`${name} ${artist}` === q) return 5;
  if (name === q) return 4;
  if (artist === q) return 3;
  if (name.startsWith(q)) return 2;
  if (artist.startsWith(q)) return 1;
  return 0;
}

/** De-duplicates by ID, then sorts by match quality and popularity. */
export function rankSongs(songs: SongHit[], query: string): SongHit[] {
  const byId = new Map<string, SongHit>();
  for (const song of songs) byId.set(song.id, song);
  return [...byId.values()]
    .map((song) => ({ song, score: matchScore(song, query) }))
    .sort((a, b) => b.score - a.score || b.song.votes - a.song.votes)
    .map(({ song }) => song);
}

/**
 * Filters cached UG suggestions for the full query. The UG endpoint only accepts the first five
 * characters, like the Android app does.
 */
export function filterSuggestions(suggestions: string[], query: string, max = 8): string[] {
  const q = cleanQuery(query).toLowerCase();
  return unique(suggestions.filter((s) => s.toLowerCase().includes(q))).slice(0, max);
}

function unique<T>(items: T[]): T[] {
  return [...new Set(items)];
}

/** A suggestion split into the part that matches the typed query and the rest, for bolding the rest. */
export interface MatchPart {
  text: string;
  match: boolean;
}

/**
 * Splits `suggestion` around the first case-insensitive occurrence of `query`, so the typed part can be
 * shown muted and the completion bold. Returns one non-matching part when the query isn't found.
 */
export function highlightMatch(suggestion: string, query: string): MatchPart[] {
  const q = cleanQuery(query).toLowerCase();
  const start = q ? suggestion.toLowerCase().indexOf(q) : -1;
  if (start < 0) return [{ text: suggestion, match: false }];
  const end = start + q.length;
  return [
    { text: suggestion.slice(0, start), match: false },
    { text: suggestion.slice(start, end), match: true },
    { text: suggestion.slice(end), match: false },
  ].filter((part) => part.text);
}

export const MAX_RECENT_SEARCHES = 5;

/** Puts `query` first in the recent searches, without duplicates (ignoring case), keeping at most `max`. */
export function addRecentSearch(recent: string[], query: string, max = MAX_RECENT_SEARCHES): string[] {
  const q = cleanQuery(query);
  if (!q) return recent;
  return [q, ...recent.filter((r) => r.toLowerCase() !== q.toLowerCase())].slice(0, max);
}

/** Reads a stored recent-searches list, dropping anything that isn't a non-empty string. */
export function parseRecentSearches(value: unknown, max = MAX_RECENT_SEARCHES): string[] {
  if (!Array.isArray(value)) return [];
  return unique(value.filter((s): s is string => typeof s === 'string' && s.trim() !== '')).slice(0, max);
}
