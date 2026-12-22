import { describe, expect, it } from 'vitest';
import { canSwipeFrom, pinchedSize, swipeOffset, touchIntent } from '../src/model/tabGestures';

describe('swiping', () => {
  it("leaves the screen's edges to the system", () => {
    expect(canSwipeFrom(10, 390)).toBe(false);
    expect(canSwipeFrom(385, 390)).toBe(false);
    expect(canSwipeFrom(200, 390)).toBe(true);
  });
  it('is only for a clearly sideways move', () => {
    expect(touchIntent(5, 2)).toBeNull();
    expect(touchIntent(-30, 8)).toBe('swipe');
    expect(touchIntent(20, 15)).toBe('scroll');
    expect(touchIntent(2, 30)).toBe('scroll');
  });
  it('hardly moves past the ends of the playlist', () => {
    expect(swipeOffset(-100, true)).toBe(-100);
    expect(swipeOffset(-100, false)).toBe(-20);
  });
});

describe('pinchedSize', () => {
  it('scales the size it started at, in whole px, within the limits', () => {
    expect(pinchedSize(15, 1.21, 10, 28)).toBe(18);
    expect(pinchedSize(15, 0.2, 10, 28)).toBe(10);
    expect(pinchedSize(15, 5, 10, 28)).toBe(28);
  });
});
