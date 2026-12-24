/**
 * Requests to and responses from Tabs Lite's own search (`/api/v1/search`, `/suggest`, `/top` and
 * `/views` on tabslite.com, backed by Azure AI Search), kept free of `fetch` so they can be tested.
 */
import { isObject, str, strings } from './parse';
import { cleanQuery } from './search';
import { typeOf } from './versions';

/** Where the search routes are; same origin as the site, so no CORS. */
export const API_BASE = '/api/v1';

/** The kinds of tab search can filter by, in the order of the filter pills. */
export const SEARCH_KINDS = ['Chords', 'Tabs', 'Ukulele', 'Bass', 'Drums'] as const;

/** One of `SEARCH_KINDS`. */
export type SearchKind = (typeof SEARCH_KINDS)[number];

/** What search filters by when no kind is picked, as the API does. */
export const DEFAULT_KINDS: readonly SearchKind[] = ['Chords'];

/** The longest text the API searches for, in characters; it refuses a longer one. */
export const MAX_QUERY_LENGTH = 200;

/** What's sent for `query`: as much of it as the API takes, which is plenty to find a song by a verse of its lyrics. */
const sentQuery = (query: string): string => cleanQuery(query).slice(0, MAX_QUERY_LENGTH);

/** The most song IDs `/views` takes in one request. */
export const MAX_VIEW_BATCH = 20;

/** One version (tab) of a song in search results. `date` is epoch seconds, 0 if unknown. */
export interface SearchVersion {
  id: string;
  type: string;
  /** Blank for guitar */
  instrument: string;
  part: string;
  version: number;
  votes: number;
  rating: number;
  difficulty: string;
  tonality: string;
  description: string;
  verified: boolean;
  date: number;
}

/** A song in search results, with only its versions of the kinds asked for, most voted first. */
export interface SearchSong {
  id: string;
  songName: string;
  artistId: string;
  artistName: string;
  versions: SearchVersion[];
}

/** One page of search results. `fuzzy` means nothing matched exactly, so these are typo-tolerant matches. */
export interface SearchPage {
  songs: SearchSong[];
  hasMore: boolean;
  fuzzy: boolean;
}

/** Whether `value` names a search kind. */
export function isSearchKind(value: string): value is SearchKind {
  return (SEARCH_KINDS as readonly string[]).includes(value);
}

/** The kinds in a `kinds=` parameter, in `SEARCH_KINDS` order; the default when none are valid. */
export function parseKinds(param: string | null | undefined): SearchKind[] {
  const asked = new Set((param ?? '').split(',').map((k) => k.trim()));
  const kinds = SEARCH_KINDS.filter((k) => asked.has(k));
  return kinds.length ? kinds : [...DEFAULT_KINDS];
}

/** The `kinds=` value for `kinds`, or undefined when it's the default (so URLs stay short). */
export function kindsParam(kinds: readonly SearchKind[]): string | undefined {
  const sorted = SEARCH_KINDS.filter((k) => kinds.includes(k));
  if (!sorted.length || sorted.join() === DEFAULT_KINDS.join()) return undefined;
  return sorted.join(',');
}

/** `kinds` with `kind` switched on or off; switching off the last one leaves it on, since search needs one. */
export function toggleKind(kinds: readonly SearchKind[], kind: SearchKind): SearchKind[] {
  const next = kinds.includes(kind) ? kinds.filter((k) => k !== kind) : [...kinds, kind];
  return next.length ? SEARCH_KINDS.filter((k) => next.includes(k)) : [...kinds];
}

/** The `/search` request for page `page` (1-based) of `query`, optionally within one artist's songs (all of them if `query` is blank). */
export function searchRequestUrl(query: string, page: number, kinds: readonly SearchKind[], artistId?: string): string {
  const params = new URLSearchParams({ q: sentQuery(query), page: String(Math.max(1, Math.floor(page))) });
  const k = kindsParam(kinds);
  if (k) params.set('kinds', k);
  if (artistId) params.set('artist', artistId);
  return `${API_BASE}/search?${params}`;
}

/** The `/suggest` request for what's been typed. */
export function suggestRequestUrl(query: string): string {
  return `${API_BASE}/suggest?${new URLSearchParams({ q: sentQuery(query) })}`;
}

