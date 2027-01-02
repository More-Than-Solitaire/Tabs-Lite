import { beforeEach, expect, it, vi } from 'vitest';

vi.mock('../src/data/tabs', () => ({ rememberTabNames: () => {} }));

const { artistSongsPages, fetchSearchPage, fetchSuggestions, fetchTopSongs, newSongsPages } = await import('../src/data/search');

/** The URLs asked for */
let asked: string[];
/** What the server answers, by URL */
let answer: (url: URL) => Response | Promise<Response>;

beforeEach(() => {
  asked = [];
  vi.stubGlobal('navigator', { onLine: true });
  vi.stubGlobal('fetch', async (url: string) => {
    asked.push(url);
    return answer(new URL(url, 'https://tabslite.com'));
  });
});

const song = (id: string) => ({ song_id: id, song_name: `Song ${id}`, artist_id: 'a1', artist_name: 'Queen', versions: [{ id: `t${id}`, type: 'Chords' }] });

it('fails for an answer that isn’t JSON, rather than finding nothing', async () => {
  answer = () => new Response('<html>Sign in to the Wi-Fi</html>', { status: 200 });
  await expect(fetchSearchPage('oasis', 1, ['Chords'])).rejects.toThrow();
  await expect(fetchTopSongs()).rejects.toThrow();
  expect(await fetchSuggestions('oas')).toEqual([]);
  // and doesn't keep having no suggestions
  answer = () => Response.json({ suggestions: ['Oasis'] });
  expect(await fetchSuggestions('oas')).toEqual(['Oasis']);
});

it('says what the server says went wrong, if it does', async () => {
  answer = () => Response.json({ error: 'q must be 1-200 characters' }, { status: 400 });
  await expect(fetchSearchPage('oasis', 1, ['Chords'])).rejects.toThrow('q must be 1-200 characters');
  answer = () => new Response('Bad gateway', { status: 502 });
  await expect(fetchSearchPage('oasis', 1, ['Chords'])).rejects.toThrow('returned 502');
});

it('lists every song of an artist, a page at a time', async () => {
  const pages = [['1', '2'], ['2', '3'], ['4']];
  answer = (url) => {
    const page = Number(url.searchParams.get('page'));
    return Response.json({ songs: pages[page - 1].map(song), hasMore: page < pages.length });
  };
  const list = artistSongsPages('a1');
  const ids = async () => (await list.next()).map((s) => s.id);
  expect(await ids()).toEqual(['1', '2']);
  // the song that moved to the second page meanwhile is only listed once
  expect(await ids()).toEqual(['3']);
  expect(list.done).toBe(false);

  vi.stubGlobal('navigator', { onLine: false });
  await expect(list.next()).rejects.toThrow();
  vi.stubGlobal('navigator', { onLine: true });
  expect(await ids()).toEqual(['4']);
  expect(list.done).toBe(true);
  expect(asked.map((url) => new URLSearchParams(url.split('?')[1]).get('page'))).toEqual(['1', '2', '3']);
  expect(asked[0]).toContain('artist=a1');
});

it('lists the newly added songs a page at a time, each once though newer ones move them on', async () => {
  const pages = [['1', '2'], ['2', '3']];
  answer = (url) => {
    const page = Number(url.searchParams.get('page') ?? 1);
    return Response.json({ songs: pages[page - 1].map(song), hasMore: page < pages.length });
  };
  const list = newSongsPages();
  expect((await list.next()).map((s) => s.id)).toEqual(['1', '2']);
  expect((await list.next()).map((s) => s.id)).toEqual(['3']);
  expect(list.done).toBe(true);
  expect(asked).toEqual(['/api/v1/new', '/api/v1/new?page=2']);
});
