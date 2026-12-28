/**
 * What a search looks for, and the searches the user saved, which are listed with the playlists but find their songs again each time they're
 * opened. As `SearchDefinition`, `SavedSearch` and `LocalSearch` in the app; keep them in step. Pure functions only.
 */
import { isObject } from './parse';
import { RECENTS, type PlayedTab, type Recent } from './playHistory';
import { newPlaylistId } from './playlists';
import { kindOf } from './savedSearch';
import { findByText } from './searchText';
import { DEFAULT_KINDS, SEARCH_KINDS, type SearchKind } from './songSearch';
import type { Tab } from './tab';
import { byName, findTag, type SongTag } from './tags';

/** Everything a search looks for */
export interface SearchDefinition {
  /** What was typed, with the syntax of `searchText.ts`; may be empty */
  query: string;
  kinds: readonly SearchKind[];
  /** Only find tabs that were opened or played in this browser; null for any */
  recent: Recent | null;
  /** The IDs of the user's tags; only finds songs with all of them. Empty for any song. */
  tags: readonly string[];
}

/** Whether only the user's own songs are searched, so nobody else's search is asked and it needs no Pro */
export const isLocal = ({ recent, tags }: Pick<SearchDefinition, 'recent' | 'tags'>): boolean => recent !== null || tags.length > 0;

/** Whether there's nothing to look for */
export const isEmptySearch = (definition: SearchDefinition): boolean => !definition.query.trim() && !isLocal(definition);

/** The kinds a search has until others are picked: all of them among the user's own songs, and chords otherwise */
export const usualKinds = (where: Pick<SearchDefinition, 'recent' | 'tags'>): readonly SearchKind[] => (isLocal(where) ? SEARCH_KINDS : DEFAULT_KINDS);

/** `definition` with other recent songs or tags. Its kinds start over when that changes where it searches. */
export function withFilters(definition: SearchDefinition, filters: Partial<Pick<SearchDefinition, 'recent' | 'tags'>>): SearchDefinition {
  const changed = { ...definition, ...filters };
  return { ...changed, kinds: isLocal(changed) === isLocal(definition) ? definition.kinds : usualKinds(changed) };
}

/** `definition` without tags that were deleted, or haven't synced to this browser yet */
export function withKnownTags(definition: SearchDefinition, tags: readonly SongTag[]): SearchDefinition {
  const known = definition.tags.filter((id) => tags.some((t) => t.id === id));
  return known.length === definition.tags.length ? definition : withFilters(definition, { tags: known });
}

/** The names of the tags `ids`, in the order they're listed */
export const tagNames = (tags: readonly SongTag[], ids: readonly string[]): string[] => byName(tags.filter((t) => ids.includes(t.id))).map((t) => t.name);

/** The IDs of the tabs that have all the tags `ids`, or null if it's for none */
export function tabsWithTags(tags: readonly SongTag[], ids: readonly string[]): Set<string> | null {
  if (!ids.length) return null;
  const [first, ...others] = ids.map((id) => new Set(tags.find((t) => t.id === id)?.entries.map((e) => e.tabId)));
  return new Set([...first].filter((tabId) => others.every((o) => o.has(tabId))));
}

const idKey = (ids: readonly string[]) => [...ids].sort().join();
const kindKey = (kinds: readonly SearchKind[]) => SEARCH_KINDS.filter((k) => kinds.includes(k)).join();

/** Whether two searches look for the same */
export const sameSearch = (a: SearchDefinition, b: SearchDefinition): boolean =>
  a.query.trim() === b.query.trim() && a.recent === b.recent && kindKey(a.kinds) === kindKey(b.kinds) && idKey(a.tags) === idKey(b.tags);

/** A search the user kept */
export interface SavedSearch {
  /** 32 hex characters, the same on every device in an account */
  id: string;
  /** Its name, or null for "Recently played" until it's renamed */
  name: string | null;
  query: string;
  /** The kinds of tab, by the names the app also has; empty for the usual ones */
  kinds: string[];
  /** The IDs of the user's tags it looks for */
  tags: string[];
  recent: Recent | null;
  /** Epoch milliseconds */
  dateCreated: number;
  /** When it was last renamed or changed, in epoch milliseconds */
  dateModified: number;
}

/** The ID of the "Recently played" search everyone starts with, so it's the same one on every device */
export const RECENTLY_PLAYED_ID = '00000000000000000000000000000001';
/** The longest name and text, in characters, which the account's copy allows */
export const MAX_SAVED_NAME_LENGTH = 100;
const MAX_SAVED_QUERY_LENGTH = 500;
/** The most saved searches one user can have */
export const MAX_SAVED_SEARCHES = 200;