/** The `/top` request for the most viewed songs with versions of `kinds`. */
export function topRequestUrl(kinds: readonly SearchKind[] = DEFAULT_KINDS): string {
  const k = kindsParam(kinds);
  return k ? `${API_BASE}/top?${new URLSearchParams({ kinds: k })}` : `${API_BASE}/top`;
}

/** The `/views` request body for `songIds`. */
export function viewsRequestBody(songIds: readonly string[]): string {
  return JSON.stringify({ songIds });
}

/** Reads a `/search` response; anything malformed is dropped rather than failing the page. */
export function parseSearchPage(body: unknown): SearchPage {
  if (!isObject(body)) return { songs: [], hasMore: false, fuzzy: false };
  return { songs: parseSongs(body.songs), hasMore: body.hasMore === true, fuzzy: body.fuzzy === true };
}

/** Reads a `/top` response's songs. */
export function parseTopSongs(body: unknown): SearchSong[] {
  return isObject(body) ? parseSongs(body.songs) : [];
}

/** Reads a `/suggest` response: non-empty suggestions, without duplicates. */
export function parseSuggestions(body: unknown, max = 10): string[] {
  if (!isObject(body)) return [];
  return [...new Set(strings(body.suggestions).map((s) => s.trim()).filter(Boolean))].slice(0, max);
}

/** The error message of an API error body (`{"error": "..."}`), if it has one. */
export function apiErrorMessage(body: unknown): string | undefined {
  return isObject(body) && typeof body.error === 'string' ? body.error : undefined;
}

function parseSongs(value: unknown): SearchSong[] {
  if (!Array.isArray(value)) return [];
  return value.map(parseSong).filter((s): s is SearchSong => s !== null);
}

/** A song, or null without an ID or name. */
function parseSong(value: unknown): SearchSong | null {
  if (!isObject(value)) return null;
  const id = idOf(value.song_id);
  const songName = str(value.song_name);
  if (!id || !songName) return null;
  const versions = Array.isArray(value.versions)
    ? value.versions.map(parseVersion).filter((v): v is SearchVersion => v !== null)
    : [];
  return { id, songName, artistId: idOf(value.artist_id), artistName: str(value.artist_name), versions };
}

/** A version, or null without an ID. */
function parseVersion(value: unknown): SearchVersion | null {
  if (!isObject(value)) return null;
  const id = idOf(value.id);
  if (!id) return null;
  return {
    id,
    type: str(value.type),
    instrument: str(value.instrument),
    part: str(value.part),
    version: num(value.version),
    votes: num(value.votes),
    rating: num(value.rating),
    difficulty: str(value.difficulty),
    tonality: str(value.tonality_name),
    description: str(value.version_description),
    verified: value.verified === true || value.verified === 1,
    date: num(value.date),
  };
}

/** IDs are strings, but old numeric ones may still come through as numbers. */
function idOf(value: unknown): string {
  if (typeof value === 'number' && Number.isFinite(value)) return String(value);
  return str(value).trim();
}

function num(value: unknown): number {
  const n = typeof value === 'string' ? Number(value) : value;
  return typeof n === 'number' && Number.isFinite(n) ? n : 0;
}

/** A version's kind, named as on the song page ("Chords", "Ukulele Chords", "Bass Tabs", …). */
export function versionKind(version: Pick<SearchVersion, 'type' | 'instrument'>): string {
  return typeOf(version);
}

/** `existing` with the songs of the next page added, leaving out songs already shown. */
export function appendPage(existing: readonly SearchSong[], next: readonly SearchSong[]): SearchSong[] {
  const seen = new Set(existing.map((s) => s.id));
  return [...existing, ...next.filter((s) => !seen.has(s.id))];
}

/** Song IDs waiting to be sent to `/views`: each viewed song once, in the order first viewed. */
export class ViewQueue {
  private pending: string[] = [];

  /** Queues `songId`, unless it's blank or already waiting. Returns whether a full batch is waiting. */
  add(songId: string): boolean {
    const id = songId.trim();
    if (id && !this.pending.includes(id)) this.pending.push(id);
    return this.pending.length >= MAX_VIEW_BATCH;
  }

  /** Removes and returns up to `MAX_VIEW_BATCH` IDs to send; empty when nothing is waiting. */
  take(): string[] {
    return this.pending.splice(0, MAX_VIEW_BATCH);
  }

  /** How many IDs are waiting. */
  get size(): number {
    return this.pending.length;
  }
}
