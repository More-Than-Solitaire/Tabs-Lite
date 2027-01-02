import { describe, expect, it } from 'vitest';
import type { PlayedTab } from '../src/model/playHistory';
import { songPlays } from '../src/model/playHistory';
import { availableSort, FAVORITES_SORTS, favoritesSorts, playlistSorts, POPULAR_SORTS, sortedIndexes, type SortBy } from '../src/model/sortBy';

// the same cases as the app's HomeSortTest
interface Song {
  tabId: string;
  dateAdded: number;
  songId?: string;
  votes?: number;
}
const song = (tabId: string, dateAdded: number, songId = '0'): Song => ({ tabId, dateAdded, songId });
/** One tab's plays */
const played = (tabId: string, songId: string | null, lastAt: number, count = 1): PlayedTab => ({
  tabId,
  song: songId ? { songId, songName: '', artistName: '', type: '', instrument: '' } : null,
  openedAt: lastAt,
  playedAt: lastAt,
  visitAt: lastAt,
  plays: Array.from({ length: count }, (_, i) => lastAt - i).reverse(),
});
const sort = (sortBy: SortBy, songs: Song[], ...history: PlayedTab[]) =>
  sortedIndexes(songs, sortBy, (s) => ({ id: s.tabId, songName: s.tabId, artistName: s.tabId, songId: s.songId, votes: s.votes }), songPlays(history, 0)).map((i) => songs[i].tabId);

describe('sorting songs', () => {
  it('goes by name and artist ignoring case', () => {
    const songs = ['Zeppelin', 'acoustic', 'Blues'].map((name) => song(name, 0));
    for (const sortBy of ['songName', 'artistName'] as const) expect(sort(sortBy, songs)).toEqual(['acoustic', 'Blues', 'Zeppelin']);
  });

  it('puts the last added and the most popular first, and keeps the playlist order', () => {
    const songs = [{ ...song('a', 1), votes: 5 }, song('b', 3), { ...song('c', 2), votes: 50 }];
    expect(sort('dateAdded', songs)).toEqual(['b', 'c', 'a']);
    expect(sort('popularity', songs)).toEqual(['c', 'a', 'b']);
    expect(sort('playlistOrder', songs)).toEqual(['a', 'b', 'c']);
  });

  it('keeps songs that are not known yet', () => {
    expect(sortedIndexes([song('a', 1), song('b', 2)], 'songName', () => undefined)).toEqual([0, 1]);
  });

  it('puts the song played longest ago first', () => {
    const songs = [song('new', 1), song('old', 3), song('middle', 2)];
    expect(sort('notPlayedRecently', songs, played('new', null, 300), played('old', null, 100), played('middle', null, 200))).toEqual(['old', 'middle', 'new']);
  });

  it('counts a song with no recorded play from when it was added', () => {
    const songs = [song('just added', 400), song('played', 1), song('added long ago', 50)];
    expect(sort('notPlayedRecently', songs, played('played', null, 100))).toEqual(['added long ago', 'played', 'just added']);
  });

  it('gives ties to the song added first', () => {
    const songs = [song('later', 60), song('no play', 100), song('earlier', 50)];
    expect(sort('notPlayedRecently', songs, played('later', null, 100), played('earlier', null, 100))).toEqual(['earlier', 'later', 'no play']);
  });

  it('counts playing any version of a song', () => {
    const songs = [song('chords', 1, '7'), song('other', 2, '8'), song('unknown', 3)];
    expect(sort('notPlayedRecently', songs, played('ukulele', '7', 500), played('chords', '7', 100), played('another unknown', '0', 600))).toEqual(['other', 'unknown', 'chords']);
  });

  it('puts the song played the most times first', () => {
    const songs = [song('none', 900), song('once', 1), song('often', 2)];
    expect(sort('mostPlayed', songs, played('once', null, 800), played('often', null, 100, 3))).toEqual(['often', 'once', 'none']);
  });

  it('sorts songs played as often by the last play, and those never played by the newest', () => {
    const songs = [song('added first', 1), song('played before', 4), song('added last', 3), song('played last', 2)];
    expect(sort('mostPlayed', songs, played('played before', null, 100, 2), played('played last', null, 200, 2))).toEqual(['played last', 'played before', 'added last', 'added first']);
  });

  it('counts the plays of every version of a song together', () => {
    const songs = [song('other', 1, '8'), song('chords', 2, '7')];
    expect(sort('mostPlayed', songs, played('other', '8', 300, 3), played('chords', '7', 100, 2), played('ukulele', '7', 200, 2))).toEqual(['chords', 'other']);
  });
});

describe('the orders to pick', () => {
  it('has the ones by plays only with a history, and never for Popular', () => {
    for (const sortBy of ['notPlayedRecently', 'mostPlayed'] as const) {
      expect(POPULAR_SORTS).not.toContain(sortBy);
      expect(favoritesSorts(false)).not.toContain(sortBy);
    }
    expect(favoritesSorts(true)).toEqual([...FAVORITES_SORTS]);
  });

  it('has a playlist’s own order first', () => {
    expect(playlistSorts(true)).toEqual(['playlistOrder', ...FAVORITES_SORTS]);
  });

  it('falls back to the default without a history', () => {
    expect(availableSort('mostPlayed', favoritesSorts(false))).toBe('dateAdded');
    expect(availableSort('mostPlayed', favoritesSorts(true))).toBe('mostPlayed');
  });
});
