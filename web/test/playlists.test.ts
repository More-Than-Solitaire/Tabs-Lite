import { describe, expect, it } from 'vitest';
import {
  createPlaylist,
  emptyLibrary,
  FAVORITES_ID,
  importPlaylistFile,
  isFavorite,
  moveEntry,
  parseLibrary,
  parsePlaylistFile,
  removeEntry,
  toggleFavorite,
  toPlaylistFile,
  updatePlaylist,
  appendEntry,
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
    expect(removeEntry(p, 1, 5).entries.map((e) => e.tabId)).toEqual(['a', 'c']);
  });
});

describe('playlist files', () => {
  it('round-trips through the app format', () => {
    let lib = toggleFavorite(emptyLibrary(), '7567-1', 0, 1);
    const [withPlaylist, p] = createPlaylist(lib, 'Gig', 'Friday', 1, 'p1');
    lib = updatePlaylist(withPlaylist, p.id, (pl) => appendEntry(pl, 'abc-123', -2, 2));
    const file = toPlaylistFile(lib);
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
