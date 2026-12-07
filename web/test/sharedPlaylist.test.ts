import { describe, expect, it } from 'vitest';
import {
  copySharedPlaylist,
  isShareId,
  parseSharedPlaylist,
  planRepublish,
  shareLink,
  snapshotHash,
  snapshotOf,
  toDocument,
  type SharedEntry,
  type Snapshot,
} from '../src/model/sharedPlaylist';
import { parseLibrary, type Playlist } from '../src/model/playlists';

describe('shared playlists', () => {
  it('tells share IDs from local IDs', () => {
    expect(isShareId('aB3dE5gH7jK9mN1pQ3sT')).toBe(true);
    expect(isShareId('favorites')).toBe(false);
    expect(isShareId('3f2b8c1e-4d5a-4b6c-9e7f-0a1b2c3d4e5f')).toBe(false);
  });

  it('parses the document and drops malformed entries', () => {
    const shared = parseSharedPlaylist('x', {
      title: 'Setlist',
      entries: [{ tabId: '7567-1', transpose: 2, songName: 'A', artistName: 'B' }, { transpose: 1 }, null, { tabId: '7567-2', transpose: 'x' }],
    });
    expect(shared.title).toBe('Setlist');
    expect(shared.description).toBe('');
    expect(shared.entries).toEqual([
      { tabId: '7567-1', transpose: 2, songName: 'A', artistName: 'B' },
      { tabId: '7567-2', transpose: 0, songName: '', artistName: '' },
    ]);
  });

  it('saves a copy as a new local playlist with transposes', () => {
    const library = parseLibrary(null);
    const shared = parseSharedPlaylist('x', { title: 'Setlist', description: 'Gig', entries: [{ tabId: '7567-1', transpose: -3 }, { tabId: '7567-2', transpose: 0 }] });
    const [next, id] = copySharedPlaylist(library, shared, 1000);
    const copy = next.playlists.find((p) => p.id === id)!;
    expect(id).not.toBe('x');
    expect(copy.title).toBe('Setlist');
    expect(copy.description).toBe('Gig');
    expect(copy.entries.map((e) => [e.tabId, e.transpose])).toEqual([
      ['7567-1', -3],
      ['7567-2', 0],
    ]);
  });
});

// Ported from the app's SharedPlaylistTest, so both sides agree on hashes and republishing.
const entry = (tabId: string, transpose = 0, songName = `Song ${tabId}`, artistName = 'Artist'): SharedEntry => ({ tabId, transpose, songName, artistName });
const snapshot = (tabIds: string[], title = 'Title', description = ''): Snapshot => ({ title, description, entries: tabIds.map((id) => entry(id)) });

describe('shared playlist hash and republishing', () => {
  it('links to the website playlist path', () => {
    expect(shareLink('abc123')).toBe('https://tabslite.com/playlist/abc123');
  });

  it('hashes the same canonical form as the app', () => {
    // SHA-256 (from node:crypto) of the UTF-8 string
    // "Setlist␀Gig night␀7567-1|-3|Wonderwall|Oasis␀7567-2|0|Café|Sigur Rós", with ␀ = U+0000
    const s: Snapshot = {
      title: 'Setlist',
      description: 'Gig night',
      entries: [entry('7567-1', -3, 'Wonderwall', 'Oasis'), entry('7567-2', 0, 'Café', 'Sigur Rós')],
    };
    expect(snapshotHash(s)).toBe('acffe2fa877f40d12d309276b53e9fe2f56a98af224fcd26c0d61170742efba7');
    expect(toDocument(s).hash).toBe(snapshotHash(s));
  });

  it('is stable for equal snapshots', () => {
    expect(snapshotHash(snapshot(['a', 'b']))).toBe(snapshotHash(snapshot(['a', 'b'])));
  });

  it('changes with every published field', () => {
    const base = snapshotHash(snapshot(['a', 'b']));
    expect(snapshotHash(snapshot(['a', 'b'], 'Other'))).not.toBe(base);
    expect(snapshotHash(snapshot(['a', 'b'], 'Title', 'Other'))).not.toBe(base);
    expect(snapshotHash(snapshot(['b', 'a']))).not.toBe(base);
    expect(snapshotHash(snapshot(['a']))).not.toBe(base);
    expect(snapshotHash({ title: 'Title', description: '', entries: [entry('a', 2), entry('b')] })).not.toBe(base);
    // a tab whose names became known should be republished
    expect(snapshotHash({ title: 'Title', description: '', entries: [entry('a', 0, ''), entry('b')] })).not.toBe(base);
  });

  it('does not mix up field boundaries', () => {
    expect(snapshotHash(snapshot([], 'ab', 'c'))).not.toBe(snapshotHash(snapshot([], 'a', 'bc')));
  });

  it('republishes only out-of-date snapshots', () => {
    const current = snapshot(['a', 'b']);
    const edited = snapshot(['a', 'b', 'c']);
    const published = [
      { shareId: 'upToDate', syncId: 'p1', hash: snapshotHash(current) },
      { shareId: 'stale', syncId: 'p2', hash: snapshotHash(current) },
    ];
    expect(
      planRepublish(
        published,
        new Map([
          ['p1', current],
          ['p2', edited],
        ]),
      ),
    ).toEqual([['stale', edited]]);
  });

  it('leaves snapshots of playlists that are not in this browser', () => {
    expect(planRepublish([{ shareId: 's1', syncId: 'notHereYet', hash: 'old' }], new Map([['p1', snapshot(['a'])]]))).toEqual([]);
  });

  it('republishes every share of the same playlist', () => {
    const current = snapshot(['a']);
    const published = [
      { shareId: 's1', syncId: 'p1', hash: 'old' },
      { shareId: 's2', syncId: 'p1', hash: 'old' },
    ];
    expect(planRepublish(published, new Map([['p1', current]]))).toEqual([
      ['s1', current],
      ['s2', current],
    ]);
  });

  it('builds snapshots from loaded tabs, keeping published names for tabs that did not load', () => {
    const playlist: Playlist = {
      id: 'p1',
      title: 'Gig',
      description: 'Friday',
      dateCreated: 0,
      dateModified: 0,
      entries: [
        { tabId: 'a', transpose: 2, dateAdded: 0 },
        { tabId: 'b', transpose: 0, dateAdded: 0 },
        { tabId: 'c', transpose: 0, dateAdded: 0 },
      ],
    };
    const names = new Map([['a', { songName: 'A song', artistName: 'A artist' }]]);
    const previous: Snapshot = { title: 'Old', description: '', entries: [entry('b', 0, 'B song', 'B artist')] };
    expect(snapshotOf(playlist, names, previous)).toEqual({
      title: 'Gig',
      description: 'Friday',
      entries: [entry('a', 2, 'A song', 'A artist'), entry('b', 0, 'B song', 'B artist'), entry('c', 0, '', '')],
    });
  });
});
