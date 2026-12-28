/** The site's own URLs that carry parameters: each is built and read here, so the two can't drift apart. */
import { normalizeTranspose } from '../model/chord';
import { kindsParam, parseKinds, type SearchKind } from '../model/songSearch';
import { withoutNumber, type DraftSummary } from '../model/tabDraft';
import { navigate } from '../router';

export const tabUrl = (tabId: string) => `/tab/${encodeURIComponent(tabId)}`;
export const songUrl = (songId: string) => `/song/${encodeURIComponent(songId)}`;
export const playlistUrl = (playlistId: string) => `/playlist/${encodeURIComponent(playlistId)}`;

/** `/search?q=<query>`, with `&kinds=<kinds>` unless they're the default (chords). With `tagIds`, it only finds the user's songs with those tags (`&tags=<IDs>`). */
export function searchUrl(query: string, kinds: readonly SearchKind[] = [], tagIds: readonly string[] = []): string {
  const params = new URLSearchParams({ q: query.trim() });
  const k = kindsParam(kinds);
  if (k) params.set('kinds', k);
  if (tagIds.length) params.set('tags', tagIds.join(','));
  return `/search?${params}`;
}

/** The kinds of tab a search page filters by, from its `kinds=` parameter. */
export function searchKinds(url: URL): SearchKind[] {
  return parseKinds(url.searchParams.get('kinds'));
}

/** The IDs of the user's tags a search page finds songs by, from its `tags=` parameter; empty for an ordinary search. */
export const searchTags = (url: URL): string[] => (url.searchParams.get('tags') ?? '').split(',').filter(Boolean);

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
