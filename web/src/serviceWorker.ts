/** Registers the service worker that keeps the app itself available offline (production builds only). */
export function registerServiceWorker(): void {
  if (!import.meta.env.PROD || !('serviceWorker' in navigator)) return;
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch((e: unknown) => console.warn('Service worker registration failed', e));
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
    sessionStorage.setItem(RELOADED_KEY, script);
  } catch {
    // no connection, or storage is blocked: the page says what couldn't be loaded
    return;
  }
  location.reload();
}
