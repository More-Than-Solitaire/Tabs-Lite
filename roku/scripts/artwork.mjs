/**
 * Draws the app's images from the Android launcher icon: icons, splash screens and highlights in src/images, and the store
 * poster in store/. Run it after changing the logo; the results are committed. Needs `npx playwright install chromium`.
 */
import { mkdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { chromium } from 'playwright';
import { ROOT } from './simulator.mjs';

/** The brand yellow, dimmed to the 235 per channel Roku allows (broadcast safe) */
const YELLOW = '#EBB328';
const DARK = '#1E1B16';
const res = join(ROOT, '../app/src/main/res/drawable');

/** The paths of a vector drawable, with the `scale` and `translate` of each group kept, filled with `color` */
function svg(name, color) {
  const xml = readFileSync(join(res, `${name}.xml`), 'utf8');
  const body = xml
    .slice(xml.indexOf('>', xml.indexOf('<vector')) + 1, xml.indexOf('</vector>'))
    .replace(/<group([^>]*)>/g, (_, attributes) => {
      const value = (key, fallback) => new RegExp(`android:${key}="([^"]+)"`).exec(attributes)?.[1] ?? fallback;
      return `<g transform="translate(${value('translateX', 0)} ${value('translateY', 0)}) scale(${value('scaleX', 1)} ${value('scaleY', 1)})">`;
    })
    .replaceAll('</group>', '</g>')
    .replace(/<path[^>]*android:pathData="([^"]+)"[^>]*\/>/g, `<path fill="${color}" d="$1"/>`);
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1025.4546 1025.4546" preserveAspectRatio="none">${body}</svg>`;
}

/** A page filled with `background`, with the banner (guitar and name) `share` of its height tall in the middle */
const banner = (background, color, share) => `<body style="margin:0;height:100vh;background:${background};display:grid;place-items:center">
  <style>svg{height:${share * 100}vh;width:${(share * 100 * 16) / 9}vh}</style>${svg('ic_banner_foreground', color)}</body>`;

/** A 9-patch: a rounded box whose black edge pixels say which part stretches */
const ninePatch = (fill, border) => `<body style="margin:0;background:transparent"><canvas id="c" width="42" height="42"></canvas><script>
  const c = document.getElementById('c').getContext('2d');
  c.beginPath(); c.roundRect(3, 3, 36, 36, 10); c.fillStyle = '${fill}'; c.fill();
  if ('${border}') { c.strokeStyle = '${border}'; c.lineWidth = 4; c.stroke(); }
  c.clearRect(0, 0, 42, 1); c.clearRect(0, 0, 1, 42); c.clearRect(0, 41, 42, 1); c.clearRect(41, 0, 1, 42);
  c.fillStyle = '#000'; c.fillRect(16, 0, 10, 1); c.fillRect(0, 16, 1, 10);
</script></body>`;

const images = [
  ['src/images/icon_fhd.png', 540, 405, banner(YELLOW, '#000', 0.92)],
  ['src/images/icon_hd.png', 290, 218, banner(YELLOW, '#000', 0.92)],
  ['src/images/splash_fhd.jpg', 1920, 1080, banner(DARK, YELLOW, 0.7)],
  ['src/images/splash_hd.jpg', 1280, 720, banner(DARK, YELLOW, 0.7)],
  ['src/images/splash_sd.jpg', 720, 480, banner(DARK, YELLOW, 0.7)],
  ['src/images/focus_dark.9.png', 42, 42, ninePatch('#53452A', YELLOW)],
  ['src/images/focus_light.9.png', 42, 42, ninePatch('#E6CD94', '#795900')],
  ['src/images/footprint_dark.9.png', 42, 42, ninePatch('#2B2620', '')],
  ['src/images/footprint_light.9.png', 42, 42, ninePatch('#DDD6CB', '')],
  ['src/images/dot.png', 48, 48, '<body style="margin:0;background:transparent"><div style="width:48px;height:48px;border-radius:50%;background:#fff"></div></body>'],
  ['store/poster.png', 540, 405, banner(YELLOW, '#000', 0.92)],
];
mkdirSync(join(ROOT, 'store'), { recursive: true });
const browser = await chromium.launch();
const page = await browser.newPage();
for (const [path, width, height, html] of images) {
  await page.setViewportSize({ width, height });
  await page.setContent(html);
  await page.screenshot({ path: join(ROOT, path), omitBackground: /\.9\.|dot/.test(path), ...(path.endsWith('.jpg') ? { type: 'jpeg', quality: 88 } : {}) });
}
await browser.close();
