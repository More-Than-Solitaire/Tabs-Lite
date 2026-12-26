/*
 * Tabs Lite service worker: keeps the app itself (HTML, scripts, styles, icons) available offline.
 * Tabs and chord diagrams are saved separately, in IndexedDB, by the app. The build (vite.config.ts)
 * fills in the version and the list of files to precache.
 */
const VERSION = self.__VERSION__;
const PRECACHE = self.__PRECACHE__;
const CACHE = `tabslite-${VERSION}`;
/** A cache that's only there once the site has run as an installed app (src/serviceWorker.ts makes it) */
const INSTALLED = 'installed-app';
/** How long a page load waits for the network before using the cached app. */
const NAVIGATION_TIMEOUT_MS = 1000;

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(CACHE)
      // `reload` skips the browser's HTTP cache, which may still hold the previous release's page
      .then((cache) => cache.addAll(['/', ...PRECACHE.map((file) => `/${file}`)].map((url) => new Request(url, { cache: 'reload' }))))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      // the release before this one stays, for pages still open that load more of it; keys() is oldest first
      .then((keys) => Promise.all(keys.filter((key) => key.startsWith('tabslite-') && key !== CACHE).slice(0, -1).map((key) => caches.delete(key))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener('fetch', (event) => {
  const request = event.request;
  if (request.method !== 'GET') return;
  const url = new URL(request.url);
  // Firestore, Firebase Auth and other services handle their own requests
  if (url.origin !== self.location.origin) return;
  // Firebase Auth's handler pages, App Links verification and the read-only API (/api/, served by a
  // function) must always come from the network
  if (url.pathname.startsWith('/__/') || url.pathname.startsWith('/.well-known/') || url.pathname.startsWith('/api/')) return;

  if (request.mode === 'navigate') {
    event.respondWith(navigation(request));
  } else {
    event.respondWith(cacheFirst(request));
  }
});

/**
 * Every path is the same single-page app, so any page works offline from the cached `/`. That copy is
 * saved only on install, with the files it needs: one saved while browsing could be another page (/cast),
 * or point at a new release's files before they're saved.
 */
async function navigation(request) {
  const cache = await caches.open(CACHE);
  // an installed app opens at once, and the browser's own check for a new sw.js gets the next launch the new release
  const installed = (await caches.has(INSTALLED)) && (await cache.match('/'));
  if (installed) return installed;
  // `no-cache` asks Hosting whether the page changed rather than trusting the browser's HTTP cache:
  // an old copy of the page points at scripts the last deploy removed, and would load blank
  const network = fetch(request.url, { cache: 'no-cache', credentials: 'same-origin', redirect: 'manual' });
  const timeout = new Promise((resolve) => setTimeout(resolve, NAVIGATION_TIMEOUT_MS));
  try {
    const response = await Promise.race([network, timeout]);
    if (response) return response;
  } catch {
    // offline: fall through to the cached app
  }
  return (await cache.match('/')) || network;
}

/** Built files have content hashes in their names, so a cached copy never goes stale. */
async function cacheFirst(request) {
  const cache = await caches.open(CACHE);
  const cached = (await cache.match(request)) || (await caches.match(request));
  if (cached) return cached;
  const response = await fetch(request);
  // A file that's no longer deployed comes back as the app's page (Hosting rewrites every missing
  // path to index.html), which mustn't be saved as that file
  const isPage = response.headers.get('content-type')?.startsWith('text/html');
  if (response.ok && !isPage && new URL(request.url).pathname.startsWith('/assets/')) cache.put(request, response.clone());
  return response;
}
