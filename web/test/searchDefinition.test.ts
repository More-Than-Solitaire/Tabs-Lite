import { describe, expect, it, vi } from 'vitest';
import type { PlayedTab } from '../src/model/playHistory';
import {
  cleanName,
  definitionOf,
  describeSearch,
  importSearches,
  MAX_SAVED_SEARCHES,
  parseSavedSearches,
  recentlyPlayed,
  RECENTLY_PLAYED_ID,
  renameSearch,
  restoreSearch,
  sameSearch,
  saveSearch,
  searchHistory,
  toFileSearches,
  updateSearch,
  replaceTags,
  tabsWithTags,
  withFilters,
  withKnownTags,
  type SearchDefinition,
} from '../src/model/searchDefinition';
import type { SongTag } from '../src/model/tags';
import { SEARCH_KINDS } from '../src/model/songSearch';
import { savedSearchUrl, searchDefinition, searchUrl } from '../src/views/routes';

// it needs a browser's history
vi.mock('../src/router', () => ({}));

const oasis: SearchDefinition = { query: 'oasis', kinds: ['Chords'], recent: null, tags: [] };
const played: SearchDefinition = { query: '', kinds: SEARCH_KINDS, recent: 'played', tags: [] };
/** The user's tags: tabs 1 and 2 are for the campfire, 2 and 3 for a set list */
const tag = (id: string, name: string, ...tabIds: string[]): SongTag => ({ id, name, color: '#0090FF', dateCreated: 0, entries: tabIds.map((tabId) => ({ tabId, dateAdded: 0 })) });
const tags = [tag('t2', 'Set list', '2', '3'), tag('t1', 'Campfire', '1', '2')];

describe('saved searches', () => {
  it('start with Recently played, until something is stored', () => {
    expect(parseSavedSearches(undefined).map((s) => [s.id, s.name, s.recent])).toEqual([[RECENTLY_PLAYED_ID, null, 'played']]);
    expect(parseSavedSearches([])).toEqual([]);
  });

  it('are saved, changed and renamed', () => {
    const [searches, search] = saveSearch([recentlyPlayed()], '  My  Oasis ', oasis, 1)!;
    expect(search.name).toBe('My Oasis');
    expect(definitionOf(search)).toEqual(oasis);
    const changed = updateSearch(searches, search.id, { ...oasis, kinds: ['Bass'] }, 2);
    expect(definitionOf(changed[1]).kinds).toEqual(['Bass']);
    expect(changed[0]).toEqual(searches[0]);
    expect(renameSearch(changed, search.id, 'Britpop', 3)[1]).toMatchObject({ name: 'Britpop', dateModified: 3 });
    expect(renameSearch(changed, search.id, '  ', 3)).toEqual(changed);
  });

  it('need a name and room', () => {
    expect(saveSearch([], '  ', oasis)).toBeNull();
    expect(saveSearch(Array.from({ length: MAX_SAVED_SEARCHES }, recentlyPlayed), 'One more', oasis)).toBeNull();
  });

  it('come back with another ID, as the account may have the old one as deleted', () => {
    const [restored] = restoreSearch([], recentlyPlayed(), 5);
    expect(restored.id).not.toBe(RECENTLY_PLAYED_ID);
    expect(restored).toMatchObject({ name: null, recent: 'played' });
  });

  it('have names of one line that are not too long', () => {
    expect(cleanName(' a\n b ')).toBe('a b');
    expect(cleanName('x'.repeat(99) + '😀')).toBe('x'.repeat(99));
  });

  it('are described by what they look for', () => {
    expect(describeSearch({ query: ' oasis ', recent: 'played', kinds: ['Bass', 'Chords'], tags: ['t2', 'gone', 't1'] }, tags)).toBe('oasis · Played songs · Campfire · Set list · Chords · Bass');
    expect(describeSearch(recentlyPlayed(), [])).toBe('Played songs');
  });

  it('look for the tag another one was merged into, once', () => {
    const [searches] = saveSearch([recentlyPlayed()], 'Both', { ...played, tags: ['t1', 't2'] })!;
    expect(replaceTags(searches, { t1: 't2' }).map((s) => s.tags)).toEqual([[], ['t2']]);
    expect(replaceTags(searches, { other: 't2' })).toBe(searches);
  });

  it('look for every kind among recent songs until some are picked', () => {
    const [, search] = saveSearch([], 'Lately', played)!;
    expect(search.kinds).toEqual([]);
    expect(definitionOf(search).kinds).toEqual(SEARCH_KINDS);
  });
});

