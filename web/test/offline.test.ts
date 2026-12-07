import { describe, expect, it } from 'vitest';
import { libraryTabIds, missingTabIds, needsRefresh, REFRESH_AFTER_MS, tabsToEvict } from '../src/model/offline';
import { emptyLibrary, type Playlist } from '../src/model/playlists';

const playlist = (id: string, tabIds: string[]): Playlist => ({
  id,
  title: id,
  description: '',
  dateCreated: 0,
  dateModified: 0,
  entries: tabIds.map((tabId) => ({ tabId, transpose: 0, dateAdded: 0 })),
});

describe('libraryTabIds', () => {
  it('collects favorites and playlist tabs once each', () => {
    const library = { favorites: playlist('favorites', ['a', 'b']), playlists: [playlist('p1', ['b', 'c']), playlist('p2', ['a', 'd'])] };
    expect(libraryTabIds(library)).toEqual(['a', 'b', 'c', 'd']);
  });

  it('is empty for an empty library', () => {
    expect(libraryTabIds(emptyLibrary())).toEqual([]);
  });
});

describe('missingTabIds', () => {
  it('keeps library order and skips saved tabs', () => {
    expect(missingTabIds(['c', 'a', 'b'], ['a'])).toEqual(['c', 'b']);
  });
});

describe('tabsToEvict', () => {
  it('drops the least recently used tabs outside the library', () => {
    const saved = [
      { id: 'old', usedAt: 1 },
      { id: 'lib', usedAt: 0 },
      { id: 'new', usedAt: 3 },
      { id: 'mid', usedAt: 2 },
    ];
    expect(tabsToEvict(saved, ['lib'], 2)).toEqual(['old']);
  });

  it('never evicts library tabs', () => {
    const saved = [
      { id: 'a', usedAt: 0 },
      { id: 'b', usedAt: 0 },
    ];
    expect(tabsToEvict(saved, ['a', 'b'], 0)).toEqual([]);
  });

  it('keeps everything under the limit', () => {
    expect(tabsToEvict([{ id: 'a', usedAt: 0 }], [], 1)).toEqual([]);
  });
});

describe('needsRefresh', () => {
  it('refreshes tabs saved more than a week ago', () => {
    expect(needsRefresh(0, REFRESH_AFTER_MS + 1)).toBe(true);
    expect(needsRefresh(0, REFRESH_AFTER_MS)).toBe(false);
  });
});