/** The search everyone starts with */
export const recentlyPlayed = (): SavedSearch => ({ id: RECENTLY_PLAYED_ID, name: null, query: '', kinds: [], tags: [], recent: 'played', dateCreated: 0, dateModified: 0 });

/** `name` as it's stored: on one line, without spaces around it and not too long; empty if there's nothing left */
export function cleanName(name: string): string {
  const line = name.trim().replace(/\s+/g, ' ');
  if (line.length <= MAX_SAVED_NAME_LENGTH) return line;
  const cut = line.slice(0, MAX_SAVED_NAME_LENGTH);
  // half of an emoji isn't text
  return cut.replace(/[\ud800-\udbff]$/, '').trim();
}

/** What a saved search looks for */
export function definitionOf({ query, kinds, recent, tags }: SavedSearch): SearchDefinition {
  const known = SEARCH_KINDS.filter((k) => kinds.includes(k));
  return { query, recent, tags, kinds: known.length ? known : usualKinds({ recent, tags }) };
}

/** What's stored of `definition` */
function stored(definition: SearchDefinition): Pick<SavedSearch, 'query' | 'kinds' | 'tags' | 'recent'> {
  const { query, kinds, tags, recent } = definition;
  const everyKind = isLocal(definition) && kinds.length === SEARCH_KINDS.length;
  return { query: query.trim().slice(0, MAX_SAVED_QUERY_LENGTH), kinds: everyKind ? [] : SEARCH_KINDS.filter((k) => kinds.includes(k)), tags: [...tags], recent };
}

/** `searches` with `definition` saved as `name`, and the new search; null if there's no name or room for it */
export function saveSearch(searches: readonly SavedSearch[], name: string, definition: SearchDefinition, now = Date.now(), id = newPlaylistId()): [SavedSearch[], SavedSearch] | null {
  const clean = cleanName(name);
  if (!clean || searches.length >= MAX_SAVED_SEARCHES) return null;
  const search: SavedSearch = { id, name: clean, ...stored(definition), dateCreated: now, dateModified: now };
  return [[...searches, search], search];
}

/** `searches` with the one with `id` looking for `definition` from now on */
export const updateSearch = (searches: readonly SavedSearch[], id: string, definition: SearchDefinition, now = Date.now()): SavedSearch[] =>
  searches.map((s) => (s.id === id ? { ...s, ...stored(definition), dateModified: now } : s));

/** `searches` with the one with `id` renamed; unchanged for an empty name */
export function renameSearch(searches: readonly SavedSearch[], id: string, name: string, now = Date.now()): SavedSearch[] {
  const clean = cleanName(name);
  return searches.map((s) => (s.id === id && clean ? { ...s, name: clean, dateModified: now } : s));
}

/** `searches` with a deleted one back. Its ID is new, as the account may already have the old one as deleted, which would delete it again. */
export const restoreSearch = (searches: readonly SavedSearch[], search: SavedSearch, now = Date.now(), id = newPlaylistId()): SavedSearch[] => [...searches, { ...search, id, dateModified: now }];

/** `searches` with those for a tag that became another one, by `ids`, looking for that one instead */
export function replaceTags(searches: SavedSearch[], ids: Record<string, string>): SavedSearch[] {
  if (!searches.some((s) => s.tags.some((id) => ids[id] !== undefined))) return searches;
  return searches.map((s) => (s.tags.some((id) => ids[id] !== undefined) ? { ...s, tags: [...new Set(s.tags.map((id) => ids[id] ?? id))] } : s));
}

/** What a saved search is called */
export const searchName = ({ name }: Pick<SavedSearch, 'name'>): string => name ?? 'Recently played';

/** What a search looks for in a few words, like "oasis · Chords"; empty for nothing. `allTags` are the user's, for their names. */
export function describeSearch({ query, recent, kinds, tags }: { query: string; recent: Recent | null; kinds: readonly string[]; tags: readonly string[] }, allTags: readonly SongTag[]): string {
  const songs = recent === 'opened' ? 'Opened songs' : recent === 'played' ? 'Played songs' : '';
  return [query.trim(), songs, ...tagNames(allTags, tags), ...SEARCH_KINDS.filter((k) => kinds.includes(k))].filter(Boolean).join(' · ');
}

const recentOf = (value: unknown): Recent | null => RECENTS.find((r) => r === value) ?? null;
const textsOf = (value: unknown): string[] => (Array.isArray(value) ? value : []).filter((v): v is string => typeof v === 'string');