describe('what a search looks for', () => {
  it('starts with the usual kinds again when it changes where it searches', () => {
    expect(withFilters(oasis, { recent: 'played' }).kinds).toEqual(SEARCH_KINDS);
    expect(withFilters({ ...played, kinds: ['Bass'] }, { recent: 'opened' }).kinds).toEqual(['Bass']);
    expect(withFilters(played, { recent: null }).kinds).toEqual(['Chords']);
    expect(withFilters(oasis, { tags: ['t1'] }).kinds).toEqual(SEARCH_KINDS);
    expect(withFilters({ ...played, tags: ['t1'] }, { recent: null }).kinds).toEqual(SEARCH_KINDS);
  });

  it('leaves out tags that were deleted', () => {
    expect(withKnownTags({ ...played, tags: ['t1', 'gone'] }, tags).tags).toEqual(['t1']);
    expect(withKnownTags({ ...oasis, kinds: SEARCH_KINDS, tags: ['gone'] }, tags)).toEqual(oasis);
  });

  it('finds the tabs that have every tag', () => {
    expect([...tabsWithTags(tags, ['t1', 't2'])!]).toEqual(['2']);
    expect(tabsWithTags(tags, [])).toBeNull();
    expect(tabsWithTags(tags, ['gone'])).toEqual(new Set());
  });

  it('is the same whatever order the kinds are in', () => {
    expect(sameSearch({ ...oasis, kinds: ['Bass', 'Chords'] }, { ...oasis, query: 'oasis ', kinds: ['Chords', 'Bass'] })).toBe(true);
    expect(sameSearch(oasis, { ...oasis, recent: 'opened' })).toBe(false);
    expect(sameSearch({ ...oasis, tags: ['t1', 't2'] }, { ...oasis, tags: ['t2', 't1'] })).toBe(true);
    expect(sameSearch(oasis, { ...oasis, tags: ['t1'] })).toBe(false);
  });

  it('is read from the URL as it was written', () => {
    const read = (url: string) => searchDefinition(new URL(url, 'https://tabslite.com'));
    for (const d of [oasis, played, { ...played, query: 'a & b', kinds: ['Chords'] as const }, { ...oasis, kinds: SEARCH_KINDS }, { ...played, recent: null, tags: ['t1', 't2'] }]) expect(read(searchUrl(d))).toEqual(d);
    expect(searchUrl(oasis)).toBe('/search?q=oasis');
    expect(searchUrl(played)).toBe('/search?q=&recent=played');
    expect(read(savedSearchUrl('abc'))).toBeNull();
    expect(read(savedSearchUrl('abc', { ...oasis, query: '' }))).toEqual({ ...oasis, query: '' });
  });
});

describe('searching the play history', () => {
  const entry = (tabId: string, songName: string, at: number, more: Partial<PlayedTab> = {}, type = 'Chords', songId = songName): PlayedTab => ({
    tabId,
    song: { songId, songName, artistName: 'Oasis', type, instrument: '' },
    openedAt: at,
    playedAt: at,
    visitAt: at,
    plays: [at],
    ...more,
  });
  const names = (history: PlayedTab[], d: SearchDefinition, saved = new Map()) => searchHistory(history, d, saved, tags).map((f) => f.song.songName);
  const history = [entry('1', 'Wonderwall', 1), entry('2', 'Supersonic', 3, {}, 'Tabs'), entry('3', 'Creep', 4, { playedAt: null })];

  it('finds the last played first, without the ones only opened', () => {
    expect(names(history, played)).toEqual(['Supersonic', 'Wonderwall']);
    expect(names(history, { ...played, recent: 'opened' })).toEqual(['Creep', 'Supersonic', 'Wonderwall']);
  });

  it('combines with text and kinds', () => {
    expect(names(history, { ...played, query: 'wonder' })).toEqual(['Wonderwall']);
    expect(names(history, { ...played, kinds: ['Tabs'] })).toEqual(['Supersonic']);
  });

  it('combines with tags', () => {
    expect(names(history, { ...played, tags: ['t1'] })).toEqual(['Supersonic', 'Wonderwall']);
    expect(names(history, { ...played, tags: ['t1', 't2'] })).toEqual(['Supersonic']);
  });

  it('lists a song once, with the version played last', () => {
    expect(searchHistory([entry('1', 'Wonderwall', 1), entry('2', 'Wonderwall', 2)], played, new Map(), []).map((f) => f.tabId)).toEqual(['2']);
    expect(searchHistory([entry('1', 'A', 1, {}, 'Chords', '0'), entry('2', 'B', 2, {}, 'Chords', '0')], played, new Map(), [])).toHaveLength(2);
  });

  it('leaves out private tabs that are no longer saved here', () => {
    const secret = entry('p', '', 5, { song: null });
    expect(searchHistory([secret], played, new Map(), [])).toEqual([]);
    const saved = new Map([['p', { ...entry('p', 'Mine', 5).song!, content: 'some words' }]]) as never;
    expect(names([secret], { ...played, query: 'lyrics:words' }, saved)).toEqual(['Mine']);
  });
});

describe('saved searches in a backup file', () => {
  it('are read as they were written, without a Recently played nobody changed', () => {
    const [searches] = saveSearch([recentlyPlayed()], 'My Oasis', { ...oasis, recent: 'opened', tags: ['t1', 'gone'] }, 1)!;
    const file = JSON.parse(JSON.stringify(toFileSearches(searches, tags)));
    expect(file).toEqual([{ name: 'My Oasis', query: 'oasis', kinds: ['Chords'], tags: ['Campfire'], recent: 'opened' }]);
    const imported = importSearches([recentlyPlayed()], file, [tag('other', 'campfire')]);
    expect(imported).toHaveLength(2);
    expect(imported[1]).toMatchObject({ name: 'My Oasis', query: 'oasis', kinds: ['Chords'], tags: ['other'], recent: 'opened' });
    expect(importSearches(imported, file, [tag('other', 'campfire')])).toEqual(imported);
  });

  it('leave out ones with nothing to look for, and files without any', () => {
    expect(importSearches([], [{ name: 'Empty' }, { query: 'no name' }, { name: 'No such tag', tags: ['Campfire'] }, 'x'], [])).toEqual([]);
    expect(importSearches([], undefined, [])).toEqual([]);
  });
});
