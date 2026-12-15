/*
 * Tabs Lite service worker: keeps the app itself (HTML, scripts, styles, icons) available offline.
 * Tabs and chord diagrams are saved separately, in IndexedDB, by the app. The build (vite.config.ts)
 * fills in the version and the list of files to precache.
 */
const VERSION = self.__VERSION__;
const PRECACHE = self.__PRECACHE__;
const CACHE = `tabslite-${VERSION}`;
/** How long a page load waits for the network before using the cached app. */
const NAVIGATION_TIMEOUT_MS = 4000;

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
      .then((keys) => Promise.all(keys.filter((key) => key.startsWith('tabslite-') && key !== CACHE).map((key) => caches.delete(key))))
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

/** Every path is the same single-page app, so any page works offline from the cached `/`. */
async function navigation(request) {
  const cache = await caches.open(CACHE);
  // `no-cache` asks Hosting whether the page changed rather than trusting the browser's HTTP cache:
  // an old copy of the page points at scripts the last deploy removed, and would load blank
  const network = fetch(request.url, { cache: 'no-cache', credentials: 'same-origin', redirect: 'manual' }).then((response) => {
    // only the page itself: opening /icon.png or /robots.txt directly must not replace the app shell
    if (response.ok && (response.headers.get('content-type') || '').includes('text/html')) cache.put('/', response.clone());
    return response;
  });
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
  const cached = await cache.match(request);
  if (cached) return cached;
  const response = await fetch(request);
  // A file that's no longer deployed comes back as the app's page (Hosting rewrites every missing
  // path to index.html), which mustn't be saved as that file
  const isPage = response.headers.get('content-type')?.startsWith('text/html');
  if (response.ok && !isPage && new URL(request.url).pathname.startsWith('/assets/')) cache.put(request, response.clone());
  return response;
}
