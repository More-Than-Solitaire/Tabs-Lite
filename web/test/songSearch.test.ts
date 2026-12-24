import { describe, expect, it } from 'vitest';
import {
  appendPage,
  apiErrorMessage,
  kindsParam,
  MAX_QUERY_LENGTH,
  MAX_VIEW_BATCH,
  parseKinds,
  parseSearchPage,
  parseSuggestions,
  parseTopSongs,
  searchRequestUrl,
  suggestRequestUrl,
  toggleKind,
  topRequestUrl,
  versionKind,
  ViewQueue,
  viewsRequestBody,
  type SearchSong,
} from '../src/model/songSearch';

/** A `/search` response as the API sends it */
const RESPONSE = {
  songs: [
    {
      song_id: '7567-19556',
      song_name: 'Wonderwall',
      artist_id: '7567-6',
      artist_name: 'Oasis',
      versions: [
        {
          id: '7567-1',
          type: 'Chords',
          part: '',
          version: 1,
          votes: 2500,
          rating: 4.8,
          difficulty: 'novice',
          tonality_name: 'F#m',
          version_description: 'Capo 2',
          verified: true,
          date: 1100000000,
          status: 'approved',
          tab_access_type: 'public',
        },
        { id: '7567-2', type: 'Chords', instrument: 'ukulele', version: 2, votes: '40', rating: 4.1 },
        { type: 'Tabs' },
        'junk',
      ],
    },
    { song_id: 42, song_name: 'Numeric', artist_name: 'Old' },
    { song_id: '', song_name: 'No ID' },
    { song_id: 'x', song_name: '' },
  ],
  hasMore: true,
  fuzzy: false,
};

describe('parseSearchPage', () => {
  it('reads songs and their versions', () => {
    const page = parseSearchPage(RESPONSE);
    expect(page.hasMore).toBe(true);
    expect(page.fuzzy).toBe(false);
    expect(page.songs.map((s) => s.id)).toEqual(['7567-19556', '42']);
    const [song] = page.songs;
    expect(song).toMatchObject({ songName: 'Wonderwall', artistId: '7567-6', artistName: 'Oasis' });
    expect(song.versions).toHaveLength(2);
    expect(song.versions[0]).toEqual({
      id: '7567-1',
      type: 'Chords',
      instrument: '',
      part: '',
      version: 1,
      votes: 2500,
      rating: 4.8,
      difficulty: 'novice',
      tonality: 'F#m',
      description: 'Capo 2',
      verified: true,
      date: 1100000000,
    });
    expect(song.versions[1]).toMatchObject({ instrument: 'ukulele', votes: 40, difficulty: '', verified: false, date: 0 });
  });

  it('gives no versions to a song without them', () => {
    expect(parseSearchPage(RESPONSE).songs[1].versions).toEqual([]);
  });

  it('reads fuzzy results', () => {
    expect(parseSearchPage({ songs: [], hasMore: false, fuzzy: true }).fuzzy).toBe(true);
  });

  it('treats anything malformed as no results', () => {
    for (const body of [null, 'x', [], { songs: 'x' }, { hasMore: 'yes' }]) {
      expect(parseSearchPage(body)).toEqual({ songs: [], hasMore: false, fuzzy: false });
    }
  });
});

describe('parseTopSongs', () => {
  it('reads the songs', () => {
    expect(parseTopSongs({ songs: RESPONSE.songs }).map((s) => s.songName)).toEqual(['Wonderwall', 'Numeric']);
    expect(parseTopSongs({ error: 'x' })).toEqual([]);
  });
});

describe('parseSuggestions', () => {
  it('keeps non-empty strings once', () => {
    expect(parseSuggestions({ suggestions: ['wonderwall', ' wonderwall ', '', 3, 'oasis'] })).toEqual(['wonderwall', 'oasis']);
  });

  it('caps the list', () => {
    const many = Array.from({ length: 15 }, (_, i) => `s${i}`);
    expect(parseSuggestions({ suggestions: many })).toHaveLength(10);
  });

  it('reads anything else as none', () => {
    expect(parseSuggestions(null)).toEqual([]);
    expect(parseSuggestions({ suggestions: 'x' })).toEqual([]);
  });
});

