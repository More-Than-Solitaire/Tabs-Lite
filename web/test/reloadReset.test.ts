import { expect, it } from 'vitest';
import { reloadMessage } from '../src/model/reloadReset';

it('says what reloading a tab reset', () => {
  const none = { fontSize: null, autoscrollSpeed: null, transpose: null };
  expect(reloadMessage(null)).toBe('Tab reloaded');
  expect(reloadMessage({ ...none, transpose: -2 })).toBe('Reloading reset your saved transposition.');
  expect(reloadMessage({ ...none, fontSize: 20, autoscrollSpeed: 0 })).toBe('Reloading reset your saved zoom and autoscroll speed.');
  expect(reloadMessage({ fontSize: 20, autoscrollSpeed: 0.2, transpose: 1 })).toBe('Reloading reset your saved zoom, autoscroll speed and transposition.');
});
