/** Runs the app, or BrightScript on its own, in a Roku simulator (brs-node), since CI has no Roku. */
import { readdirSync, readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
/** The simulator's engine */
export const brs = require('brs-node');
/** The roku/ folder */
export const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');

/** The simulated Roku: a 1080p streaming stick */
export const DEVICE = {
  developerId: '34c6fceca75e456f25e7e99531e2425c6c1de443',
  friendlyName: 'Tabs Lite test',
  deviceModel: '3810X',
  firmwareVersion: '48G.04E05531A',
  clientId: '6c5bf3a5-b2a5-4918-824d-7691d5c85364',
  RIDA: 'f51ac698-bc60-4409-aae3-8fc3abc025c4',
  countryCode: 'US',
  timeZone: 'US/Eastern',
  locale: 'en_US',
  clockFormat: '12h',
  displayMode: '1080p',
  customFeatures: [],
  localIps: ['127.0.0.1'],
};

/** Every file under `folder`, as paths from it with forward slashes */
export function listFiles(folder) {
  return readdirSync(folder, { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile())
    .map((entry) => relative(folder, join(entry.parentPath, entry.name)).replaceAll('\\', '/'))
    .sort();
}

/** The app's files for the simulator, by path; `replace` maps a path to a function that changes its text */
export function appFiles(replace = {}) {
  const src = join(ROOT, 'src');
  return new Map(
    listFiles(src).map((path) => {
      const bytes = readFileSync(join(src, path));
      return [path, new Blob([replace[path] ? replace[path](bytes.toString('utf8')) : bytes])];
    }),
  );
}
