// Draws the installed iOS app's launch images into public/launch/, for the screens in src/model/launchImages.ts.
// Run it after changing those or the icon, and commit the result:
//   npm run launch-images
import { mkdir, readFile, rm } from 'node:fs/promises';
import { chromium } from 'playwright';
import { LAUNCH_BACKGROUNDS, LAUNCH_FOLDER, LAUNCH_IMAGES } from '../src/model/launchImages.ts';

const OUT = `public/${LAUNCH_FOLDER}`;
/** The icon's size on the launch screen, in CSS px */
const ICON_SIZE = 112;

const icon = `data:image/png;base64,${(await readFile('public/icon-512.png')).toString('base64')}`;
await rm(OUT, { recursive: true, force: true });
await mkdir(OUT, { recursive: true });
const browser = await chromium.launch();
try {
  const page = await browser.newPage();
  for (const { file, width, height, scale, theme } of LAUNCH_IMAGES) {
    const size = ICON_SIZE * scale;
    await page.setViewportSize({ width, height });
    await page.setContent(
      `<body style="margin:0;height:100vh;display:grid;place-items:center;background:${LAUNCH_BACKGROUNDS[theme]}">
        <img src="${icon}" width="${size}" height="${size}" style="border-radius:22.5%">`,
    );
    await page.screenshot({ path: `${OUT}/${file}` });
  }
} finally {
  await browser.close();
}
console.log(`${LAUNCH_IMAGES.length} launch images in web/${OUT}/`);
