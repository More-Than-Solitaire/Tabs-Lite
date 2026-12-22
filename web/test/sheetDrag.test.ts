import { describe, expect, it } from 'vitest';
import { dragCloses } from '../src/model/sheetDrag';

describe('dragCloses', () => {
  it('closes once dragged far enough, however slowly', () => {
    expect(dragCloses(100, 0, 300)).toBe(true);
    expect(dragCloses(80, 0, 300)).toBe(false);
  });
  it('closes on a flick, but not on a tap that slips', () => {
    expect(dragCloses(40, 0.8, 300)).toBe(true);
    expect(dragCloses(10, 0.8, 300)).toBe(false);
  });
  it('stays when it was being pushed back', () => {
    expect(dragCloses(200, -0.2, 300)).toBe(false);
  });
});
