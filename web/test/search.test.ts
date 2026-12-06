import { describe, expect, it } from 'vitest';
import {
  filterSuggestions,
  normalizeName,
  queryVariants,
  rankSongs,
  songArtistSplits,
  titleCase,
  type SongHit,
} from '../src/model/search';

describe('titleCase', () => {
  it('capitalizes each word', () => {
    expect(titleCase('dont look back in anger')).toBe('Dont Look Back In Anger');
    expect(titleCase('WONDERWALL')).toBe('Wonderwall');
  });

  it('capitalizes after brackets and hyphens', () => {
    expect(titleCase('hey (live) jay-z')).toBe('Hey (Live) Jay-Z');
  });

  it('handles accented letters', () => {
    expect(titleCase('émile')).toBe('Émile');
  });
});

describe('queryVariants', () => {
  it('returns the typed text, Title Case and Title Case without apostrophes', () => {
    expect(queryVariants("  don't   look ")).toEqual(["don't look", "Don't Look", 'Dont Look']);
  });

  it('drops duplicates', () => {
    expect(queryVariants('Wonderwall')).toEqual(['Wonderwall']);
  });

  it('returns nothing for blank input', () => {
    expect(queryVariants('   ')).toEqual([]);
  });
});

describe('songArtistSplits', () => {
  it('splits into song and artist, longest song first', () => {
    expect(songArtistSplits('wonderwall oasis')).toEqual([{ song: 'Wonderwall', artist: 'Oasis' }]);
    expect(songArtistSplits("don't look back oasis", 2)).toEqual([
      { song: 'Dont Look Back', artist: 'Oasis' },
      { song: 'Dont Look', artist: 'Back Oasis' },
    ]);
  });

  it('reads "<song> by <artist>"', () => {
    expect(songArtistSplits('hotel california by eagles')).toEqual([{ song: 'Hotel California', artist: 'Eagles' }]);
  });

  it('returns nothing for one word', () => {
    expect(songArtistSplits('wonderwall')).toEqual([]);
  });
});

describe('normalizeName', () => {
  it('matches the stored form', () => {
    expect(normalizeName("  I'm   yours ")).toBe('Im Yours');
  });
});

describe('rankSongs', () => {
  const song = (id: string, songName: string, artistName: string, votes: number): SongHit => ({
    id,
    songName,
    artistName,
    votes,
    versions: 1,
  });

  it('puts exact matches first, then sorts by votes, without duplicates', () => {
    const cover = song('2', 'Wonderwall', 'Ryan Adams', 100);
    const original = song('1', 'Wonderwall', 'Oasis', 30000);
    const prefix = song('3', 'Wonderwall Live', 'Oasis', 50000);
    const ranked = rankSongs([prefix, cover, original, cover], 'wonderwall');
    expect(ranked.map((s) => s.id)).toEqual(['1', '2', '3']);
  });

  it('ranks a song + artist match above a song-only match', () => {
    const cover = song('2', 'Wonderwall', 'Ryan Adams', 100);
    const original = song('1', 'Wonderwall', 'Oasis', 30);
    expect(rankSongs([cover, original], 'wonderwall oasis')[0].id).toBe('1');
  });
});

describe('filterSuggestions', () => {
  it('keeps suggestions containing the whole query', () => {
    const all = ['wonderwall', 'wonderful tonight', 'wonderwall oasis', 'wonderwall'];
    expect(filterSuggestions(all, 'Wonderwall')).toEqual(['wonderwall', 'wonderwall oasis']);
  });
});
