import { describe, expect, it } from 'vitest';
import { autoscrollPxPerSecond, autoscrollSliderFor, HandScroll, SETTLE_MS } from './autoscroll';

describe('autoscroll speeds', () => {
  it("autoscrolls at the app's speeds", () => {
    // the middle of the slider is 17.2 ms per reference pixel of 1/2.75 dp
    expect(autoscrollPxPerSecond(0.5, 2.75)).toBeCloseTo(1000 / 17.2);
    expect(autoscrollPxPerSecond(1, 2.75)).toBeCloseTo(1000 / 1.8);
    expect(autoscrollPxPerSecond(0, 2)).toBe(0);
    expect(autoscrollPxPerSecond(0.2, 2)).toBeLessThan(autoscrollPxPerSecond(0.3, 2));
  });

  it('finds the slider position for a speed', () => {
    for (const slider of [0.01, 0.2, 0.5, 0.75, 1]) expect(autoscrollSliderFor(autoscrollPxPerSecond(slider))).toBeCloseTo(slider);
    expect(autoscrollSliderFor(1)).toBe(0.01);
    expect(autoscrollSliderFor(10_000)).toBe(1);
  });
});

describe('scrolling by hand', () => {
  it('lasts while a finger is down, even one that rests', () => {
    const hand = new HandScroll();
    expect(hand.isActive(0)).toBe(false);
    hand.touched(1, 0);
    expect(hand.isActive(60_000)).toBe(true);
    hand.touched(2, 60_000);
    hand.touched(1, 60_100);
    expect(hand.isActive(70_000)).toBe(true);
    hand.touched(0, 70_000);
    expect(hand.isActive(70_000 + SETTLE_MS)).toBe(false);
  });

  it("lasts until a fling's momentum ends", () => {
    const hand = new HandScroll();
    hand.touched(1, 0);
    hand.touched(0, 100);
    for (let now = 116; now < 2_000; now += 16) {
      hand.scrolled(now);
      expect(hand.isActive(now + 16)).toBe(true);
    }
    expect(hand.isActive(2_000 + SETTLE_MS)).toBe(false);
  });

  it("isn't started by autoscroll's own scrolling", () => {
    const hand = new HandScroll();
    hand.scrolled(0);
    expect(hand.isActive(1)).toBe(false);
  });
});
