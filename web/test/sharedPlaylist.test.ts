import { describe, expect, it } from 'vitest';
import { copySharedPlaylist, isShareId, parseSharedPlaylist } from '../src/model/sharedPlaylist';
import { parseLibrary } from '../src/model/playlists';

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
