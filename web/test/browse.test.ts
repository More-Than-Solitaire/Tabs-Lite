import { describe, expect, it } from 'vitest';
import { artistsOf, browseKey, letterRanges, takeMerged } from '../src/model/browse';

const name = (s: string) => s;

describe('browse', () => {
  it('splits a letter into upper- and lowercase ranges', () => {
    expect(letterRanges('A')).toEqual([
      { start: 'A', end: 'B' },
      { start: 'a', end: 'b' },
    ]);
    expect(letterRanges('Z')).toEqual([
      { start: 'Z', end: '[' },
      { start: 'z', end: '{' },
    ]);
    expect(letterRanges('#')).toEqual([{ start: '', end: 'A' }]);
  });

  it('upper-cases only the first character of the key', () => {
    expect(browseKey('a-ha')).toBe('A-ha');
    expect(browseKey('ABBA')).toBe('ABBA');
  });

  it('merges two streams, holding back what the other stream has not reached yet', () => {
    const { shown, buffers } = takeMerged(
      [
        { buffer: ['Abba', 'Adele', 'Aerosmith'], done: false },
        { buffer: ['a-ha', 'acdc'], done: false },
      ],
      name,
    );
    // "acdc" (Acdc) is the furthest the lowercase stream has fetched, so Adele and Aerosmith wait
    expect(shown).toEqual(['a-ha', 'Abba', 'acdc']);
    expect(buffers).toEqual([['Adele', 'Aerosmith'], []]);
  });

  it('shows everything once the other stream is done', () => {
    const { shown, buffers } = takeMerged(
      [
        { buffer: ['Adele', 'Aerosmith'], done: false },
        { buffer: [], done: true },
      ],
      name,
    );
    expect(shown).toEqual(['Adele', 'Aerosmith']);
    expect(buffers).toEqual([[], []]);
  });

  it('waits while an open stream has nothing fetched', () => {
    expect(takeMerged([{ buffer: ['Adele'], done: false }, { buffer: [], done: false }], name).shown).toEqual([]);
  });

  it('passes a single stream straight through', () => {
    expect(takeMerged([{ buffer: ['b', 'a'], done: false }], name).shown).toEqual(['b', 'a']);
  });

  it('ranks artists by the votes of their songs', () => {
    const artists = artistsOf([
      { artistId: '1', artistName: 'Oasis', votes: 10 },
      { artistId: '2', artistName: 'Eagles', votes: 15 },
      { artistId: '1', artistName: 'Oasis', votes: 8 },
      { artistId: '', artistName: 'Unknown', votes: 100 },
    ]);
    expect(artists.map((a) => [a.artistName, a.songs, a.votes])).toEqual([
      ['Oasis', 2, 18],
      ['Eagles', 1, 15],
    ]);
  });
});
