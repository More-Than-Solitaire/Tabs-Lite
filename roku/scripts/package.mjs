/** Zips src/ into dist/tabslite-roku-<version>.zip, to sideload on a Roku or upload to the Roku Developer Dashboard. */
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { zipSync } from 'fflate';
import { listFiles, ROOT } from './simulator.mjs';

/** Roku's limit for an app, in bytes */
const MAX_SIZE = 4 * 1024 * 1024;

const src = join(ROOT, 'src');
const manifest = readFileSync(join(src, 'manifest'), 'utf8');
const [major, minor, build] = ['major_version', 'minor_version', 'build_version'].map((key) => new RegExp(`^${key}=(\\d+)`, 'm').exec(manifest)[1]);
const zip = zipSync(Object.fromEntries(listFiles(src).map((path) => [path, readFileSync(join(src, path))])), { level: 9 });
if (zip.length > MAX_SIZE) throw new Error(`The app is ${zip.length} bytes, over Roku's limit of ${MAX_SIZE}`);

const file = join(ROOT, 'dist', `tabslite-roku-${major}.${minor}.${Number(build)}.zip`);
mkdirSync(join(ROOT, 'dist'), { recursive: true });
writeFileSync(file, zip);
console.log(`${file} (${Math.round(zip.length / 1024)} KB)`);
if (/FirebaseApiKey\(\) as string\s+return ""/.test(readFileSync(join(src, 'source/lib/Config.brs'), 'utf8'))) {
  console.log('This build has no accounts or Tabs Lite Pro: FirebaseApiKey in src/source/lib/Config.brs is empty (see RELEASING.md, "Roku").');
}
