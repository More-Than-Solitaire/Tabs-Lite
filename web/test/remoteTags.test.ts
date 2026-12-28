import { expect, it } from 'vitest';
import { contentHash, merge } from '../src/model/playlistSync';
import { colorOf, contentOf, parseRemoteTag, tagDocument, tagTombstone } from '../src/model/remoteTags';

// Ported from the app's RemoteTagsTest.kt
const entry = (tabId: string, dateAdded = 0) => ({ tabId, transpose: 0, dateAdded });

it('reads a tag as it was written', () => {
  const content = contentOf('Campfire', '#F76B15', [entry('b', 2), entry('a', 1)]);
  expect(parseRemoteTag('id', tagDocument(5, content))).toEqual({ syncId: 'id', dateCreated: 5, deleted: false, content });
  expect(Object.keys(tagDocument(5, content)).sort()).toEqual(['color', 'dateCreated', 'deleted', 'entries', 'name']);
});

it("doesn't care about the order songs were tagged in", () => {
  expect(contentHash(contentOf('Campfire', '#F76B15', [entry('b'), entry('a'), entry('b')]))).toBe(contentHash(contentOf('Campfire', '#F76B15', [entry('a'), entry('b')])));
});

it('has the color as part of the tag', () => {
  const red = contentOf('Campfire', '#E5484D', []);
  const blue = contentOf('Campfire', '#0090FF', []);
  expect(contentHash(red)).not.toBe(contentHash(blue));
  // the side that changed it wins
  expect(colorOf(merge(red, blue, red))).toBe('#0090FF');
  expect(colorOf(merge(blue, red, red))).toBe('#0090FF');
});

it("reads a color it can't read as the default", () => {
  for (const color of [undefined, 'orange', '#F76', 5]) expect(colorOf(parseRemoteTag('id', { name: 'Campfire', color }).content)).toBe('#0090FF');
});

it('keeps a name on a deleted tag, since the rules need one', () => {
  expect(parseRemoteTag('id', tagTombstone()).deleted).toBe(true);
  expect(tagTombstone().name).not.toBe('');
});

it('leaves out songs without a tab ID', () => {
  const tag = parseRemoteTag('id', { name: 'Campfire', entries: [{ dateAdded: 1 }, 'x', { tabId: 'a' }] });
  expect(tag.content.entries.map((e) => e.tabId)).toEqual(['a']);
});
