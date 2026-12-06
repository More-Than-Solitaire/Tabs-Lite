import { useState } from 'preact/hooks';

const PACKAGE = 'com.gbros.tabslite';
const PLAY_STORE_URL = `https://play.google.com/store/apps/details?id=${PACKAGE}`;
const DISMISSED_KEY = 'tabslite:appBannerDismissed';

/**
 * On Android, offers to open this page in the app. The intent URL opens the app if it's installed
 * (it handles https://tabslite.com links) and falls back to the Play Store otherwise.
 */
export function AppBanner() {
  const [dismissed, setDismissed] = useState(() => {
    try {
      return localStorage.getItem(DISMISSED_KEY) === '1';
    } catch {
      return false;
    }
  });

  if (dismissed || !/Android/i.test(navigator.userAgent)) return null;

  const intentUrl =
    `intent://tabslite.com${location.pathname}#Intent;scheme=https;package=${PACKAGE};` +
    `S.browser_fallback_url=${encodeURIComponent(PLAY_STORE_URL)};end`;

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
      <span>Tabs Lite works offline in the Android app.</span>
      <a class="button" href={intentUrl}>
        Open in app
      </a>
      <button type="button" class="icon-button" aria-label="Dismiss" onClick={dismiss}>
        ✕
      </button>
    </aside>
  );
}
