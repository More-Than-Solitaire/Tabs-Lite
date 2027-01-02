import { describe, expect, it } from 'vitest';
import {
  appendEntries,
  changePlaylists,
  createPlaylist,
  displayOrder,
  emptyLibrary,
  filterPlaylists,
  FAVORITES_ID,
  hasSongs,
  importPlaylistFile,
  insertEntries,
  insertEntry,
  isFavorite,
  moveEntry,
  parseLibrary,
  parsePlaylistFile,
  removeAdded,
  removeEntries,
  removeEntry,
  sortPlaylists,
  toggleFavorite,
  toPlaylistFile,
  updatePlaylist,
  appendEntry,
  newPlaylistId,
  upgradePlaylistId,
  type Playlist,
} from '../src/model/playlists';

describe('favorites', () => {
  it('toggles a tab in and out', () => {
    let lib = toggleFavorite(emptyLibrary(), '7567-1', 2, 100);
    expect(isFavorite(lib, '7567-1')).toBe(true);
    expect(lib.favorites.entries[0]).toEqual({ tabId: '7567-1', transpose: 2, dateAdded: 100 });
    lib = toggleFavorite(lib, '7567-1', 0, 200);
    expect(isFavorite(lib, '7567-1')).toBe(false);
  });
});

describe('changing which playlists have songs', () => {
  const songs = ['a', 'b'].map((tabId) => ({ tabId, transpose: 1 }));
  const has = (lib: ReturnType<typeof emptyLibrary>) => Object.fromEntries(lib.playlists.map((p) => [p.title, p.entries.map((e) => e.tabId)]));
  const [withSet, set] = createPlaylist(emptyLibrary(), 'Set', '', 1);
  const [both, old] = createPlaylist(withSet, 'Old', '', 1);
  const before = updatePlaylist(
    updatePlaylist(both, set.id, (p) => appendEntry(p, 'a', 0, 5)),
    old.id,
    (p) => ['a', 'x', 'b', 'a'].reduce((q, id) => appendEntry(q, id, 0, 5), p),
  );

  it('adds the ones that are missing, removes every copy, and makes the new playlist', () => {
    const { library, undo } = changePlaylists(before, songs, { add: [{ id: set.id, songs }], remove: [old.id], newTitle: ' New ' }, 10);
    expect(has(library)).toEqual({ Set: ['a', 'b'], Old: ['x'], New: ['a', 'b'] });
    expect(has(undo(library))).toEqual(has(before));
  });

  it('keeps what changed since when undoing', () => {
    const { library, undo } = changePlaylists(before, songs, { add: [{ id: set.id, songs }], remove: [] }, 10);
    const later = updatePlaylist(library, set.id, (p) => appendEntry(p, 'z', 0, 20));
    expect(has(undo(later)).Set).toEqual(['a', 'z']);
  });
});

describe('several songs at once', () => {
  const [, empty] = createPlaylist(emptyLibrary(), 'Set', '', 1);
  const songs = ['a', 'b', 'a'].map((tabId) => ({ tabId, transpose: 2 }));
  const ids = (p: Playlist) => p.entries.map((e) => e.tabId);

  it('adds them in order, and undoing it keeps what was there', () => {
    const before = appendEntry(empty, 'a', 0, 5);
    const added = appendEntries(before, songs, false, 10);
    expect(ids(added)).toEqual(['a', 'a', 'b', 'a']);
    expect(added.entries[1]).toEqual({ tabId: 'a', transpose: 2, dateAdded: 10 });
    expect(removeAdded(added, ['a', 'b'], 10).entries).toEqual(before.entries);
  });

  it('adds only the ones that are missing to Favorites, each once', () => {
    expect(ids(appendEntries(empty, songs, true))).toEqual(['a', 'b']);
    const full = appendEntries(empty, songs, true);
    expect(appendEntries(full, songs, true)).toBe(full);
  });

  it('removes them, and undoing it puts each back where it was', () => {
    const p = appendEntries(empty, ['a', 'b', 'c', 'b', 'd'].map((tabId) => ({ tabId, transpose: 0 })), false, 10);
    const removed = [3, 0, 4].map((index) => ({ index, entry: p.entries[index] }));
    const rest = removeEntries(p, [3, 0, 4]);
    expect(ids(rest)).toEqual(['b', 'c']);
    expect(insertEntries(rest, removed).entries).toEqual(p.entries);
  });
});

