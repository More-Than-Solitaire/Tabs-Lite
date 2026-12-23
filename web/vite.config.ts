import preact from '@preact/preset-vite';
import { sentryVitePlugin } from '@sentry/vite-plugin';
import { createHash } from 'node:crypto';
import { readdirSync, readFileSync } from 'node:fs';
import { defineConfig, type Plugin } from 'vite';

/** Whether `output` is only for pages that load it on demand: playlist sync, the TV cast page, moderators' review page, and the full Firestore SDK they share */
function onDemandOnly(output: { type: string; name?: string; moduleIds?: string[] }): boolean {
  if (output.type !== 'chunk') return false;
  if (['livePlaylists', 'TvCastPage', 'ReviewPage'].includes(output.name ?? '')) return true;
  return (output.moduleIds ?? []).some((id) => /@firebase[\\/]firestore[\\/]dist[\\/]index\.esm/.test(id));
}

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
      // only accounts that sync and the TV cast page need the full Firestore SDK; they're saved when first used
      const files = [...built.filter((f) => !onDemandOnly(bundle[f])), ...publicFiles].sort();
      const hash = createHash('sha256');
      for (const f of built) {
        const output = bundle[f];
        hash.update(f).update(output.type === 'chunk' ? output.code : output.source);
      }
      for (const f of publicFiles) hash.update(f).update(readFileSync(`public/${f}`));
      const source = readFileSync('sw/sw.js', 'utf8')
        .replaceAll('self.__VERSION__', JSON.stringify(hash.digest('hex').slice(0, 12)))
        .replaceAll('self.__PRECACHE__', JSON.stringify(files));
      if (source.includes('self.__')) this.error('sw/sw.js has a placeholder that was not filled in');
      this.emitFile({ type: 'asset', fileName: 'sw.js', source });
    },
  };
}

/**
 * Source maps go to Sentry, so its stack traces show the TypeScript, and are deleted before
 * deploying. Only when SENTRY_AUTH_TOKEN is set (CI on master); other builds have no source maps.
 */
const uploadSourceMaps = !!process.env.SENTRY_AUTH_TOKEN;

export default defineConfig({
  build: { sourcemap: uploadSourceMaps ? 'hidden' : false },
  // Hosting serves the search API at /api on the site's own origin; `npm run dev` borrows production's
  server: { proxy: { '/api': { target: 'https://tabslite.com', changeOrigin: true } } },
  plugins: [
    preact(),
    serviceWorker(),
    uploadSourceMaps &&
      sentryVitePlugin({
        org: 'more-than-solitaire',
        project: process.env.SENTRY_PROJECT || 'tabslite-web',
        authToken: process.env.SENTRY_AUTH_TOKEN,
        release: { name: process.env.VITE_RELEASE || undefined },
        sourcemaps: { filesToDeleteAfterUpload: ['dist/**/*.map'] },
        telemetry: false,
      }),
  ],
});
