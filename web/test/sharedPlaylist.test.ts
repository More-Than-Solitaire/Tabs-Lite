import { describe, expect, it } from 'vitest';
import { copySharedPlaylist, parseSharedPlaylist, shareLink } from '../src/model/sharedPlaylist';
import { parseLibrary } from '../src/model/playlists';

describe('shared playlists', () => {
  it('links to the website playlist path', () => {
    expect(shareLink('abc123')).toBe('https://tabslite.com/playlist/abc123');
  });

  it('parses the document and drops malformed entries', () => {
    const shared = parseSharedPlaylist('x', {
      title: 'Setlist',
      entries: [{ tabId: '7567-1', transpose: 2, songName: 'A', artistName: 'B', dateAdded: 5 }, { transpose: 1 }, null, { tabId: '7567-2', transpose: 'x' }],
    });
    expect(shared.title).toBe('Setlist');
    expect(shared.description).toBe('');
    expect(shared.entries).toEqual([
      { tabId: '7567-1', transpose: 2, songName: 'A', artistName: 'B', dateAdded: 5 },
      { tabId: '7567-2', transpose: 0, songName: '', artistName: '', dateAdded: 0 },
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