describe('apiErrorMessage', () => {
  it('reads the error', () => {
    expect(apiErrorMessage({ error: 'q is required' })).toBe('q is required');
    expect(apiErrorMessage({})).toBeUndefined();
    expect(apiErrorMessage(null)).toBeUndefined();
  });
});

describe('kinds', () => {
  it('parses a kinds parameter in filter order', () => {
    expect(parseKinds('Ukulele,Chords')).toEqual(['Chords', 'Ukulele']);
    expect(parseKinds(' Tabs , Bogus')).toEqual(['Tabs']);
  });

  it('defaults to chords', () => {
    expect(parseKinds(null)).toEqual(['Chords']);
    expect(parseKinds('')).toEqual(['Chords']);
    expect(parseKinds('Video')).toEqual(['Chords']);
  });

  it('leaves the default out of URLs', () => {
    expect(kindsParam(['Chords'])).toBeUndefined();
    expect(kindsParam([])).toBeUndefined();
    expect(kindsParam(['Drums', 'Chords'])).toBe('Chords,Drums');
  });

  it('toggles a kind, keeping at least one', () => {
    expect(toggleKind(['Chords'], 'Bass')).toEqual(['Chords', 'Bass']);
    expect(toggleKind(['Chords', 'Bass'], 'Chords')).toEqual(['Bass']);
    expect(toggleKind(['Tabs'], 'Tabs')).toEqual(['Tabs']);
  });
});

describe('request URLs', () => {
  it('builds a search request', () => {
    expect(searchRequestUrl('  wonder  wall ', 2, ['Chords'])).toBe('/api/v1/search?q=wonder+wall&page=2');
    expect(searchRequestUrl('oasis', 0, ['Tabs', 'Chords'], '7567-6')).toBe('/api/v1/search?q=oasis&page=1&kinds=Chords%2CTabs&artist=7567-6');
  });

  it('sends as much of a long search as the API takes', () => {
    const verse = 'today is gonna be the day '.repeat(20);
    const sent = (url: string) => new URLSearchParams(url.split('?')[1]).get('q')!;
    expect(sent(searchRequestUrl(verse, 1, ['Chords']))).toBe(verse.slice(0, MAX_QUERY_LENGTH));
    expect(sent(suggestRequestUrl(verse))).toHaveLength(MAX_QUERY_LENGTH);
  });

  it('builds suggest and top requests', () => {
    expect(suggestRequestUrl('won&der')).toBe('/api/v1/suggest?q=won%26der');
    expect(topRequestUrl()).toBe('/api/v1/top');
    expect(topRequestUrl(['Ukulele'])).toBe('/api/v1/top?kinds=Ukulele');
  });

  it('builds the views body', () => {
    expect(JSON.parse(viewsRequestBody(['a', 'b']))).toEqual({ songIds: ['a', 'b'] });
  });
});

describe('versionKind', () => {
  it('names versions as the song page does', () => {
    expect(versionKind({ type: 'Chords', instrument: '' })).toBe('Chords');
    expect(versionKind({ type: 'Chords', instrument: 'ukulele' })).toBe('Ukulele Chords');
    expect(versionKind({ type: 'Tabs', instrument: 'bass' })).toBe('Bass Tabs');
  });
});

describe('appendPage', () => {
  const song = (id: string): SearchSong => ({ id, songName: id, artistId: '', artistName: '', versions: [] });

  it('adds new songs after the ones shown', () => {
    expect(appendPage([song('a'), song('b')], [song('b'), song('c')]).map((s) => s.id)).toEqual(['a', 'b', 'c']);
  });
});

describe('ViewQueue', () => {
  it('queues each song once and hands out batches', () => {
    const queue = new ViewQueue();
    queue.add('a');
    queue.add('a');
    queue.add(' ');
    queue.add('b');
    expect(queue.size).toBe(2);
    expect(queue.take()).toEqual(['a', 'b']);
    expect(queue.take()).toEqual([]);
  });

  it('says when a batch is full, and never hands out more than one batch', () => {
    const queue = new ViewQueue();
    let full = false;
    for (let i = 0; i < MAX_VIEW_BATCH + 3; i++) full = queue.add(`s${i}`) || full;
    expect(full).toBe(true);
    expect(queue.take()).toHaveLength(MAX_VIEW_BATCH);
    expect(queue.take()).toHaveLength(3);
  });
});
