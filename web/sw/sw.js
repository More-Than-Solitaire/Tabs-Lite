/*
 * Tabs Lite service worker: keeps the app itself (HTML, scripts, styles, icons) available offline.
 * Tabs and chord diagrams are saved separately, in IndexedDB, by the app. It also shows the notifications about
 * reviewed tabs and fixes. The build (vite.config.ts)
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

/** What the page and this worker tell each other (src/data/reviewNotifications.ts has the same names) */
const SHARED_CACHE = 'review-notifications';
/** Holds the ID of the account whose answers may be shown */
const ACCOUNT_ENTRY = '/__/account';
/** Exists once an answer arrived that the page hasn't fetched yet; also what open pages are sent then */
const ARRIVED_ENTRY = '/__/arrived';

self.addEventListener('push', (event) => event.waitUntil(onPush(event)));

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  event.waitUntil(openPath(event.notification.data?.path ?? '/'));
});

/** Shows what moderators answered. Every push has to show something, or the browser says so itself and may end the subscription. */
async function onPush(event) {
  let answer = {};
  try {
    answer = event.data.json().data ?? {};
  } catch {
    // not one of ours: shown as below
  }
  let shared = null;
  let uid = null;
  try {
    // not created here, as the page deletes it on signing out
    if (await caches.has(SHARED_CACHE)) shared = await caches.open(SHARED_CACHE);
    uid = (await (await shared?.match(ACCOUNT_ENTRY))?.text()) || null;
  } catch {
    // storage is blocked, so it can't tell whose answer it is
  }
  if (answer.type !== 'review' || !answer.tabId || !uid || answer.uid !== uid) {
    // someone else may be using this browser now, so it doesn't say what the answer is or about which tab
    return self.registration.showNotification('Tabs Lite', {
      body: 'Moderators answered an account that isn’t signed in here.',
      icon: '/icon-192.png',
      tag: 'review-other-account',
      silent: true,
    });
  }
  const { title, body } = reviewMessage(answer);
  await self.registration.showNotification(title, {
    body,
    icon: '/icon-192.png',
    tag: `review-${answer.tabId}`,
    renotify: true,
    data: { path: `/tab/${encodeURIComponent(answer.tabId)}` },
  });
  await shared.put(ARRIVED_ENTRY, new Response('')).catch(() => {});
  for (const page of await self.clients.matchAll({ type: 'window' })) page.postMessage(ARRIVED_ENTRY);
}

/** The notification for an answer: what was decided, then the song, as only the start shows until it's expanded. */
function reviewMessage({ kind, decision, newVersion, songName, artistName, reason, summary }) {
  const approved = decision === 'approve';
  const isNewVersion = approved && newVersion === 'true';
  const what = kind === 'fix' || isNewVersion ? 'fix' : 'tab';
  let title = approved ? `Your ${what} was approved` : `Your ${what} wasn’t approved`;
  let meaning = reason || 'You can change it and submit it again.';
  if (isNewVersion) {
    title = 'Your fix is now its own version';
    meaning = 'Everyone can find it in search next to the original, which stays as it was.';
  } else if (approved) {
    meaning = kind === 'fix' ? 'Everyone sees it now.' : 'Everyone can find it in search now.';
  }
  const song = [songName, artistName].filter(Boolean).join(' by ');
  const lines = [song && (approved ? `${song}.` : song), meaning, what === 'fix' && summary && `You changed: ${summary}`];
  return { title, body: lines.filter(Boolean).join('\n') };
}

/** Goes to the site's page at `path`, in the window that has it open if there is one: another could have unsaved changes. */
async function openPath(path) {
  const pages = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
  const open = pages.find((page) => new URL(page.url).pathname.replace(/(.)\/$/, '$1') === path);
  return open ? open.focus() : self.clients.openWindow(path);
}
