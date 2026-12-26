import { describe, expect, it } from 'vitest';
import {
  addRecentSearch,
  highlightMatch,
  normalizeName,
  parseRecentSearches,
  queryVariants,
  rankSongs,
  songArtistSplits,
  stillMatching,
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

describe('highlightMatch', () => {
  it('splits off the typed prefix', () => {
    expect(highlightMatch('wonderwall oasis', 'Wonde')).toEqual([
      { text: 'wonde', match: true },
      { text: 'rwall oasis', match: false },
    ]);
  });

  it('finds the query in the middle', () => {
    expect(highlightMatch('the wonder years', 'wonder')).toEqual([
      { text: 'the ', match: false },
      { text: 'wonder', match: true },
      { text: ' years', match: false },
    ]);
  });

  it('returns the whole suggestion when the query is missing or empty', () => {
    expect(highlightMatch('creep', 'oasis')).toEqual([{ text: 'creep', match: false }]);
    expect(highlightMatch('creep', '  ')).toEqual([{ text: 'creep', match: false }]);
  });
});

describe('addRecentSearch', () => {
  it('puts the query first and drops a duplicate in another case', () => {
    expect(addRecentSearch(['creep', 'Wonderwall'], ' wonderwall ')).toEqual(['wonderwall', 'creep']);
  });

  it('keeps at most five', () => {
    expect(addRecentSearch(['a', 'b', 'c', 'd', 'e'], 'f')).toEqual(['f', 'a', 'b', 'c', 'd']);
  });

  it('ignores an empty query', () => {
    const recent = ['creep'];
    expect(addRecentSearch(recent, '   ')).toBe(recent);
  });
});

describe('parseRecentSearches', () => {
  it('keeps non-empty strings', () => {
    expect(parseRecentSearches(['creep', 3, '', 'creep', 'hallelujah'])).toEqual(['creep', 'hallelujah']);
  });

  it('returns an empty list for anything else', () => {
    expect(parseRecentSearches(null)).toEqual([]);
    expect(parseRecentSearches({ a: 1 })).toEqual([]);
  });
});

describe('stillMatching', () => {
  it('keeps the suggestions that contain what is typed now', () => {
    expect(stillMatching(['Harbor Lights', 'The Quiet Harbor', 'Hard Rain'], ' harb')).toEqual(['Harbor Lights', 'The Quiet Harbor']);
  });
  it('keeps none once the field is empty', () => expect(stillMatching(['Harbor Lights'], ' ')).toEqual([]));
});
