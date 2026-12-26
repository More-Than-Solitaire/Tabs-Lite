import { expect, it } from 'vitest';
import { rowRelease } from '../src/model/rowSwipe';

it('opens a row for a short swipe or a flick, and removes it for a long one', () => {
  expect(rowRelease(60, 0, 360)).toBe('open');
  expect(rowRelease(20, 1, 360)).toBe('open');
  expect(rowRelease(220, 0, 360)).toBe('remove');
});

it('puts a row back that hardly moved, or was pushed back', () => {
  expect(rowRelease(20, 0, 360)).toBe('close');
  expect(rowRelease(10, 2, 360)).toBe('close');
  expect(rowRelease(300, -1, 360)).toBe('close');
});
