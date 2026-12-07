import { describe, expect, it } from 'vitest';
import { dropIndex, occurrenceKeys, shiftFor } from '../src/model/reorder';

describe('dropIndex', () => {
  const middles = [10, 30, 50, 70];

  it('stays put when the item has not crossed a neighbour', () => {
    expect(dropIndex(middles, 1, 32)).toBe(1);
    expect(dropIndex(middles, 1, 49)).toBe(1);
  });

  it('moves down once the middle passes the next item', () => {
    expect(dropIndex(middles, 1, 51)).toBe(2);
    expect(dropIndex(middles, 0, 200)).toBe(3);
  });

  it('moves up once the middle passes the previous item', () => {
    expect(dropIndex(middles, 2, 29)).toBe(1);
    expect(dropIndex(middles, 3, -50)).toBe(0);
  });
});

describe('shiftFor', () => {
  it('moves the items between a downward drag up one slot', () => {
    expect([0, 1, 2, 3].map((i) => shiftFor(i, 0, 2))).toEqual([0, -1, -1, 0]);
  });

  it('moves the items between an upward drag down one slot', () => {
    expect([0, 1, 2, 3].map((i) => shiftFor(i, 3, 1))).toEqual([0, 1, 1, 0]);
  });

  it('moves nothing when the item is dropped where it was', () => {
    expect([0, 1, 2].map((i) => shiftFor(i, 1, 1))).toEqual([0, 0, 0]);
  });
});

describe('occurrenceKeys', () => {
  it('numbers repeated ids', () => {
    expect(occurrenceKeys(['a', 'b', 'a'])).toEqual(['a#0', 'b#0', 'a#1']);
  });

  it('keeps a moved item key', () => {
    const before = occurrenceKeys(['a', 'b', 'c']);
    const after = occurrenceKeys(['c', 'a', 'b']);
    expect(new Set(after)).toEqual(new Set(before));
  });
});
