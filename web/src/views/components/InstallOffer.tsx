import { useMemo, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { installOffer, isIosBrowser } from '../../model/install';
import { getLibrary } from '../../store/library';
import { canPromptInstall, isInstalled, promptInstall } from '../../store/install';
import { isAndroid } from '../links';
import { appBannerDismissed } from './AppBanner';

const DISMISSED_KEY = 'tabslite:installOfferDismissed';

/** Read as the page loads, so dismissing the Android app's banner doesn't bring up this offer in its place */
const appBannerDismissedBefore = appBannerDismissed();

function wasDismissed(): boolean {
  try {
    return localStorage.getItem(DISMISSED_KEY) === '1';
  } catch {
    return false;
  }
}

/** Offers to install the site to someone who has a few favorites, until they dismiss it (see `installOffer`). */
export function InstallOffer({ path }: { path: string }) {
  const { isPlus } = useAccount();
  const [dismissed, setDismissed] = useState(wasDismissed);
  // decided as each page opens: appearing later would push down what's being read
  const offer = useMemo(
    () =>
      installOffer({
        installed: isInstalled(),
        dismissed,
        isPlus,
        favorites: getLibrary().favorites.entries.length,
        path,
        canPrompt: canPromptInstall(),
        ios: isIosBrowser(navigator.userAgent, navigator.maxTouchPoints),
        android: isAndroid(),
        appBannerDismissed: appBannerDismissedBefore,
      }),
    [path, dismissed, isPlus],
  );
  if (!offer) return null;

  const dismiss = () => {
    setDismissed(true);
    try {
      localStorage.setItem(DISMISSED_KEY, '1');
    } catch {
      // can't remember it; the offer comes back next visit
    }
  };

  return (
    <aside class="app-banner" aria-label="Install Tabs Lite">
      {offer === 'prompt' ? (
        <>
          <span>Install Tabs Lite to open it like any other app.</span>
          <button
            type="button"
            onClick={() => {
              void promptInstall().catch(() => {});
              dismiss();
            }}
          >
            Install
          </button>
        </>
      ) : (
        <IosInstallSteps isPlus={isPlus} />
      )}
      <button type="button" class="icon-button" aria-label="Dismiss" onClick={dismiss}>
        ✕
      </button>
    </aside>
  );
}

/** How to add the site to an iPhone's or iPad's Home Screen, and what doesn't come along: iOS gives it storage of its own. */
export function IosInstallSteps({ isPlus }: { isPlus: boolean }) {
  return (
    <span>
      Keep Tabs Lite on your Home Screen: tap{' '}
      <svg class="share-icon" viewBox="0 0 24 24" role="img" aria-label="the Share button">
        <path d="M12 15V3m0 0L8 7m4-4 4 4M7 10H5v11h14V10h-2" />
      </svg>{' '}
      Share (it may be in the browser's ••• menu), then Add to Home Screen.{' '}
      {isPlus
        ? 'Sign in again when you open it there, and your favorites and playlists sync to it.'
        : 'It keeps its own favorites. To bring the ones here, use Export on the Playlists page first, then Import in the app.'}
    </span>
  );
}
