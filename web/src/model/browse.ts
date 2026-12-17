/**
 * Alphabetical browsing of songs and artists. Firestore sorts strings by code point, so names
 * starting with "a" come after every name starting with "Z". Each letter is fetched as two sorted
 * streams (upper- and lowercase first letter) that are merged here. Pure functions only.
 */

export const LETTERS = ['#', ...'ABCDEFGHIJKLMNOPQRSTUVWXYZ'];

export interface NameRange {
  /** Inclusive lower bound */
  start: string;
  /** Exclusive upper bound */
  end: string;
}

/** The name ranges that make up a letter. `#` is everything that isn't A to Z: digits, punctuation, and other letters such as É. */
export function letterRanges(letter: string): NameRange[] {
  if (letter === '#') {
    return [
      { start: '', end: 'A' },
      { start: '[', end: 'a' },
      { start: '{', end: '\u{10ffff}' },
    ];
  }
  const upper = letter.toUpperCase();
  const lower = letter.toLowerCase();
  const next = (c: string) => String.fromCharCode(c.charCodeAt(0) + 1);
  return [
    { start: upper, end: next(upper) },
    { start: lower, end: next(lower) },
  ];
}

export function isLetter(value: string | null | undefined): value is string {
  return !!value && LETTERS.includes(value);
}

/**
 * Sort key that matches Firestore's order within each stream of a letter and orders the streams
 * together: a first letter from a to z is upper-cased, the rest compared by code point as Firestore does.
 */
export function browseKey(name: string): string {
  return name.replace(/^[a-z]/, (letter) => letter.toUpperCase());
}

function compareKeys(a: string, b: string): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

export interface Stream<T> {
  /** Fetched but not yet shown, in the stream's order */
  buffer: T[];
  /** True once the stream has no more items to fetch */
  done: boolean;
}

/**
 * Takes the items that can be shown in order from the streams' buffers. An item is safe to show
 * once every stream that may still have more has fetched past it. Returns the items to show and
 * what's left in each buffer.
 */
export function takeMerged<T>(streams: Stream<T>[], nameOf: (item: T) => string): { shown: T[]; buffers: T[][] } {
  if (streams.length === 1) return { shown: streams[0].buffer, buffers: [[]] };
  const open = streams.filter((s) => !s.done);
  if (open.some((s) => s.buffer.length === 0)) return { shown: [], buffers: streams.map((s) => s.buffer) };
  const bound = open.length
    ? open.map((s) => browseKey(nameOf(s.buffer[s.buffer.length - 1]))).reduce((min, k) => (compareKeys(k, min) < 0 ? k : min))
    : null;
  const shown: T[] = [];
  const buffers = streams.map((s) => {
    const keep: T[] = [];
    for (const item of s.buffer) {
      if (bound === null || compareKeys(browseKey(nameOf(item)), bound) <= 0) shown.push(item);
      else keep.push(item);
    }
    return keep;
  });
  shown.sort((a, b) => compareKeys(browseKey(nameOf(a)), browseKey(nameOf(b))));
  return { shown, buffers };
}

export interface ArtistSummary {
  artistId: string;
  artistName: string;
  /** Songs among the ones counted */
  songs: number;
  votes: number;
}

/** Artists of a list of songs, most voted first. Songs without an artist ID are skipped. */
export function artistsOf(songs: { artistId?: string; artistName: string; votes: number }[]): ArtistSummary[] {
  const byId = new Map<string, ArtistSummary>();
  for (const song of songs) {
    if (!song.artistId) continue;
    const artist = byId.get(song.artistId) ?? { artistId: song.artistId, artistName: song.artistName, songs: 0, votes: 0 };
    artist.songs += 1;
    artist.votes += song.votes;
    byId.set(song.artistId, artist);
  }
  return [...byId.values()].sort((a, b) => b.votes - a.votes || a.artistName.localeCompare(b.artistName));
}
