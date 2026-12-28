/** The site's own URLs that carry parameters: each is built and read here, so the two can't drift apart. */
import { normalizeTranspose } from '../model/chord';
import { RECENTS } from '../model/playHistory';
import { usualKinds, withFilters, type SearchDefinition } from '../model/searchDefinition';
import { DEFAULT_KINDS, parseKinds, SEARCH_KINDS } from '../model/songSearch';
import { withoutNumber, type DraftSummary } from '../model/tabDraft';
import { navigate } from '../router';

export const tabUrl = (tabId: string) => `/tab/${encodeURIComponent(tabId)}`;
export const songUrl = (songId: string) => `/song/${encodeURIComponent(songId)}`;
export const playlistUrl = (playlistId: string) => `/playlist/${encodeURIComponent(playlistId)}`;

/** The parameters that say what a search page looks for; the kinds of tab are left out when they're the usual ones */
function searchParams(definition: SearchDefinition): string {
  const { query, kinds, recent, tags } = definition;
  const params = new URLSearchParams({ q: query.trim() });
  if (recent) params.set('recent', recent);
  if (tags.length) params.set('tags', tags.join(','));
  const chosen = SEARCH_KINDS.filter((k) => kinds.includes(k));
  if (chosen.length && chosen.join() !== usualKinds(definition).join()) params.set('kinds', chosen.join(','));
  return params.toString();
}

/** `/search?q=<query>`, with `&recent=<opened or played>` for songs in the play history, `&tags=<IDs>` for the user's songs with all those tags, and `&kinds=<kinds>` unless they're the usual ones */
export const searchUrl = (definition: SearchDefinition): string => `/search?${searchParams(definition)}`;

/** `/saved-search/<id>`, or with what it was changed to look for, which isn't saved yet */
export const savedSearchUrl = (id: string, changed?: SearchDefinition): string => `/saved-search/${encodeURIComponent(id)}${changed ? `?${searchParams(changed)}` : ''}`;

/** A search for nothing */
export const NO_SEARCH: SearchDefinition = { query: '', kinds: DEFAULT_KINDS, recent: null, tags: [] };

/** All the songs with the user's tag `tagId` */
export const tagUrl = (tagId: string): string => searchUrl(withFilters(NO_SEARCH, { tags: [tagId] }));

/** What a search page's URL looks for, or null if it doesn't say */
export function searchDefinition({ searchParams: params }: URL): SearchDefinition | null {
  const recent = RECENTS.find((r) => r === params.get('recent')) ?? null;
  const tags = (params.get('tags') ?? '').split(',').filter(Boolean);
  if (!recent && !tags.length && !params.has('q')) return null;
  const kinds = params.get('kinds');
  return { query: params.get('q') ?? '', recent, tags, kinds: kinds ? parseKinds(kinds) : usualKinds({ recent, tags }) };
}

/** Where a tab was opened from, when it's part of a playlist. */
export interface PlaylistContext {
  playlistId: string;
  index: number;
}

/** A tab opened as entry `index` of a playlist: `/tab/<id>?playlist=<id>&i=<index>`. */
export function playlistTabUrl(tabId: string, { playlistId, index }: PlaylistContext): string {
  return `${tabUrl(tabId)}?${new URLSearchParams({ playlist: playlistId, i: String(index) })}`;
}

export function parsePlaylistContext(url: URL): PlaylistContext | undefined {
  const playlistId = url.searchParams.get('playlist');
  const index = Number(url.searchParams.get('i'));
  return playlistId && Number.isInteger(index) && index >= 0 ? { playlistId, index } : undefined;
}

/** The list of what moderators answered about the user's tabs and fixes */
export const RESPONSES_PATH = '/responses';

/** What the automatic review left to admins, for them to decide */
export const REVIEW_PATH = '/review';

const TRANSPOSE_PARAM = 'transpose';

/** A tab opened from a playlist someone shared, in the key they play it in: `/tab/<id>?transpose=<half steps>`. */
export function sharedTabUrl(tabId: string, transpose: number): string {
  return `${tabUrl(tabId)}?${new URLSearchParams({ [TRANSPOSE_PARAM]: String(transpose) })}`;
}

/** The half steps a link opens its tab in, or undefined to use the ones saved for the tab. */
export function transposeParam(url: URL): number | undefined {
  const value = url.searchParams.get(TRANSPOSE_PARAM);
  return value && /^-?\d{1,2}$/.test(value) ? normalizeTranspose(Number(value)) : undefined;
}

const INVITE_PARAM = 'invite';

/** The invite secret of a link to a private tab or playlist (`?invite=<secret>`). */
export function inviteParam(url: URL): string | undefined {
  return url.searchParams.get(INVITE_PARAM) ?? undefined;
}

/** Takes the invite out of the page's URL, once it has been used or isn't needed. */
export function dropInvite() {
  const url = new URL(location.href);
  if (!url.searchParams.has(INVITE_PARAM)) return;
  url.searchParams.delete(INVITE_PARAM);
  navigate(url.pathname + url.search + url.hash, true);
}

/**
 * `/create`: a new tab. With a `query`, the song picker opens searching for it, or (if `newSong`)
 * describing a new song named `query`.
 */
export function createUrl(query = '', newSong = false): string {
  const params = new URLSearchParams();
  if (query.trim()) params.set('q', query.trim());
  if (newSong) params.set('new', '1');
  return params.size ? `/create?${params}` : '/create';
}

/** `/create/tab?song=<songId>`, optionally starting from an existing tab's content (`&from=<tabId>`). */
export function createTabUrl(songId: string, fromTabId?: string): string {
  const params = new URLSearchParams({ song: songId });
  if (fromTabId) params.set('from', fromTabId);
  return `/create/tab?${params}`;
}

/** The list of the user's unfinished tabs */
export const DRAFTS_PATH = '/drafts';

/** The editor, opened with a saved draft (`&draft=<key>`). `songId` is its song, if the page linking to it knows better than the draft. */
export function draftUrl({ key, kind, tabId, songId }: DraftSummary, knownSongId = songId): string {
  if (kind === 'newTab' && withoutNumber(key) === 'new') return `/create?${new URLSearchParams({ draft: key })}`;
  const params = new URLSearchParams(knownSongId ? { song: knownSongId } : {});
  if (tabId) params.set(kind === 'fix' ? 'fix' : kind === 'ownTab' ? 'edit' : 'from', tabId);
  params.set('draft', key);
  return `/create/tab?${params}`;
}

/** `/create/tab?song=<songId>&edit=<tabId>`: the author edits their own private or pending tab in place. */
export function editTabUrl(songId: string, tabId: string): string {
  return `/create/tab?${new URLSearchParams({ song: songId, edit: tabId })}`;
}

/** `/create/tab?song=<songId>&fix=<tabId>`: suggest a fix to a tab, which replaces it once approved. */
export function suggestFixUrl(songId: string, tabId: string): string {
  return `/create/tab?${new URLSearchParams({ song: songId, fix: tabId })}`;
}
