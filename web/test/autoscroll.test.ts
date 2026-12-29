import { expect, it } from 'vitest';
import { autoscrollSpeedStep, autoscrollStep } from '../src/model/autoscroll';

it('covers the right distance whatever the frame rate', () => {
  for (const frameMs of [1000 / 120, 1000 / 60, 40]) {
    let carry = 0;
    let scrolled = 0;
    for (let t = 0; t < 10_000 - 1e-6; t += frameMs) {
      const step = autoscrollStep(carry, frameMs, 21.5, 3);
      carry = step.carry;
      scrolled += step.scroll;
    }
    expect(scrolled + carry).toBeCloseTo(215, 3);
  }
});

it('scrolls whole pixels and draws the rest in device pixels', () => {
  expect(autoscrollStep(0.5, 100, 20, 3)).toEqual({ scroll: 2, carry: 0.5, offset: 1 / 3 });
  expect(autoscrollStep(0.5, 100, 20, 1)).toEqual({ scroll: 2, carry: 0.5, offset: 0 });
});

it('never moves back between frames', () => {
  let carry = 0;
  let scrolled = 0;
  let last = 0;
  for (let i = 0; i < 500; i++) {
    const step = autoscrollStep(carry, 1000 / 60, 5.6, 2.625);
    carry = step.carry;
    scrolled += step.scroll;
    expect(scrolled + step.offset).toBeGreaterThanOrEqual(last);
    last = scrolled + step.offset;
  }
});

it('steps the speed by fiftieths, as the app does', () => {
  expect(autoscrollSpeedStep(0.523, true)).toBe(0.54);
  expect(autoscrollSpeedStep(0.5, false)).toBe(0.48);
  expect(autoscrollSpeedStep(0.99, true)).toBe(1);
  expect(autoscrollSpeedStep(0, false)).toBe(0);
});
