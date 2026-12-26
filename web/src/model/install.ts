/** What the install offer decides from: the browser, what's installed or dismissed, and the library's size. */
export interface InstallSituation {
  /** Whether the site is running as an installed app, or was installed on this visit */
  installed: boolean;
  /** Whether the offer was dismissed before, which is for good */
  dismissed: boolean;
  /** Whether the account has Pro, so it's worth installing whatever is in the library */
  isPlus: boolean;
  /** How many favorites this browser has */
  favorites: number;
  path: string;
  /** Whether the browser has offered its own install dialog (`beforeinstallprompt`) */
  canPrompt: boolean;
  /** Whether installing is done by hand, from the Share menu (iPhone and iPad) */
  ios: boolean;
  android: boolean;
  /** Whether the Android app's banner had already been dismissed when this visit began */
  appBannerDismissed: boolean;
}

/** How many favorites someone has before they're offered to install the site */
export const FAVORITES_BEFORE_OFFER = 3;

/** The pages the offer shows on: never over a tab, where it would take room from the music */
const OFFER_PATHS = /^\/((favorites|playlists)\/?)?$/;
/** Where Pro accounts are offered it too, as that's where they land after buying it or signing in */
const ACCOUNT_PATH = /^\/account\/?$/;

/**
 * How to offer installing the site: with the browser's dialog, with the steps to do it by hand, or not at all (null).
 * On Android the real app is offered first, so this waits until a visit after that offer was dismissed.
 */
export function installOffer(s: InstallSituation): 'prompt' | 'steps' | null {
  if (s.installed || s.dismissed || (!s.isPlus && s.favorites < FAVORITES_BEFORE_OFFER)) return null;
  if (!OFFER_PATHS.test(s.path) && !(s.isPlus && ACCOUNT_PATH.test(s.path))) return null;
  if (s.android && !s.appBannerDismissed) return null;
  if (s.canPrompt) return 'prompt';
  return s.ios ? 'steps' : null;
}

/** Whether this is a browser on an iPhone or iPad that can add pages to the Home Screen (apps' built-in browsers can't). */
export function isIosBrowser(userAgent: string, maxTouchPoints: number): boolean {
  return isIosDevice(userAgent, maxTouchPoints) && /Safari\//.test(userAgent);
}

/** Whether this is an iPhone or iPad, in any browser or as an installed app. */
export function isIosDevice(userAgent: string, maxTouchPoints: number): boolean {
  // iPads say they're Macs, but no Mac has a touch screen
  return /iPhone|iPad|iPod/.test(userAgent) || (/Macintosh/.test(userAgent) && maxTouchPoints > 1);
}
