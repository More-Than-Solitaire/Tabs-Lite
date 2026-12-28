import { expect, it } from 'vitest';
import { chipColors, parseTagColor, suggestTagColor, TAG_PALETTE } from '../src/model/tagColors';

// The same tests as the app's TagColorTest.kt

/** How light `hex` is, as accessibility guidelines define it */
const luminance = (hex: string) =>
  [0.2126, 0.7152, 0.0722].reduce((sum, weight, i) => {
    const value = parseInt(hex.slice(1 + 2 * i, 3 + 2 * i), 16) / 255;
    return sum + weight * (value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4);
  }, 0);

it("draws a chip in a tint of the tag's color", () => {
  expect(chipColors('#F76B15', false)).toEqual({ background: '#FCD9C9', text: '#632A0B' });
  expect(chipColors('#F76B15', true)).toEqual({ background: '#612C11', text: '#FFDCCD' });
  expect(chipColors('#0090FF', false)).toEqual({ background: '#CEE4FD', text: '#033E71' });
  expect(chipColors('#0090FF', true)).toEqual({ background: '#143E69', text: '#D4E7FD' });
});

it('makes any color readable on both screens', () => {
  const steps = ['00', '33', '66', '99', 'CC', 'FF'];
  for (const r of steps)
    for (const g of steps)
      for (const b of steps)
        for (const dark of [true, false]) {
          const { background, text } = chipColors(`#${r}${g}${b}`, dark);
          const [dim, bright] = [luminance(background), luminance(text)].sort((x, y) => x - y);
          expect((bright + 0.05) / (dim + 0.05), `#${r}${g}${b} ${dark ? 'dark' : 'light'}`).toBeGreaterThanOrEqual(7);
        }
});

it('stores a color in capitals', () => {
  expect(parseTagColor('#12abEF')).toBe('#12ABEF');
  for (const bad of [null, undefined, 5, '', 'red', '12ABEF', '#12ABE', '#12ABEFF', '#12ABEG']) expect(parseTagColor(bad)).toBeNull();
  for (const { hex } of TAG_PALETTE) expect(parseTagColor(hex)).toBe(hex);
});

it('offers a new tag a color few others have', () => {
  const all = TAG_PALETTE.map((c) => c.hex);
  expect(suggestTagColor([])).toBe(all[0]);
  expect(suggestTagColor([all[0], '#123456'])).toBe(all[1]);
  expect(suggestTagColor([...all, all[0], all[1]])).toBe(all[2]);
});
