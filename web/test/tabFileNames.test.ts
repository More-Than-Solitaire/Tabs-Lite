import { describe, expect, it } from 'vitest';
import { compareNames, isTabFile, songsNamedBy, unusedName } from '../src/model/tabFileNames';

// Ported from the import cases of the app's TabFileNamesTest; the site doesn't export playlists' tabs as files.

describe('isTabFile', () => {
  it('knows tab files by their extension', () => {
    for (const name of ['Creep.txt', 'Creep.CHO', 'Creep.pro', 'a.b.crd', 'Creep.chordpro', 'Creep.tab']) expect(isTabFile(name), name).toBe(true);
    for (const name of ['Creep.pdf', 'Creep.gp5', 'Creep.song', 'Creep', '.txt', '.hidden.cho', '']) expect(isTabFile(name), name).toBe(false);
  });
});

describe('songsNamedBy', () => {
  it('takes a name with a separator as the song or the artist first', () => {
    const expected = [
      { title: 'Creep', artist: 'Radiohead' },
      { title: 'Radiohead', artist: 'Creep' },
    ];
    for (const name of ['Creep - Radiohead.txt', '03 - Creep - Radiohead.cho', '3. Creep – Radiohead.txt', 'Creep_-_Radiohead.txt']) {
      expect(songsNamedBy(name), name).toEqual(expected);
    }
  });

  it('takes a name without a separator as the song', () => {
    expect(songsNamedBy('99 Luftballons.txt')).toEqual([{ title: '99 Luftballons', artist: null }]);
    expect(songsNamedBy('Ob-La-Di.txt')).toEqual([{ title: 'Ob-La-Di', artist: null }]);
    expect(songsNamedBy(' .txt')).toEqual([]);
  });

  it('reads a name the app exported as the same song', () => {
    expect(songsNamedBy('07 - Creep - Radiohead.txt')[0]).toEqual({ title: 'Creep', artist: 'Radiohead' });
  });

  it('keeps any more separators in the second part', () => {
    expect(songsNamedBy('Creep - Live - 1994.txt')[0]).toEqual({ title: 'Creep', artist: 'Live - 1994' });
  });
});

describe('unusedName', () => {
  it('gives a taken name the next free number', () => {
    expect(unusedName('Gig', ['Other'])).toBe('Gig');
    expect(unusedName('Gig', ['gig', 'Gig (2)'])).toBe('Gig (3)');
  });
});

describe('compareNames', () => {
  it('sorts names as people do', () => {
    expect(['beck', '10 c', 'Abba', '2 b', '1 a'].sort(compareNames)).toEqual(['1 a', '2 b', '10 c', 'Abba', 'beck']);
  });
});