describe('display order', () => {
  const entries = [1000, 3000, 2000].map((dateAdded, i) => ({ tabId: `t${i}`, transpose: 0, dateAdded }));
  const tabs = new Map([
    ['t0', { songName: 'B', artistName: 'Y' }],
    ['t1', { songName: 'C', artistName: 'X' }],
    ['t2', { songName: 'A', artistName: 'Z' }],
  ]);

  it('sorts Favorites', () => {
    const favorites = { ...emptyLibrary().favorites, entries };
    expect(displayOrder(favorites, 'dateAdded', null)).toEqual([1, 2, 0]);
    expect(displayOrder(favorites, 'songName', tabs)).toEqual([2, 0, 1]);
    expect(displayOrder(favorites, 'artistName', tabs)).toEqual([1, 0, 2]);
  });

  it('keeps the order of other playlists', () => {
    expect(displayOrder({ ...emptyLibrary().favorites, id: 'other', entries }, 'songName', tabs)).toEqual([0, 1, 2]);
  });
});

describe('playlist edits', () => {
  const make = () => {
    const [lib, p] = createPlaylist(emptyLibrary(), ' Set list ', '', 1, 'p1');
    return updatePlaylist(lib, p.id, (pl) => appendEntry(appendEntry(appendEntry(pl, 'a', 0, 2), 'b', 0, 3), 'c', 0, 4));
  };

  it('creates with a trimmed title', () => {
    expect(make().playlists[0].title).toBe('Set list');
  });

  it('moves and removes entries', () => {
    const p = make().playlists[0];
    expect(moveEntry(p, 0, 2, 5).entries.map((e) => e.tabId)).toEqual(['b', 'c', 'a']);
    expect(moveEntry(p, 0, -1)).toBe(p);
    const removed = removeEntry(p, 1, 5);
    expect(removed.entries.map((e) => e.tabId)).toEqual(['a', 'c']);
    // undone, even if the playlist got shorter since
    expect(insertEntry(removed, 1, p.entries[1], 6).entries).toEqual(p.entries);
    expect(insertEntry({ ...p, entries: [] }, 1, p.entries[1], 6).entries).toEqual([p.entries[1]]);
  });
});

describe('playlist files', () => {
  it('round-trips through the app format', () => {
    let lib = toggleFavorite(emptyLibrary(), '7567-1', 0, 1);
    const [withPlaylist, p] = createPlaylist(lib, 'Gig', 'Friday', 1, 'p1');
    lib = updatePlaylist(withPlaylist, p.id, (pl) => appendEntry(pl, 'abc-123', -2, 2));
    const file = toPlaylistFile(lib, [{ name: 'Campfire', tabIds: ['7567-1'] }]);
    expect(parsePlaylistFile(JSON.stringify(file)).tags).toEqual([{ name: 'Campfire', tabIds: ['7567-1'] }]);
    expect(file.playlists[0]).toMatchObject({ playlistId: -1, userCreated: false, entries: [{ tabId: '7567-1', transpose: 0 }] });
    expect(file.playlists[1]).toMatchObject({ title: 'Gig', description: 'Friday', userCreated: true, entries: [{ tabId: 'abc-123', transpose: -2 }] });

    let n = 0;
    const imported = importPlaylistFile(emptyLibrary(), parsePlaylistFile(JSON.stringify(file)), 9, () => `new${n++}`);
    expect(imported.favorites.entries).toEqual([{ tabId: '7567-1', transpose: 0, dateAdded: 9 }]);
    expect(imported.playlists).toEqual([
      { id: 'new0', title: 'Gig', description: 'Friday', dateCreated: 9, dateModified: 9, entries: [{ tabId: 'abc-123', transpose: -2, dateAdded: 9 }] },
    ]);
  });

  it('prefixes numeric IDs from old exports', () => {
    const file = parsePlaylistFile(JSON.stringify({ playlists: [{ playlistId: 3, title: 'Old', description: '', userCreated: true, entries: [{ tabId: 1052518, transpose: 1 }] }] }));
    expect(file.playlists[0].entries).toEqual([{ tabId: '7567-1052518', transpose: 1 }]);
  });

  it('does not duplicate existing favorites', () => {
    const lib = toggleFavorite(emptyLibrary(), '7567-1', 0, 1);
    const file = parsePlaylistFile(JSON.stringify({ playlists: [{ playlistId: -1, entries: [{ tabId: '7567-1' }, { tabId: '7567-2' }] }] }));
    expect(importPlaylistFile(lib, file, 5).favorites.entries.map((e) => e.tabId)).toEqual(['7567-1', '7567-2']);
  });

  it("reads the settings of a backup, if it has any this version knows", () => {
    const read = (settings: unknown) => parsePlaylistFile(JSON.stringify({ formatVersion: 1, playlists: [{ playlistId: -1, entries: [{ tabId: '7567-1' }] }], settings }));
    expect(read({ theme: 'dark' }).settings).toEqual({ theme: 'dark' });
    expect(read({ theme: 'dark' }).playlists[0].entries.map((e) => e.tabId)).toEqual(['7567-1']);
    expect(read({ fromTheFuture: 1 })).not.toHaveProperty('settings');
    expect(read(undefined)).not.toHaveProperty('settings');
  });

  it('reads a file with a version and only settings, but not any JSON with settings', () => {
    const file = parsePlaylistFile('{"formatVersion":1,"settings":{"theme":"dark"}}');
    expect(file).toMatchObject({ playlists: [], settings: { theme: 'dark' } });
    expect(hasSongs(file)).toBe(false);
    expect(() => parsePlaylistFile('{"settings":{"theme":"dark"}}')).toThrow(/no playlists/);
    expect(() => parsePlaylistFile('{"formatVersion":1,"playlists":{}}')).toThrow(/no playlists/);
  });

  it('knows whether there is anything but settings to import', () => {
    const has = (file: object) => hasSongs(parsePlaylistFile(JSON.stringify({ formatVersion: 1, playlists: [{ playlistId: -1, entries: [] }], ...file })));
    expect(has({})).toBe(false);
    expect(has({ playlists: [{ playlistId: -2, entries: [{ tabId: '7567-1' }] }] })).toBe(false);
    expect(has({ playlists: [{ playlistId: -1, entries: [{ tabId: '7567-1' }] }] })).toBe(true);
    expect(has({ playlists: [{ playlistId: 1, title: 'Gig', entries: [] }] })).toBe(true);
    expect(has({ tags: [{ name: 'Campfire', tabIds: [] }] })).toBe(true);
    expect(has({ savedSearches: [{ query: 'oasis' }] })).toBe(true);
  });

  it('says when a file is from a newer version', () => {
    expect(() => parsePlaylistFile('{"formatVersion": 2, "library": {}}')).toThrow(/newer version/);
  });

  it('rejects files that are not playlist files', () => {
    expect(() => parsePlaylistFile('nope')).toThrow(/valid JSON/);
    expect(() => parsePlaylistFile('{"songs": []}')).toThrow(/no playlists/);
  });
});

