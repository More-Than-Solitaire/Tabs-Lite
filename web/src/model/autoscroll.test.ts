import { describe, expect, it } from 'vitest';
import { autoscrollPxPerSecond, autoscrollSliderFor } from './autoscroll';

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
