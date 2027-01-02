import { describe, expect, it } from 'vitest';
import { FAVORITES_ID, newPlaylistId } from '../src/model/playlists';
import type { Content } from '../src/model/playlistSync';
import { isPlaylistId, isShared, namesOf, parseRemote, parseShared, playlistDocument, toLocalId, toRemoteId, tombstone } from '../src/model/remotePlaylists';

// Ported from the app's RemotePlaylistsTest, so both sides write and read the same documents.
const favoritesId = 'f'.repeat(32);
const content = (...entries: Content['entries']): Content => ({ title: 'Gig', description: 'Friday', entries });

describe('remote playlist IDs', () => {
  it('makes 32 hex character IDs', () => {
    expect(isPlaylistId(newPlaylistId())).toBe(true);
  });

  it('rejects other shapes', () => {
    expect(isPlaylistId('favorites')).toBe(false);
    expect(isPlaylistId('AbCdEfGhIjKlMnOpQrSt')).toBe(false); // an old 20 character share ID
    expect(isPlaylistId('0123456789abcdef0123456789ABCDEF')).toBe(false);
    expect(isPlaylistId('01234567-89ab-cdef-0123-456789abcdef')).toBe(false);
  });

  it("maps Favorites to the account's Favorites document", () => {
    expect(toRemoteId(favoritesId, FAVORITES_ID)).toBe(favoritesId);
    expect(toLocalId(favoritesId, favoritesId)).toBe(FAVORITES_ID);
  });

  it('keeps other IDs', () => {
    const id = 'a'.repeat(32);
    expect(toRemoteId(favoritesId, id)).toBe(id);
    expect(toLocalId(favoritesId, id)).toBe(id);
  });
});

describe('remote playlist documents', () => {
  it('has the owner, content and names but no visibility', () => {
    const document = playlistDocument(
      'alice',
      42,
      content({ tabId: '1', transpose: 2, dateAdded: 100 }, { tabId: '2', transpose: 0, dateAdded: 200 }),
      new Map([['1', { songName: 'Wonderwall', artistName: 'Oasis' }]]),
    );
    expect(document).toEqual({
      ownerUid: 'alice',
      title: 'Gig',
      description: 'Friday',
      dateCreated: 42,
      deleted: false,
      entries: [
        { tabId: '1', transpose: 2, dateAdded: 100, songName: 'Wonderwall', artistName: 'Oasis' },
        { tabId: '2', transpose: 0, dateAdded: 200, songName: '', artistName: '' },
      ],
    });
  });

  it('marks tombstones deleted and private', () => {
    expect(tombstone('alice')).toEqual({ ownerUid: 'alice', title: '', description: '', entries: [], deleted: true, visibility: 'private' });
    expect(parseRemote('p1', tombstone('alice')).deleted).toBe(true);
  });

  it('parses back to the same content', () => {
    const written = content({ tabId: '1', transpose: 2, dateAdded: 100 }, { tabId: '2', transpose: -1, dateAdded: 200 });
    const parsed = parseRemote('p1', { ...playlistDocument('alice', 42, written, new Map()), visibility: 'link' });
    expect(parsed).toEqual({ syncId: 'p1', dateCreated: 42, deleted: false, content: written });
  });

  it('defaults missing fields', () => {
    const parsed = parseRemote('p1', { entries: [{ tabId: '1' }, 'junk', { transpose: 1 }] });
    expect(parsed.dateCreated).toBe(0);
    expect(parsed.deleted).toBe(false);
    expect(parsed.content.entries).toEqual([{ tabId: '1', transpose: 0, dateAdded: 0 }]);
  });

  it('reads the names a document has', () => {
    const document = playlistDocument('alice', 0, content({ tabId: '1', transpose: 0, dateAdded: 0 }, { tabId: '2', transpose: 0, dateAdded: 0 }), new Map([['1', { songName: 'A', artistName: 'B' }]]));
    expect(namesOf(document)).toEqual(new Map([['1', { songName: 'A', artistName: 'B' }]]));
    expect(namesOf(undefined)).toEqual(new Map());
  });

  it('opens only shared, undeleted playlists', () => {
    const document = playlistDocument('alice', 0, content({ tabId: '1', transpose: 2, dateAdded: 0 }), new Map([['1', { songName: 'Wonderwall', artistName: 'Oasis' }]]));
    expect(parseShared('p1', { ...document, visibility: 'link' })).toEqual({
      id: 'p1',
      title: 'Gig',
      description: 'Friday',
      entries: [{ tabId: '1', transpose: 2, songName: 'Wonderwall', artistName: 'Oasis', dateAdded: 0 }],
    });
    expect(parseShared('p1', document)).toBeNull();
    expect(parseShared('p1', { ...document, visibility: 'private' })).toBeNull();
    expect(parseShared('p1', { ...tombstone('alice'), visibility: 'link' })).toBeNull();
    expect(isShared(undefined)).toBe(false);
  });
});
