import preact from '@preact/preset-vite';
import { createHash } from 'node:crypto';
import { readdirSync, readFileSync } from 'node:fs';
import { defineConfig, type Plugin } from 'vite';

/**
 * Builds `sw.js` from `sw/sw.js`, filling in every built file and public file to precache, and a
 * version that changes whenever any of them does, so a deploy replaces the old cache.
 */
function serviceWorker(): Plugin {
  return {
    name: 'tabslite-service-worker',
    apply: 'build',
    generateBundle(_, bundle) {
      // .well-known must always come from Hosting; index.html is precached as `/`
      const publicFiles = readdirSync('public').filter((f) => !f.startsWith('.'));
      const built = Object.keys(bundle).filter((f) => !f.endsWith('.map') && f !== 'index.html');
      const files = [...built, ...publicFiles].sort();
      const hash = createHash('sha256');
      for (const f of built) {
        const output = bundle[f];
        hash.update(f).update(output.type === 'chunk' ? output.code : output.source);
      }
      for (const f of publicFiles) hash.update(f).update(readFileSync(`public/${f}`));
      const source = readFileSync('sw/sw.js', 'utf8')
        .replace('self.__VERSION__', JSON.stringify(hash.digest('hex').slice(0, 12)))
        .replace('self.__PRECACHE__', JSON.stringify(files));
      this.emitFile({ type: 'asset', fileName: 'sw.js', source });
    },
  };
}

export default defineConfig({
  plugins: [preact(), serviceWorker()],
});
