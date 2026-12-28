import { expect, it } from 'vitest';
import { contentHash } from '../src/model/playlistSync';
import { contentOf, parseRemoteTag, tagDocument, tagTombstone } from '../src/model/remoteTags';

// Ported from the app's RemoteTagsTest.kt
const entry = (tabId: string, dateAdded = 0) => ({ tabId, transpose: 0, dateAdded });

it('reads a tag as it was written', () => {
  const content = contentOf('Campfire', [entry('b', 2), entry('a', 1)]);
  expect(parseRemoteTag('id', tagDocument(5, content))).toEqual({ syncId: 'id', dateCreated: 5, deleted: false, content });
  expect(Object.keys(tagDocument(5, content)).sort()).toEqual(['dateCreated', 'deleted', 'entries', 'name']);
});

it("doesn't care about the order songs were tagged in", () => {
  expect(contentHash(contentOf('Campfire', [entry('b'), entry('a'), entry('b')]))).toBe(contentHash(contentOf('Campfire', [entry('a'), entry('b')])));
});

it('keeps a name on a deleted tag, since the rules need one', () => {
  expect(parseRemoteTag('id', tagTombstone()).deleted).toBe(true);
  expect(tagTombstone().name).not.toBe('');
});

it('leaves out songs without a tab ID', () => {
  const tag = parseRemoteTag('id', { name: 'Campfire', entries: [{ dateAdded: 1 }, 'x', { tabId: 'a' }] });
  expect(tag.content.entries.map((e) => e.tabId)).toEqual(['a']);
});
