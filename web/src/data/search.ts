/** Tabs Lite's search API on tabslite.com (`/api/v1`): search, suggestions, popular songs and view counts. */
import { OfflineError } from '../model/errors';
import { cleanQuery } from '../model/search';
import {
  apiErrorMessage,
  parseSearchPage,
  parseSuggestions,
  parseTopSongs,
  newSongsRequestUrl,
  searchRequestUrl,
  suggestRequestUrl,
  viewsRequestBody,
  ViewQueue,
  API_BASE,
  SEARCH_KINDS,
  type SearchKind,
  type SearchPage,
  type SearchSong,
} from '../model/songSearch';
import type { Pages } from './browse';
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
async function getJson(url: string): Promise<unknown> {
  if (!navigator.onLine) throw new OfflineError();
  const response = await fetch(url, { headers: { Accept: 'application/json' } });
  if (!response.ok) {
    const body: unknown = await response.json().catch(() => null);
    throw new ApiError(response.status, apiErrorMessage(body) ?? `${url} returned ${response.status}`);
  }
  // an answer that was cut off, or a Wi-Fi sign-in page in its place, is a failure rather than no results
  return response.json();
}

/** Page `page` (1-based, 20 songs each) of the songs matching `query` that have versions of `kinds`. */
export async function fetchSearchPage(
  query: string,
  page: number,
  kinds: readonly SearchKind[],
  options: { artistId?: string } = {},
): Promise<SearchPage> {
  const result = parseSearchPage(await getJson(searchRequestUrl(query, page, kinds, options.artistId)));
  rememberNames(result.songs);
  return result;
}

/** The last page of results the API serves */
const MAX_SEARCH_PAGE = 50;

/** An artist's songs that have versions, most voted first. */
export const artistSongsPages = (artistId: string): Pages<SearchSong> => songPages((page) => fetchSearchPage('', page, SEARCH_KINDS, { artistId }));

/** The songs with chords last submitted to Tabs Lite, latest first. */
export const newSongsPages = (): Pages<SearchSong> =>
  songPages(async (page) => {
    const result = parseSearchPage(await getJson(newSongsRequestUrl(page)));
    rememberNames(result.songs);
    return result;
  });

/** The songs `fetchPage` returns for each page from 1, each song once. */
function songPages(fetchPage: (page: number) => Promise<SearchPage>): Pages<SearchSong> {
  let page = 0;
  let done = false;
  const listed = new Set<string>();
  return {
    get done() {
      return done;
    },
    async next() {
      const { songs, hasMore } = await fetchPage(page + 1);
      page++;
      done = !hasMore || page === MAX_SEARCH_PAGE;
      // votes that change or songs that are added between two pages can move a song onto both
      const added = songs.filter((song) => !listed.has(song.id));
      added.forEach((song) => listed.add(song.id));
      return added;
    },
  };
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

/** The most viewed songs on Tabs Lite (up to 50), with their Chords versions. */
export async function fetchTopSongs(): Promise<SearchSong[]> {
  const songs = parseTopSongs(await getJson(`${API_BASE}/top`));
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
