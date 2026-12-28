import { expect, it } from 'vitest';
import { contentHash } from '../src/model/playlistSync';
import { applySyncedSearches, contentOf, parseRemoteSearch, searchDocument, searchOf, searchTombstone } from '../src/model/remoteSavedSearches';
import { recentlyPlayed, type SavedSearch } from '../src/model/searchDefinition';

// Ported from the app's RemoteSavedSearchesTest.kt
const search: SavedSearch = { id: 'id', name: 'Campfire', query: 'oasis', kinds: ['Chords', 'Bass'], tags: ['b', 'a'], recent: 'played', dateCreated: 5, dateModified: 5 };

it('reads a saved search as it was written', () => {
  const content = contentOf(search);
  const fields = searchDocument(5, content);
  expect(parseRemoteSearch('id', fields)).toEqual({ syncId: 'id', dateCreated: 5, deleted: false, content });
  expect(fields).toEqual({ name: 'Campfire', dateCreated: 5, deleted: false, query: 'oasis', kinds: ['Bass', 'Chords'], tags: ['a', 'b'], recent: 'played' });
  expect(searchOf(content)).toEqual({ name: 'Campfire', query: 'oasis', kinds: ['Bass', 'Chords'], tags: ['a', 'b'], recent: 'played' });
});

it("doesn't care about the order of kinds and tags", () => {
  expect(contentHash(contentOf(search))).toBe(contentHash(contentOf({ ...search, kinds: ['Bass', 'Chords'], tags: ['a', 'b', 'a'] })));
});

it('has no name for Recently played until it is renamed', () => {
  const content = contentOf(recentlyPlayed());
  expect(searchDocument(1, content).name).toBe('');
  expect(searchOf(content).name).toBeNull();
});

it('keeps every field the rules need on a deleted one', () => {
  expect(parseRemoteSearch('id', searchTombstone()).deleted).toBe(true);
  expect(Object.keys(searchTombstone()).sort()).toEqual(['deleted', 'kinds', 'name', 'query', 'recent', 'tags']);
});

it('leaves out missing and unknown values', () => {
  const read = searchOf(parseRemoteSearch('id', { name: 'Odd', kinds: [1, 'Bass'], recent: 'sometime' }).content);
  expect(read).toEqual({ name: 'Odd', query: '', kinds: ['Bass'], tags: [], recent: null });
});

it('changes, adds and deletes searches here as the account has them', () => {
  const remote = (syncId: string, name: string) => ({ syncId, dateCreated: 9, deleted: false, content: contentOf({ ...search, name }) });
  const result = applySyncedSearches(
    [search, { ...search, id: 'old' }],
    [
      { kind: 'applyRemote', syncId: 'id', playlist: remote('id', 'Beach') },
      { kind: 'applyRemote', syncId: 'new', playlist: remote('new', 'New') },
      { kind: 'deleteLocal', syncId: 'old' },
    ],
    20,
  );
  expect(result.map((s) => [s.id, s.name, s.dateCreated, s.dateModified])).toEqual([
    ['id', 'Beach', 5, 20],
    ['new', 'New', 9, 20],
  ]);
});
