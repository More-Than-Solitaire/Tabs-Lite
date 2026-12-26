import { describe, expect, it } from 'vitest';
import { emptyFavorites, type Playlist, type PlaylistLibrary } from '../src/model/playlists';
import { matchesSong, searchSaved, suggestSaved } from '../src/model/savedSearch';
import { SEARCH_KINDS } from '../src/model/songSearch';
import { withDefaults } from '../src/model/tab';

const song = (songName: string, artistName = 'Someone', more = {}) => withDefaults({ id: songName, songName, artistName, type: 'Chords', ...more });

describe('matchesSong', () => {
  it('finds words of the song and the artist in any order', () => {
    const tab = song("Don't Look Back in Anger", 'Oasis');
    expect(matchesSong('oasis dont look', tab)).toBe(true);
    expect(matchesSong('ANG', tab)).toBe(true);
    expect(matchesSong('nger', tab)).toBe(false);
    expect(matchesSong('oasis wonderwall', tab)).toBe(false);
  });
  it('ignores accents either way', () => {
    expect(matchesSong('beyonce', song('Halo', 'Beyoncé'))).toBe(true);
    expect(matchesSong('Beyoncé', song('Halo', 'Beyonce'))).toBe(true);
  });
  it('matches everything without a query', () => expect(matchesSong(' ', song('Halo'))).toBe(true));
});

describe('searchSaved', () => {
  it('lists the songs that start with the query first', () => {
    const tabs = [song('Big Yellow Taxi'), song('Yellow Submarine'), song('Yellow'), song('Creep')];
    expect(searchSaved(tabs, 'yellow', ['Chords']).map((t) => t.songName)).toEqual(['Yellow', 'Yellow Submarine', 'Big Yellow Taxi']);
  });
  it('keeps to the kinds chosen, however the tab was stored', () => {
    const tabs = [
      song('A1'),
      song('A2', 'x', { type: 'Tabs' }),
      song('A3', 'x', { type: 'Ukulele Chords' }),
      song('A4', 'x', { type: 'Tabs', instrument: 'bass' }),
      song('A5', 'x', { type: 'Drum Tabs' }),
    ];
    const found = SEARCH_KINDS.map((kind) => searchSaved(tabs, 'a', [kind]).map((t) => t.songName));
    expect(found).toEqual([['A1'], ['A2'], ['A3'], ['A4'], ['A5']]);
  });
  it('finds nothing for a blank query', () => expect(searchSaved([song('Yellow')], '  ', ['Chords'])).toEqual([]));
});

describe('suggestSaved', () => {
  const list = (id: string, dateCreated: number, ...tabIds: string[]): Playlist => ({
    ...emptyFavorites(),
    id,
    dateCreated,
    entries: tabIds.map((tabId) => ({ tabId, transpose: 0, dateAdded: 0 })),
  });
  const library = (favorites: string[], ...playlists: Playlist[]): PlaylistLibrary => ({ favorites: list('favorites', 0, ...favorites), playlists });
  const ids = (tabs: ReturnType<typeof song>[], query: string, lib: PlaylistLibrary) => suggestSaved(tabs, query, lib).map((s) => s.tab.id);

  it('puts playlists before Favorites, and those before other saved songs by votes', () => {
    const tabs = [song('Sun A', 'x', { votes: 5 }), song('Sun B', 'x', { votes: 9 }), song('Sun C'), song('Sun D'), song('Moon')];
    expect(ids(tabs, 'sun', library(['Sun C'], list('p', 1, 'Sun D')))).toEqual(['Sun D', 'Sun C', 'Sun B', 'Sun A']);
  });
  it('opens a song in the newest playlist it is in, or else in Favorites', () => {
    const lib = library(['Sun', 'Sea'], list('old', 1, 'Sun'), list('new', 2, 'Moon', 'Sun'));
    const place = (query: string) => suggestSaved([song('Sun'), song('Sea'), song('Rain')], query, lib)[0].place;
    expect(place('sun')).toEqual({ playlistId: 'new', index: 1 });
    expect(place('sea')).toEqual({ playlistId: 'favorites', index: 1 });
    expect(place('rain')).toBeNull();
  });
  it('lists a song once, as the version that is in a list', () => {
    const tabs = [song('v1', 'x', { songName: 'Sun', songId: 's', votes: 99 }), song('v2', 'x', { songName: 'Sun', songId: 's' })];
    expect(ids(tabs, 'sun', library(['v2']))).toEqual(['v2']);
  });
  it('suggests nothing for a blank query, and at most 4', () => {
    const tabs = [1, 2, 3, 4, 5].map((n) => song(`Sun ${n}`));
    expect(ids(tabs, ' ', library([]))).toEqual([]);
    expect(ids(tabs, 'sun', library([]))).toHaveLength(4);
  });
});
