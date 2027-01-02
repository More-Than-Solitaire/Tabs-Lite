/**
 * Anonymous usage metrics (the app's `UsageMetrics`): which pages are viewed, where tabs are opened
 * from, and once a day that the site was used, with the settings (and once a month how many
 * playlists and tabs someone keeps). Nothing is sent unless Sentry is on (see `sentry.ts`).
 */
import { getAccount, whenPlusKnown } from './account/account';
import { routeName } from './model/errors';
import { FAVORITES_ID, isFavorite } from './model/playlists';
import { duePeriods, isRobot, libraryStats, osName, settingsAttributes, tabSource, utcDay, type UsagePeriod } from './model/usage';
import { countMetric, recordMetric, type Outcome } from './sentry';
import { RECENTLY_PLAYED_ID } from './model/searchDefinition';
import { getLibrary } from './store/library';
import { getSavedSearches } from './store/savedSearches';
import { getTags } from './store/tags';
import { getSavedTabs } from './store/offline';
import { loadPreferences } from './store/settings';
import { proSettingsInUse, proSource } from './account/proMetrics';

const LAST_REPORTED_KEY = 'tabslite:usageReportedDay';

let currentPath: string | null = null;
let currentScreen: string | null = null;
let previousScreen: string | null = null;

function onLocationChange() {
  if (location.pathname === currentPath) return;
  currentPath = location.pathname;
  previousScreen = currentScreen;
  currentScreen = routeName(location.pathname);
  countMetric('screen.viewed', { screen: currentScreen });
}

/** Start recording page views, and report the day's use once the account is known */
export function startUsageMetrics(): void {
  onLocationChange();
  // these fire before the new page renders, so a tab page sees the page it was opened from
  addEventListener('popstate', onLocationChange);
  addEventListener('locationchange', onLocationChange);

  if (isRobot(navigator.userAgent, navigator.webdriver)) return;
  // the day is reported once, so not before it's known whether they have Pro
  void whenPlusKnown().then(() => {
    setTimeout(reportUsage, 5000);
    // a tab left open since another day
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'visible') reportUsage();
    });
  });
}

/** Send `app.active` for the day (and the month), unless it was already sent today */
function reportUsage(): void {
  const today = utcDay(new Date());
  let periods: UsagePeriod[];
  try {
    periods = duePeriods(localStorage.getItem(LAST_REPORTED_KEY), today);
    if (!periods.length) return;
    localStorage.setItem(LAST_REPORTED_KEY, today);
  } catch {
    // without storage every page load would count as a new day
    return;
  }

  const account = getAccount();
  const preferences = loadPreferences();
  const attributes = {
    app_platform: 'web',
    'os.name': osName(navigator.userAgent, navigator.maxTouchPoints),
    signed_in: account.user != null,
    pro: account.isPlus,
    pro_source: proSource(account),
    installed: matchMedia('(display-mode: standalone)').matches,
    ...settingsAttributes(preferences),
  };
  for (const period of periods) countMetric('app.active', { ...attributes, period });
  proSettingsInUse(preferences);

  if (periods.includes('month')) {
    const stats = libraryStats(getLibrary(), getTags());
    recordMetric('library.saved_searches', getSavedSearches().filter((s) => s.id !== RECENTLY_PLAYED_ID).length, undefined);
    for (const [name, value] of Object.entries(stats.totals)) recordMetric(`library.${name}`, value, undefined);
    for (const playlist of stats.playlists) {
      recordMetric('library.playlist.tabs', playlist.tabs, undefined, { kind: playlist.kind, has_description: playlist.hasDescription });
    }
  }
}

/** The tab screen's More menu's items, with the app's names (`UsageMetrics.TabMenuItem`) where it has the same */
export type TabMenuItem = 'playlists' | 'share' | 'view_mode' | 'key_calculator' | 'text_and_layout' | 'print' | 'export' | 'edit' | 'reload' | 'publish' | 'submit_for_review' | 'take_back' | 'feedback';

/** The user picked `item` in the tab screen's More menu, whether or not they go on to use what it opens */
export function tabMenuItemPicked(item: TabMenuItem): void {
  countMetric('tab.menu.picked', { item });
}

/** An export of `what` to a file ended, e.g. a tab to a `format` of `TabFileFormat` */
export function exportFinished(what: 'tab', format: string, outcome: Outcome): void {
  countMetric('export', { what, format, outcome });
}

/** What's known about a tab as it's opened, as `tab.opened` attributes */
export type TabOpenContext = {
  source: string;
  cached: boolean;
  in_favorites: boolean;
  in_playlist: boolean;
  in_library: boolean;
};

/**
 * Where the tab with [tabId] was opened from (the playlist it's opened in, or the page before it),
 * whether it was saved on this device, and which of the user's lists it's in
 */
export async function tabOpenContext(tabId: string, playlistId: string | null): Promise<TabOpenContext> {
  const library = getLibrary();
  const inFavorites = isFavorite(library, tabId);
  const inPlaylist = library.playlists.some((p) => p.entries.some((e) => e.tabId === tabId));
  let cached = false;
  try {
    cached = (await getSavedTabs([tabId])).has(tabId);
  } catch {
    // IndexedDB unavailable: nothing is saved
  }
  return {
    source: tabSource(previousScreen, playlistId, FAVORITES_ID),
    cached,
    in_favorites: inFavorites,
    in_playlist: inPlaylist,
    in_library: inFavorites || inPlaylist,
  };
}
