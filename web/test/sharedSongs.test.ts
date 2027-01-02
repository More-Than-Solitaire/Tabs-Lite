import { describe, expect, it, vi } from 'vitest';
import type { SharedEntry } from '../src/model/sharedPlaylist';
import { needsDetails, SongDetailsLoader, tabOfEntry, type SongSource } from '../src/model/sharedSongs';
import { filterSongs, NO_FILTER, type FilterValue, type SongFilter } from '../src/model/songFilter';
import type { SortBy } from '../src/model/sortBy';
import { withDefaults, type Tab } from '../src/model/tab';

// the same cases as the app's SharedPlaylistFilterTest
const song = (id: string, songName: string, artistName: string, more: Partial<Tab>) => withDefaults({ id, songName, artistName, type: 'Chords', ...more });
const tabs = [
  song('1', 'Wonderwall', 'Oasis', { content: 'Maybe you will save me', votes: 5 }),
  song('2', 'Creep', 'Radiohead', { content: 'When you were here', votes: 50 }),
  song('3', 'Yesterday', 'The Beatles', { type: 'Tabs', votes: 20 }),
];
const entries: SharedEntry[] = tabs.map(({ id, songName, artistName }) => ({ tabId: id, transpose: 0, songName, artistName, dateAdded: 0 }));
const byId = (list: Tab[]) => new Map(list.map((tab) => [tab.id, tab]));
const typed = (text: string, ...picked: FilterValue[]): SongFilter => ({ text, picked });

describe('whether the tabs of a shared playlist are needed', () => {
  const needs = (sortBy: SortBy, filter: SongFilter | null = null, shared = entries, locked: string[] = []) =>
    needsDetails(shared.map((e) => tabOfEntry(e, e.tabId, new Map())), sortBy, filter, new Set(locked));

  it('isn’t for what the playlist says itself', () => {
    for (const sortBy of ['playlistOrder', 'dateAdded', 'songName', 'artistName', 'notPlayedRecently', 'mostPlayed'] as const) expect(needs(sortBy)).toBe(false);
    expect(needs('playlistOrder', typed('artist:radiohead'))).toBe(false);
    expect(needs('playlistOrder', typed('beat', 'tags:1', 'playlists:2'))).toBe(false);
  });

  it('is for popularity, lyrics and what only the tab has', () => {
    expect(needs('popularity')).toBe(true);
    expect(needs('playlistOrder', typed('lyrics:'))).toBe(false);
    expect(needs('playlistOrder', typed('lyrics:maybe'))).toBe(true);
    expect(needs('playlistOrder', typed('', 'capo:2'))).toBe(true);
  });

  it('is for finding a song shared without its name, unless it can’t be opened', () => {
    const unnamed = entries.map((e) => (e.tabId === '2' ? { ...e, songName: '', artistName: '' } : e));
    expect(needs('playlistOrder', NO_FILTER, unnamed)).toBe(false);
    expect(needs('playlistOrder', typed('creep'), unnamed)).toBe(true);
    expect(needs('songName', null, unnamed)).toBe(true);
    expect(needs('songName', null, unnamed, ['2'])).toBe(false);
  });
});

it('finds songs by the names they were shared with, and by the rest once they are downloaded', () => {
  const find = (filter: SongFilter, known: Tab[]) => filterSongs(entries, filter, {}, (e) => tabOfEntry(e, e.tabId, byId(known))).items.map((e) => e.songName);
  expect(find(typed('beat'), [])).toEqual(['Yesterday']);
  expect(find(typed('lyrics:here'), [])).toEqual([]);
  expect(find(typed('lyrics:here'), tabs)).toEqual(['Creep']);
  expect(find(typed('', 'kind:Tabs'), tabs)).toEqual(['Yesterday']);
});

describe('downloading the tabs of a shared playlist', () => {
  const ids = tabs.map((tab) => tab.id);
  /** A loader with `saved` on this device, whose downloads `download` answers */
  const open = async (saved: Tab[], download: SongSource['download'] = async () => ({ tabs: byId(tabs) })) => {
    const asked = vi.fn(download);
    const loader = new SongDetailsLoader(ids, { saved: async () => byId(saved), download: asked }, () => {});
    await loader.ready;
    return { loader, asked };
  };

  it('happens once, when it’s asked for', async () => {
    const { loader, asked } = await open([]);
    expect(loader.details.status).toBe('notDownloaded');
    expect(asked).not.toHaveBeenCalled();
    await Promise.all([loader.download(), loader.download()]);
    await loader.download();
    expect(loader.details.status).toBe('downloaded');
    expect(asked).toHaveBeenCalledTimes(1);
  });

  it('isn’t needed for songs already on the device', async () => {
    const { loader, asked } = await open(tabs);
    expect(loader.details.status).toBe('downloaded');
    await loader.download();
    expect(asked).not.toHaveBeenCalled();
  });

  it('waits for what’s on the device', async () => {
    const download = vi.fn();
    const loader = new SongDetailsLoader(ids, { saved: async () => byId(tabs), download }, () => {});
    await loader.download();
    expect(loader.details.status).toBe('downloaded');
    expect(download).not.toHaveBeenCalled();
  });

  it('asks only once for a song the server doesn’t return', async () => {
    const { loader, asked } = await open([], async () => ({ tabs: byId(tabs.slice(0, 2)) }));
    await loader.download();
    await loader.download();
    expect(loader.details.status).toBe('downloaded');
    expect(asked).toHaveBeenCalledTimes(1);
  });

  it('says when it failed, keeps what it had, and can be tried again', async () => {
    let online = false;
    const { loader } = await open([tabs[0]], async () => {
      if (!online) throw new Error('offline');
      return { tabs: byId(tabs) };
    });
    await loader.download();
    expect(loader.details.status).toBe('failed');
    expect([...loader.details.tabs.keys()]).toEqual(['1']);
    online = true;
    await loader.download();
    expect(loader.details.status).toBe('downloaded');
  });

  it('forgets that it failed once nothing needs it', async () => {
    const { loader } = await open([], () => Promise.reject(new Error('offline')));
    await loader.download();
    loader.forgetFailure();
    expect(loader.details.status).toBe('notDownloaded');
  });

  it('tells nothing after the page was left', async () => {
    const onChange = vi.fn();
    const loader = new SongDetailsLoader(ids, { saved: async () => byId([]), download: async () => ({ tabs: byId(tabs) }) }, onChange);
    await loader.ready;
    onChange.mockClear();
    loader.stop();
    await loader.download();
    expect(onChange).not.toHaveBeenCalled();
  });
});
