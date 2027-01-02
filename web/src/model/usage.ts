/**
 * The anonymous usage metrics the site records, as plain functions (the app's `UsageMetrics` and
 * `UsageReporter`): when to report that the site was used, the settings to report with it, and
 * how many playlists and tabs someone keeps. Only counts and setting values, never names or IDs.
 */
import type { SongTag } from './tags';
import type { Preferences } from '../store/settings';
import type { PlaylistLibrary } from './playlists';

export type UsagePeriod = 'day' | 'month';

type Attributes = Record<string, string | number | boolean>;

/** A UTC day as `YYYY-MM-DD`, the same days and months as Sentry's */
export function utcDay(now: Date): string {
  return now.toISOString().slice(0, 10);
}

/**
 * Which `app.active` samples to send on [today]: none if it was already reported today, the day,
 * and the month too if it's the first report this month
 */
export function duePeriods(lastDay: string | null, today: string): UsagePeriod[] {
  if (lastDay === today) return [];
  return lastDay?.slice(0, 7) === today.slice(0, 7) ? ['day'] : ['day', 'month'];
}

/**
 * The operating system the browser runs on, named as Sentry names the apps' (`os.name`), or `Other`. iPads are `iOS`,
 * as in the app.
 */
export function osName(userAgent: string, maxTouchPoints: number): string {
  if (/iPhone|iPad|iPod/.test(userAgent)) return 'iOS';
  // iPads say they're Macs, but no Mac has a touch screen
  if (/Macintosh|Mac OS X/.test(userAgent)) return maxTouchPoints > 1 ? 'iOS' : 'macOS';
  if (/Windows/.test(userAgent)) return 'Windows';
  // these two also say Linux, and some TVs say Android
  if (/Tizen|SMART-TV|SmartTV|Web0S|webOS/i.test(userAgent)) return 'TV';
  if (/Android/.test(userAgent)) return 'Android';
  if (/CrOS/.test(userAgent)) return 'ChromeOS';
  if (/Linux|X11/.test(userAgent)) return 'Linux';
  return 'Other';
}

/** Whether a script or a search engine's crawler is running the browser, so nobody is using the site */
export function isRobot(userAgent: string, webdriver: boolean): boolean {
  // not any word ending in "bot": Cubot makes phones
  return webdriver || /HeadlessChrome|bot[/-]|crawler|spider/i.test(userAgent);
}

/** The settings as `app.active` attributes, named as in the app where they're the same setting */
export function settingsAttributes(p: Preferences): Attributes {
  return {
    'setting.theme': p.theme,
    'setting.font_style': p.fontStyle,
    'setting.compact_spacing': p.compactSpacing,
    'setting.song_columns': p.songColumns,
    'setting.fit_song_on_page': p.fitSongOnPage,
    'setting.tab_view_mode': p.tabViewMode,
    'setting.instrument': p.instrument,
    'setting.chord_notation': p.chordNotation,
    'setting.use_flats': p.useFlats,
    'setting.pin_chords': p.pinChords,
    'setting.pin_chords_landscape': p.pinChordsLandscape,
    'setting.pinned_chord_columns': p.pinnedChordColumns?.toString() ?? 'auto',
    'setting.page_turner_mode': p.pageTurnerMode,
    'setting.chord_simplify_level': p.simplifyLevel,
    'setting.chord_simplify_custom': p.simplifyCustom,
    'setting.chord_tuning_changed': Object.keys(p.chordTunings).length > 0,
    'setting.favorites_sort': p.favoritesSort,
    'setting.popular_sort': p.popularSort,
    'setting.playlist_sort': p.playlistsSort,
  };
}

export interface LibraryStats {
  /** `library.*` distributions, one sample each */
  totals: Record<'playlists' | 'playlists_with_description' | 'playlist_tabs' | 'favorites' | 'tags' | 'tagged_tabs', number>;
  /** One `library.playlist.tabs` sample per playlist */
  playlists: { kind: 'favorites' | 'playlist'; tabs: number; hasDescription: boolean }[];
}

/** At most this many playlists are reported one by one */
const MAX_REPORTED_PLAYLISTS = 100;

export function libraryStats(library: PlaylistLibrary, tags: readonly SongTag[]): LibraryStats {
  const own = library.playlists;
  return {
    totals: {
      playlists: own.length,
      playlists_with_description: own.filter((p) => p.description.trim() !== '').length,
      playlist_tabs: own.reduce((sum, p) => sum + p.entries.length, 0),
      favorites: library.favorites.entries.length,
      tags: tags.length,
      tagged_tabs: new Set(tags.flatMap((t) => t.entries.map((e) => e.tabId))).size,
    },
    playlists: [
      // Favorites has no description of its own
      { kind: 'favorites' as const, tabs: library.favorites.entries.length, hasDescription: false },
      ...own.map((p) => ({ kind: 'playlist' as const, tabs: p.entries.length, hasDescription: p.description.trim() !== '' })),
    ].slice(0, MAX_REPORTED_PLAYLISTS),
  };
}

/**
 * Where a tab was opened from (the app's `TabSource` values), by the page shown before it (a
 * `routeName`) or the playlist it was opened in
 */
export function tabSource(previousScreen: string | null, playlistId: string | null, favoritesId: string): string {
  if (playlistId) return playlistId === favoritesId ? 'favorites' : 'playlist';
  switch (previousScreen) {
    case null:
      return 'link';
    case '/search':
    case '/saved-search/:id':
    case '/song/:id':
    case '/artist/:id':
      return 'search';
    case '/':
    case '/songs':
    case '/artists':
      return 'browse';
    case '/tab/:id':
      return 'version';
    case '/favorites':
      return 'favorites';
    case '/playlist/:id':
      return 'playlist';
    case '/responses':
      return 'review_response';
    case '/create':
    case '/create/tab':
      return 'created';
    default:
      return 'other';
  }
}

/** A rough count of ratings, so the attribute has few values (the app's buckets) */
export function votesBucket(votes: number): string {
  if (votes <= 0) return '0';
  if (votes < 10) return '1-9';
  if (votes < 100) return '10-99';
  if (votes < 1000) return '100-999';
  return '1000+';
}

/** How a rating relates to the user's earlier one */
export function ratingChange(stars: number, previous: number | null): 'new' | 'same' | 'changed' {
  if (previous == null) return 'new';
  return previous === stars ? 'same' : 'changed';
}
