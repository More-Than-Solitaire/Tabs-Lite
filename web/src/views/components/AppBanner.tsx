import { useState } from 'preact/hooks';
import { useLocation } from '../../router';
import { isAndroid, openInAppUrl } from '../links';

const DISMISSED_KEY = 'tabslite:appBannerDismissed';

/** Whether the banner was dismissed, now or on an earlier visit. */
export function appBannerDismissed(): boolean {
  try {
    return localStorage.getItem(DISMISSED_KEY) === '1';
  } catch {
    return false;
  }
}

/** On Android, offers to open this page in the app. The home page makes its own offer, so not there. */
export function AppBanner() {
  const { pathname, search } = useLocation();
  const [dismissed, setDismissed] = useState(appBannerDismissed);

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
      <a class="button" href={openInAppUrl(pathname + search)}>
        Open in app
      </a>
      <button type="button" class="icon-button" aria-label="Dismiss" onClick={dismiss}>
        ✕
      </button>
    </aside>
  );
}