describe('parseLibrary', () => {
  it('falls back to an empty library', () => {
    expect(parseLibrary(null)).toEqual(emptyLibrary());
    expect(parseLibrary({ favorites: { id: 'x', entries: [{ tabId: 'a' }] } }).favorites.id).toBe(FAVORITES_ID);
  });
});

describe('playlist IDs', () => {
  it('are 32 lowercase hex characters', () => {
    expect(newPlaylistId()).toMatch(/^[0-9a-f]{32}$/);
  });

  it('upgrades stored IDs to that shape', () => {
    const id = 'a'.repeat(32);
    expect(upgradePlaylistId(id)).toBe(id);
    expect(upgradePlaylistId('3F2B8C1E-4D5A-4B6C-9E7F-0A1B2C3D4E5F')).toBe('3f2b8c1e4d5a4b6c9e7f0a1b2c3d4e5f');
    const odd = upgradePlaylistId('imported-1');
    expect(odd).toMatch(/^[0-9a-f]{32}$/);
    expect(upgradePlaylistId('imported-1')).toBe(odd); // the same on every load
  });

  it('are upgraded when the library loads', () => {
    const library = parseLibrary({ playlists: [{ id: '3f2b8c1e-4d5a-4b6c-9e7f-0a1b2c3d4e5f', title: 'Gig', entries: [] }] });
    expect(library.playlists[0].id).toBe('3f2b8c1e4d5a4b6c9e7f0a1b2c3d4e5f');
  });
});

describe('the list of playlists', () => {
  const made = (title: string, dateCreated: number, dateModified: number, description = ''): Playlist => ({ id: title, title, description, dateCreated, dateModified, entries: [] });
  const lists = [made('Wedding', 3, 4, 'With Milo'), made('campfire', 1, 9), made('Practice', 2, 5)];
  const titles = (playlists: Playlist[]) => playlists.map((p) => p.title);

  it('sorts by name whatever the case, or newest first', () => {
    expect(titles(sortPlaylists(lists, 'name'))).toEqual(['campfire', 'Practice', 'Wedding']);
    expect(titles(sortPlaylists(lists, 'dateCreated'))).toEqual(['Wedding', 'Practice', 'campfire']);
    expect(titles(sortPlaylists(lists, 'dateModified'))).toEqual(['campfire', 'Practice', 'Wedding']);
  });
  it('finds every word in the title or description', () => {
    expect(titles(filterPlaylists(lists, 'milo WED'))).toEqual(['Wedding']);
    expect(filterPlaylists(lists, 'milo camp')).toEqual([]);
    expect(filterPlaylists(lists, ' ')).toHaveLength(3);
  });
});