/** The stored saved searches, without any that can't be read; "Recently played" if none were ever stored */
export function parseSavedSearches(value: unknown): SavedSearch[] {
  if (!Array.isArray(value)) return [recentlyPlayed()];
  return value.filter(isObject).flatMap((s): SavedSearch[] => {
    if (typeof s.id !== 'string') return [];
    return [
      {
        id: s.id,
        name: typeof s.name === 'string' ? s.name : null,
        query: typeof s.query === 'string' ? s.query : '',
        kinds: textsOf(s.kinds),
        tags: textsOf(s.tags),
        recent: recentOf(s.recent),
        dateCreated: Number(s.dateCreated) || 0,
        dateModified: Number(s.dateModified) || 0,
      },
    ];
  });
}

/** A saved search in a backup file (`BACKUP_FORMAT.md`) */
export interface FileSavedSearch {
  /** Left out for a "Recently played" that was changed but not renamed */
  name?: string;
  query: string;
  kinds: string[];
  /** The names of the tags, as their IDs aren't in the file */
  tags: string[];
  recent?: Recent;
}

/** What makes two saved searches the same to the user */
const contentsOf = (s: Pick<SavedSearch, 'name' | 'query' | 'kinds' | 'tags' | 'recent'>) => JSON.stringify([s.name, s.query, [...s.kinds].sort(), idKey(s.tags), s.recent]);

/** The saved searches for a backup file, except a "Recently played" that's as it was at first, which everyone has */
export function toFileSearches(searches: readonly SavedSearch[], allTags: readonly SongTag[]): FileSavedSearch[] {
  const untouched = contentsOf(recentlyPlayed());
  return searches
    .filter((s) => contentsOf(s) !== untouched)
    .map(({ name, query, kinds, tags, recent }) => ({ ...(name !== null && { name }), query, kinds, tags: tagNames(allTags, tags), ...(recent && { recent }) }));
}

/** `searches` with a backup file's that the user doesn't have yet, except those with nothing to look for. The file's tags must be in `allTags` already. */
export function importSearches(searches: readonly SavedSearch[], file: unknown, allTags: readonly SongTag[], now = Date.now(), makeId = newPlaylistId): SavedSearch[] {
  const result = [...searches];
  const known = new Set(result.map(contentsOf));
  for (const s of (Array.isArray(file) ? file : []).filter(isObject)) {
    if (result.length >= MAX_SAVED_SEARCHES) break;
    const search: SavedSearch = {
      id: makeId(),
      name: (typeof s.name === 'string' && cleanName(s.name)) || null,
      query: typeof s.query === 'string' ? s.query.trim().slice(0, MAX_SAVED_QUERY_LENGTH) : '',
      kinds: SEARCH_KINDS.filter((k) => textsOf(s.kinds).includes(k)),
      tags: textsOf(s.tags).flatMap((name) => findTag(allTags, name)?.id ?? []),
      recent: recentOf(s.recent),
      dateCreated: now,
      dateModified: now,
    };
    // without a name it would show as "Recently played", which only a search of the history is
    if ((!search.query && !isLocal(search)) || (search.name === null && !search.recent) || known.has(contentsOf(search))) continue;
    known.add(contentsOf(search));
    result.push(search);
  }
  return result;
}

/** A song found in the history, by the version opened or played last */
export interface FoundSong {
  tabId: string;
  song: NonNullable<PlayedTab['song']>;
  /** When it was last opened or played, whichever was searched for, in ms since the epoch */
  at: number;
}

/**
 * The songs of `history` that a search with `recent` finds, the last first and each once. `saved` has the tabs saved in this browser by ID,
 * which lyrics and private tabs are found in; private ones that aren't saved are left out. `allTags` are the user's.
 */
export function searchHistory(history: readonly PlayedTab[], { query, kinds, recent, tags }: SearchDefinition, saved: ReadonlyMap<string, Tab>, allTags: readonly SongTag[]): FoundSong[] {
  const tagged = tabsWithTags(allTags, tags);
  const played = history
    .filter((p) => !tagged || tagged.has(p.tabId))
    .flatMap((p) => {
      const tab = saved.get(p.tabId);
      const song = p.song ?? tab;
      const at = recent === 'played' ? p.playedAt : p.openedAt;
      return song && at !== null ? [{ tabId: p.tabId, song, at, content: tab?.content }] : [];
    })
    .sort((a, b) => b.at - a.at);
  const everyKind = kinds.length === SEARCH_KINDS.length;
  const ofKinds = everyKind ? played : played.filter((p) => kinds.some((k) => k === kindOf(p.song)));
  const songs = new Set<string>();
  return findByText(ofKinds, query, ({ song, content }) => ({ songName: song.songName, artistName: song.artistName, content }))
    .filter(({ tabId, song }) => {
      // two versions of a song are one song to someone looking for what they played
      const key = song.songId && song.songId !== '0' ? song.songId : `tab:${tabId}`;
      return !songs.has(key) && songs.add(key);
    })
    .map(({ tabId, song, at }) => ({ tabId, song, at }));
}
