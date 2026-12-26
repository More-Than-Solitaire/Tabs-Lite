/** The images an installed iOS app shows while it starts. iOS only takes one that is exactly the screen's size. */

/** The folder of the images in `public/`, kept apart because the service worker precaches the files next to it */
export const LAUNCH_FOLDER = 'launch';

/** Launch screen backgrounds: the page's `--bg` in each theme (style.css), so the page appears without a flash */
export const LAUNCH_BACKGROUNDS = { light: '#fffbff', dark: '#1e1b16' } as const;

/** Upright iPhone screens, as [width, height, pixel ratio] in CSS px. Their Home Screen doesn't turn. */
const IPHONES = [
  [440, 956, 3], // 16 and 17 Pro Max
  [430, 932, 3], // 14 Pro Max, 15 and 16 Plus, 15 Pro Max
  [428, 926, 3], // 12 and 13 Pro Max, 14 Plus
  [420, 912, 3], // Air
  [414, 896, 3], // XS Max, 11 Pro Max
  [414, 896, 2], // XR, 11
  [402, 874, 3], // 16 Pro, 17, 17 Pro
  [393, 852, 3], // 14 Pro, 15, 15 Pro, 16
  [390, 844, 3], // 12, 13, 14, 16e
  [375, 812, 3], // X, XS, 11 Pro, 12 and 13 mini
  [375, 667, 2], // SE
] as const;

/** Upright iPad screens, in CSS px, all at 2 pixels each */
const IPADS = [
  [1032, 1376], // Pro 13"
  [1024, 1366], // Pro 12.9", Air 13"
  [834, 1210], // Pro 11" since M4
  [834, 1194], // Pro 11"
  [834, 1112], // Air 3
  [820, 1180], // Air 4 and later, iPad 10 and later
  [810, 1080], // iPad 7 to 9
  [744, 1133], // mini 6 and later
] as const;

/** One launch image: its file in `public/launch`, its size in device pixels, and the screens it's for */
export interface LaunchImage {
  file: string;
  width: number;
  height: number;
  /** The screen's device pixels per CSS px */
  scale: number;
  theme: keyof typeof LAUNCH_BACKGROUNDS;
  media: string;
}

function image(width: number, height: number, scale: number, landscape: boolean, theme: LaunchImage['theme']): LaunchImage {
  const [w, h] = (landscape ? [height, width] : [width, height]).map((px) => px * scale);
  return {
    file: `${w}x${h}-${theme}.png`,
    width: w,
    height: h,
    scale,
    theme,
    // iOS gives an upright screen's width and height whichever way it's turned
    media: `(device-width: ${width}px) and (device-height: ${height}px) and (-webkit-device-pixel-ratio: ${scale}) and (orientation: ${landscape ? 'landscape' : 'portrait'}) and (prefers-color-scheme: ${theme})`,
  };
}

/** Every launch image, in both themes; iPads' also for a screen on its side. */
export const LAUNCH_IMAGES: LaunchImage[] = (['light', 'dark'] as const).flatMap((theme) => [
  ...IPHONES.map(([w, h, scale]) => image(w, h, scale, false, theme)),
  ...IPADS.flatMap(([w, h]) => [image(w, h, 2, false, theme), image(w, h, 2, true, theme)]),
]);
