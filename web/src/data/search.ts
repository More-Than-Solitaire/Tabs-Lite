/** Tabs Lite's search API on tabslite.com (`/api/v1`): search, suggestions, popular songs and view counts. */
import { OfflineError } from '../model/errors';
import { cleanQuery } from '../model/search';
import {
  apiErrorMessage,
  parseSearchPage,
  parseSuggestions,
  parseTopSongs,
  searchRequestUrl,
  suggestRequestUrl,
  topRequestUrl,
  viewsRequestBody,
  ViewQueue,
  API_BASE,
  type SearchKind,
  type SearchPage,
  type SearchSong,
} from '../model/songSearch';
import { rememberTabNames } from './tabs';

/** A request the API answered with an error status. */
export class ApiError extends Error {
  constructor(
    /** The HTTP status */
    readonly status: number,
    message: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

/** GETs `url` as JSON. Throws `OfflineError` without a connection and `ApiError` for an error status. */
async function getJson(url: string, signal?: AbortSignal): Promise<unknown> {
  if (!navigator.onLine) throw new OfflineError();
  const response = await fetch(url, { signal, headers: { Accept: 'application/json' } });
  const body: unknown = await response.json().catch(() => null);
  if (!response.ok) throw new ApiError(response.status, apiErrorMessage(body) ?? `${url} returned ${response.status}`);
  return body;
}

/** Page `page` (1-based, 20 songs each) of the songs matching `query` that have versions of `kinds`. */
export async function fetchSearchPage(
  query: string,
  page: number,
  kinds: readonly SearchKind[],
  options: { artistId?: string; signal?: AbortSignal } = {},
): Promise<SearchPage> {
  const result = parseSearchPage(await getJson(searchRequestUrl(query, page, kinds, options.artistId), options.signal));
  rememberNames(result.songs);
  return result;
}

/** Suggestions for what's been typed, kept per query so typing back over a word doesn't ask again */
const suggestionCache = new Map<string, Promise<string[]>>();

/**
 * Up to 10 song or artist names completing `text`, or none for fewer than two characters. Never
 * throws: suggestions are a nicety, so a failure just shows none.
 */
export async function fetchSuggestions(text: string): Promise<string[]> {
  const q = cleanQuery(text).toLowerCase();
  if (q.length < 2) return [];
  let request = suggestionCache.get(q);
  if (!request) {
    request = getJson(suggestRequestUrl(q))
      .then((body) => parseSuggestions(body))
      .catch(() => {
        suggestionCache.delete(q);
        return [];
      });
    suggestionCache.set(q, request);
  }
  return request;
}

/** The most viewed songs on Tabs Lite (up to 50), with their versions of `kinds`. */
export async function fetchTopSongs(kinds?: readonly SearchKind[]): Promise<SearchSong[]> {
  const songs = parseTopSongs(await getJson(topRequestUrl(kinds)));
  rememberNames(songs);
  return songs;
}

/** Keeps the names of the listed songs' versions for the tab page. */
function rememberNames(songs: SearchSong[]) {
  for (const song of songs) rememberTabNames(song.versions.map((v) => v.id), song);
}

const views = new ViewQueue();
let flushListening = false;

/**
 * Counts a view of `songId` toward Popular. Views are sent in batches when the page is hidden (or a
 * batch fills up), best effort: one that fails is dropped, since a count is anonymous and not worth retrying.
 */
export function recordSongView(songId: string): void {
  // local builds talk to production through Vite's proxy, so their views would skew Popular
  if (import.meta.env.DEV) return;
  if (!flushListening) {
    flushListening = true;
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'hidden') flushViews();
    });
    // Safari doesn't always fire visibilitychange when a tab closes
    addEventListener('pagehide', flushViews);
  }
  if (views.add(songId)) flushViews();
}

/** Sends the waiting views. `keepalive` lets the request finish after the page is gone. */
function flushViews(): void {
  for (let batch = views.take(); batch.length; batch = views.take()) {
    try {
      void fetch(`${API_BASE}/views`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: viewsRequestBody(batch),
        keepalive: true,
      }).catch(() => undefined);
    } catch {
      // some browsers refuse keepalive requests over their size budget; the count is best effort
    }
  }
}
