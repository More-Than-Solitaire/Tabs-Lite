import { runsAsApp } from './store/install';

/** The cache whose existence tells the service worker to open the saved app without waiting for the network (sw/sw.js) */
const INSTALLED_CACHE = 'installed-app';
/** The least time between checks for a new release on returning to the installed app, in ms: phones keep it open for days */
const UPDATE_CHECK_MS = 60 * 60 * 1000;
/** How long reloading waits for the new release to be saved, in ms */
const UPDATE_WAIT_MS = 10_000;

/** Whether this browser runs the site's service worker, which only production builds have. */
export const hasServiceWorker = (): boolean => import.meta.env.PROD && 'serviceWorker' in navigator;

/** Registers the service worker that keeps the app itself available offline (production builds only). */
export function registerServiceWorker(): void {
  if (!hasServiceWorker()) return;
  if (runsAsApp()) keepInstalledAppReady();
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch((e: unknown) => console.warn('Service worker registration failed', e));
  });
}

/** Has the installed app open from its saved copy, keep its data, and look for new releases. */
function keepInstalledAppReady() {
  if ('caches' in window) void caches.open(INSTALLED_CACHE).catch(() => {});
  // iOS may otherwise clear saved tabs and playlists when space runs low; it decides by itself, without asking
  void navigator.storage?.persist?.().catch(() => {});
  let checkedAt = Date.now();
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState !== 'visible' || Date.now() - checkedAt < UPDATE_CHECK_MS) return;
    checkedAt = Date.now();
    void navigator.serviceWorker.getRegistration().then((r) => r?.update()).catch(() => {});
  });
}

/** Waits until the service worker has saved the new release, which an installed app opens from; it gives up after a while. */
async function updateServiceWorker(): Promise<void> {
  const registration = await navigator.serviceWorker?.getRegistration();
  if (!registration) return;
  await registration.update();
  const worker = registration.installing ?? registration.waiting;
  if (!worker) return;
  await new Promise<void>((resolve) => {
    setTimeout(resolve, UPDATE_WAIT_MS);
    worker.addEventListener('statechange', () => (worker.state === 'activated' || worker.state === 'redundant') && resolve());
  });
}

/** The script the page started from when it was last reloaded for being outdated */
const RELOADED_KEY = 'tabslite:reloadedFrom';

/**
 * Reloads the page when part of it can't be loaded because the site was deployed since it opened, which removed that part.
 * The browser asks first if the page has unsaved changes.
 */
export function reloadWhenOutdated(): void {
  window.addEventListener('vite:preloadError', () => void reloadIfOutdated());
}

/** Reloads the page if the site now starts from another script than it did */
async function reloadIfOutdated(): Promise<void> {
  const script = document.querySelector('script[type="module"][src]')?.getAttribute('src');
  if (!script) return;
  try {
    // once: something that keeps serving the old page would have it reload forever
    if (sessionStorage.getItem(RELOADED_KEY) === script) return;
    const response = await fetch('/', { cache: 'no-cache' });
    if (!response.ok || (await response.text()).includes(script)) return;
    if (runsAsApp()) await updateServiceWorker();
    sessionStorage.setItem(RELOADED_KEY, script);
  } catch {
    // no connection, or storage is blocked: the page says what couldn't be loaded
    return;
  }
  location.reload();
}
