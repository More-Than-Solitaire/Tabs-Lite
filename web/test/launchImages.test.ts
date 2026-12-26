import { readdirSync, readFileSync } from 'node:fs';
import { expect, it } from 'vitest';
import { LAUNCH_BACKGROUNDS, LAUNCH_FOLDER, LAUNCH_IMAGES } from '../src/model/launchImages';

const folder = new URL(`../public/${LAUNCH_FOLDER}/`, import.meta.url);

it('has a file of exactly the right size for every screen, and no others', () => {
  for (const { file, width, height } of LAUNCH_IMAGES) {
    const png = readFileSync(new URL(file, folder));
    expect([png.readUInt32BE(16), png.readUInt32BE(20)], file).toEqual([width, height]);
  }
  expect(readdirSync(folder).sort()).toEqual(LAUNCH_IMAGES.map((i) => i.file).sort());
});

it('has one image for each screen, direction and theme', () => {
  expect(new Set(LAUNCH_IMAGES.map((i) => i.media)).size).toBe(LAUNCH_IMAGES.length);
});

it("has the page's background, so it doesn't flash as the page appears", () => {
  const css = readFileSync(new URL('../src/style.css', import.meta.url), 'utf8');
  const backgrounds = [...css.matchAll(/--bg: (#\w+);/g)].map((m) => m[1]);
  expect(backgrounds[0]).toBe(LAUNCH_BACKGROUNDS.light);
  expect(backgrounds[1]).toBe(LAUNCH_BACKGROUNDS.dark);
});
