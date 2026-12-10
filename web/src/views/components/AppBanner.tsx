import { useState } from 'preact/hooks';
import { useLocation } from '../../router';

const PACKAGE = 'com.gbros.tabslite';
export const PLAY_STORE_URL = `https://play.google.com/store/apps/details?id=${PACKAGE}`;
const DISMISSED_KEY = 'tabslite:appBannerDismissed';

export const isAndroid = () => /Android/i.test(navigator.userAgent);

/**
 * An Android intent URL that opens `path` in the app if it's installed (it handles
 * https://tabslite.com links) and falls back to the Play Store otherwise.
 */
export function openInAppUrl(path: string): string {
  return `intent://tabslite.com${path}#Intent;scheme=https;package=${PACKAGE};` + `S.browser_fallback_url=${encodeURIComponent(PLAY_STORE_URL)};end`;
}

/** On Android, offers to open this page in the app. The home page makes its own offer, so not there. */
export function AppBanner() {
  const { pathname } = useLocation();
  const [dismissed, setDismissed] = useState(() => {
    try {
      return localStorage.getItem(DISMISSED_KEY) === '1';
    } catch {
      return false;
    }
  });

  if (dismissed || !isAndroid() || pathname === '/') return null;

  const dismiss = () => {
    setDismissed(true);
    try {
      localStorage.setItem(DISMISSED_KEY, '1');
    } catch {
      // can't remember it; the banner comes back next visit
    }
  };

  return (
    <aside class="app-banner">
      <span>Tabs Lite is also an Android app.</span>
      <a class="button" href={openInAppUrl(location.pathname)}>
        Open in app
      </a>
      <button type="button" class="icon-button" aria-label="Dismiss" onClick={dismiss}>
        ✕
      </button>
    </aside>
  );
}
