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

/** Everything a search looks for */
export interface SearchDefinition {
  /** What was typed, with the syntax of `searchText.ts`; may be empty */
  query: string;
  kinds: readonly SearchKind[];
  /** Only find tabs that were opened or played in this browser; null for any */
  recent: Recent | null;
}

/** Whether only this browser's songs are searched, so nothing is sent and it works offline */
export const isLocal = ({ recent }: Pick<SearchDefinition, 'recent'>): boolean => recent !== null;

/** Whether there's nothing to look for */
export const isEmptySearch = (definition: SearchDefinition): boolean => !definition.query.trim() && !isLocal(definition);

/** The kinds a search has until others are picked: all of them among the user's own songs, and chords otherwise */
export const usualKinds = (recent: Recent | null): readonly SearchKind[] => (recent ? SEARCH_KINDS : DEFAULT_KINDS);

/** `definition` for `recent` songs. Its kinds start over when that changes where it searches. */
export const withRecent = (definition: SearchDefinition, recent: Recent | null): SearchDefinition => ({
  ...definition,
  recent,
  kinds: (recent === null) === (definition.recent === null) ? definition.kinds : usualKinds(recent),
});

const kindKey = (kinds: readonly SearchKind[]) => SEARCH_KINDS.filter((k) => kinds.includes(k)).join();

/** Whether two searches look for the same */
export const sameSearch = (a: SearchDefinition, b: SearchDefinition): boolean => a.query.trim() === b.query.trim() && a.recent === b.recent && kindKey(a.kinds) === kindKey(b.kinds);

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
export function definitionOf({ query, kinds, recent }: SavedSearch): SearchDefinition {
  const known = SEARCH_KINDS.filter((k) => kinds.includes(k));
  return { query, recent, kinds: known.length ? known : usualKinds(recent) };
}

/** What's stored of `definition` */
function stored({ query, kinds, recent }: SearchDefinition): Pick<SavedSearch, 'query' | 'kinds' | 'recent'> {
  const everyKind = recent !== null && kinds.length === SEARCH_KINDS.length;
  return { query: query.trim().slice(0, MAX_SAVED_QUERY_LENGTH), kinds: everyKind ? [] : SEARCH_KINDS.filter((k) => kinds.includes(k)), recent };
}

/** `searches` with `definition` saved as `name`, and the new search; null if there's no name or room for it */
export function saveSearch(searches: readonly SavedSearch[], name: string, definition: SearchDefinition, now = Date.now(), id = newPlaylistId()): [SavedSearch[], SavedSearch] | null {
  const clean = cleanName(name);
  if (!clean || searches.length >= MAX_SAVED_SEARCHES) return null;
  const search: SavedSearch = { id, name: clean, tags: [], ...stored(definition), dateCreated: now, dateModified: now };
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

/** What a saved search is called */
export const searchName = ({ name }: Pick<SavedSearch, 'name'>): string => name ?? 'Recently played';

/** What a search looks for in a few words, like "oasis · Chords"; empty for nothing */
export function describeSearch({ query, recent, kinds }: { query: string; recent: Recent | null; kinds: readonly string[] }): string {
  const songs = recent === 'opened' ? 'Opened songs' : recent === 'played' ? 'Played songs' : '';
  return [query.trim(), songs, ...SEARCH_KINDS.filter((k) => kinds.includes(k))].filter(Boolean).join(' · ');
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
const contentsOf = (s: Pick<SavedSearch, 'name' | 'query' | 'kinds' | 'recent'>) => JSON.stringify([s.name, s.query, [...s.kinds].sort(), s.recent]);

/** The saved searches for a backup file, except a "Recently played" that's as it was at first, which everyone has */
export function toFileSearches(searches: readonly SavedSearch[]): FileSavedSearch[] {
  const untouched = contentsOf(recentlyPlayed());
  return searches
    .filter((s) => contentsOf(s) !== untouched)
    .map(({ name, query, kinds, recent }) => ({ ...(name !== null && { name }), query, kinds, tags: [], ...(recent && { recent }) }));
}

/** `searches` with a backup file's that the user doesn't have yet, except those with nothing to look for */
export function importSearches(searches: readonly SavedSearch[], file: unknown, now = Date.now(), makeId = newPlaylistId): SavedSearch[] {
  const result = [...searches];
  const known = new Set(result.map(contentsOf));
  for (const s of (Array.isArray(file) ? file : []).filter(isObject)) {
    if (result.length >= MAX_SAVED_SEARCHES) break;
    const search: SavedSearch = {
      id: makeId(),
      name: (typeof s.name === 'string' && cleanName(s.name)) || null,
      query: typeof s.query === 'string' ? s.query.trim().slice(0, MAX_SAVED_QUERY_LENGTH) : '',
      kinds: SEARCH_KINDS.filter((k) => textsOf(s.kinds).includes(k)),
      tags: [],
      recent: recentOf(s.recent),
      dateCreated: now,
      dateModified: now,
    };
    // without a name it would show as "Recently played", which only a search of the history is
    if ((!search.query && !search.recent) || (search.name === null && !search.recent) || known.has(contentsOf(search))) continue;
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
 * which lyrics and private tabs are found in; private ones that aren't saved are left out.
 */
export function searchHistory(history: readonly PlayedTab[], { query, kinds, recent }: SearchDefinition, saved: ReadonlyMap<string, Tab>): FoundSong[] {
  const played = history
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
