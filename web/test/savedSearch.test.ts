import { describe, expect, it } from 'vitest';
import { matchesSong, searchSaved } from '../src/model/savedSearch';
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
