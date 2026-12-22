import { expect, it } from 'vitest';
import { EntryStore } from '../src/model/entryStore';

it('keeps each entry apart', () => {
  const store = new EntryStore(5);
  store.setScroll('a', 120);
  store.setData('a', 'songs', [1]);
  store.setData('b', 'songs', [2]);
  expect(store.scrollOf('a')).toBe(120);
  expect(store.scrollOf('b')).toBeNull();
  expect(store.dataOf('a', 'songs')).toEqual([1]);
  expect(store.dataOf('b', 'songs')).toEqual([2]);
  expect(store.dataOf('c', 'songs')).toBeUndefined();
});

it('forgets the entries used longest ago', () => {
  const store = new EntryStore(2);
  store.setScroll('a', 1);
  store.setScroll('b', 2);
  store.setScroll('a', 3);
  store.setScroll('c', 4);
  expect(store.scrollOf('b')).toBeNull();
  expect(store.scrollOf('a')).toBe(3);
  expect(store.scrollOf('c')).toBe(4);
});

it('takes scroll positions through a reload, but not data', () => {
  const store = new EntryStore(5);
  store.setScroll('a', 120);
  store.setData('b', 'songs', [2]);
  const reloaded = new EntryStore(5);
  reloaded.restoreScrolls(store.scrollsJson());
  expect(reloaded.scrollOf('a')).toBe(120);
  expect(reloaded.dataOf('b', 'songs')).toBeUndefined();
});

it('ignores saved positions it cannot read', () => {
  const store = new EntryStore(5);
  for (const json of [null, '', '{', '{"a":1}', '[1,["a"],["b","1"]]']) store.restoreScrolls(json);
  expect(store.scrollsJson()).toBe('[]');
});
