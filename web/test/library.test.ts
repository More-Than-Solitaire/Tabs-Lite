import { beforeEach, expect, it, vi } from 'vitest';
import { createPlaylist, emptyLibrary } from '../src/model/playlists';

const KEY = 'tabslite:library';
const [withPlaylist] = createPlaylist(emptyLibrary(), 'Made in a newer page');
let stored: string | null;
let full: boolean;
let page: EventTarget;

beforeEach(() => {
  vi.resetModules();
  stored = null;
  full = false;
  page = new EventTarget();
  vi.stubGlobal('window', page);
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => (key === KEY ? stored : null),
    setItem: (_: string, value: string) => {
      if (full) throw new Error('QuotaExceededError');
      stored = value;
    },
  });
});

const back = (persisted: boolean) => page.dispatchEvent(Object.assign(new Event('pageshow'), { persisted }));

it('reads the library again when Back restores the page', async () => {
  const { getLibrary, subscribeLibrary } = await import('../src/store/library');
  expect(getLibrary().playlists).toHaveLength(0);
  const changed = vi.fn();
  subscribeLibrary(changed);

  stored = JSON.stringify(withPlaylist);
  back(true);
  expect(getLibrary()).toEqual(withPlaylist);
  back(true);
  expect(changed).toHaveBeenCalledTimes(1);
});

it("keeps a change that couldn't be stored", async () => {
  const { getLibrary, reloadLibrary, updateLibrary } = await import('../src/store/library');
  full = true;
  updateLibrary(() => withPlaylist);
  reloadLibrary();
  expect(getLibrary()).toBe(withPlaylist);
});
