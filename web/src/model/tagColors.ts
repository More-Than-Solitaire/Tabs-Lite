/**
 * The colors of the user's tags. A tag stores one color, any #RRGGBB, and what's drawn in light and dark mode is worked out from it.
 * The apps have the same logic in TagColor.kt and TagColor.swift, with the same tests, so keep them in step.
 */

/** The colors there are to choose from, in the order they're shown */
export const TAG_PALETTE = [
  { name: 'Red', hex: '#E5484D' },
  { name: 'Orange', hex: '#F76B15' },
  { name: 'Yellow', hex: '#FFC53D' },
  { name: 'Green', hex: '#46A758' },
  { name: 'Teal', hex: '#12A594' },
  { name: 'Blue', hex: '#0090FF' },
  { name: 'Purple', hex: '#8E4EC6' },
  { name: 'Pink', hex: '#D6409F' },
  { name: 'Brown', hex: '#A18072' },
  { name: 'Gray', hex: '#8B8D98' },
];

/** The color of a tag that came without one that can be read */
export const DEFAULT_TAG_COLOR = '#0090FF';

/** `color` as it's stored, #RRGGBB in capitals, or null if it isn't one */
export function parseTagColor(color: unknown): string | null {
  return typeof color === 'string' && /^#[0-9a-f]{6}$/i.test(color) ? color.toUpperCase() : null;
}

/** The color to offer for a new tag beside ones with the colors `used`: the first of those used least */
export function suggestTagColor(used: string[]): string {
  const counts = TAG_PALETTE.map(({ hex }) => used.filter((color) => color === hex).length);
  return TAG_PALETTE[counts.indexOf(Math.min(...counts))].hex;
}

/** The colors of a tag's chip, both #RRGGBB */
export interface ChipColors {
  /** What the chip is filled with */
  background: string;
  /** Its text and icons */
  text: string;
}

/** The chip of a tag with the color `hex`: its hue as a pale tint with dark text, or the other way around on a dark screen. The text is always readable. */
export function chipColors(hex: string, dark: boolean): ChipColors {
  const { chroma, hue } = toOklch(parseTagColor(hex) ?? DEFAULT_TAG_COLOR);
  return dark
    ? { background: fromOklch(0.36, chroma * 0.45, hue), text: fromOklch(0.92, chroma * 0.35, hue) }
    : { background: fromOklch(0.91, chroma * 0.4, hue), text: fromOklch(0.36, chroma * 0.6, hue) };
}

/** `hex` in OKLCH, where the same lightness looks equally light in every hue */
function toOklch(hex: string): { chroma: number; hue: number } {
  const [r, g, b] = [1, 3, 5].map((at) => {
    const value = parseInt(hex.slice(at, at + 2), 16) / 255;
    return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  });
  const l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
  const m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
  const s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
  const labA = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s;
  const labB = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s;
  return { chroma: Math.hypot(labA, labB), hue: Math.atan2(labB, labA) };
}

/** The #RRGGBB of an OKLCH color, less colorful if a screen can't show it, since clipping would change its lightness */
function fromOklch(lightness: number, chroma: number, hue: number): string {
  let shown = chroma;
  let rgb = toLinearRgb(lightness, shown, hue);
  for (let i = 0; i < 40 && rgb.some((value) => value < 0 || value > 1); i++) {
    shown *= 0.9;
    rgb = toLinearRgb(lightness, shown, hue);
  }
  return '#' + rgb.map((value) => {
    const clipped = Math.min(1, Math.max(0, value));
    const encoded = clipped <= 0.0031308 ? 12.92 * clipped : 1.055 * clipped ** (1 / 2.4) - 0.055;
    return Math.round(encoded * 255).toString(16).padStart(2, '0');
  }).join('').toUpperCase();
}

/** An OKLCH color's red, green and blue before gamma; outside 0 to 1 if a screen can't show it */
function toLinearRgb(lightness: number, chroma: number, hue: number): number[] {
  const a = chroma * Math.cos(hue);
  const b = chroma * Math.sin(hue);
  const l = (lightness + 0.3963377774 * a + 0.2158037573 * b) ** 3;
  const m = (lightness - 0.1055613458 * a - 0.0638541728 * b) ** 3;
  const s = (lightness - 0.0894841775 * a - 1.291485548 * b) ** 3;
  return [
    4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
    -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
    -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
  ];
}
