import { useLocation } from '../../router';
import { hasFlag, useDismissed } from '../../store/flags';
import { runsAsApp } from '../../store/install';
import { isAndroid, openInAppUrl } from '../links';

const DISMISSED_KEY = 'tabslite:appBannerDismissed';

/** Whether the banner was dismissed, now or on an earlier visit. */
export const appBannerDismissed = (): boolean => hasFlag(DISMISSED_KEY);

/** On Android, offers to open this page in the app. The home page makes its own offer, so not there, nor in the installed web app. */
export function AppBanner() {
  const { pathname, search } = useLocation();
  const [dismissed, dismiss] = useDismissed(DISMISSED_KEY);

  if (dismissed || !isAndroid() || runsAsApp() || pathname === '/') return null;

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
