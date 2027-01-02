import { autoscrollSliderFor, DEFAULT_AUTOSCROLL_SPEED } from '../model/autoscroll';
import { CHORD_NOTATIONS, type ChordNotation } from '../model/chord';
import { INSTRUMENTS, type ChordInstrument, type StringInstrument } from '../model/chordInstruments';
import { NO_CUSTOMIZATION, ORIGINAL_LEVEL, QUALITIES, type ChordCustomization, type ChordQuality } from '../model/chordSimplify';
import type { ChordFollowCalibration } from '../model/chordTemplate';
import { isObject } from '../model/parse';
import { FAVORITES_SORTS, POPULAR_SORTS, type PopularSortBy, type SortBy } from '../model/sortBy';
import { SONG_COLUMNS, type SongColumns } from '../model/songColumns';
import { TAB_VIEW_MODES, type TabViewMode } from '../model/tabViewMode';
import { stored } from './stored';

/** Settings remembered per tab, like the app does (#209). */
export interface TabSettings {
  transpose: number;
  /** The text size chosen for this tab; missing means the default for the screen (`defaultFontSize`). */
  fontSize?: number;
  /** The autoscroll slider's position, 0 (no movement) to 1 (fastest), as in the app */
  autoscrollSpeed: number;
}

/** Chord diagrams: stringed instruments' shapes come from Firestore, piano voicings are computed. */
export type { ChordInstrument };

const THEMES = ['system', 'light', 'dark'] as const;
export type Theme = (typeof THEMES)[number];
/** Not `mono`, which was once the default and stored without the user choosing it, so it's read as the default. */
const FONT_STYLES = ['modern', 'monospace'] as const;
export type FontStyle = (typeof FONT_STYLES)[number];
const PAGE_TURNER_MODES = ['off', 'autoscroll', 'pageDown', 'lineDown'] as const;
/** What arrow/PageDown keys (and the Bluetooth page turners that send them) do in the tab view. */
export type PageTurnerMode = (typeof PAGE_TURNER_MODES)[number];
const AUTOSCROLL_MODES = ['Timed', 'FollowChords'] as const;
/** How autoscroll moves, by the app's names: at a set speed, or following the chords played (Smart Scroll, which needs an account) */
export type AutoscrollMode = (typeof AUTOSCROLL_MODES)[number];
const PLAYLISTS_SORTS = ['name', 'dateCreated', 'dateModified'] as const;
/** How the list of playlists is sorted; the dates are fields of `Playlist` */
export type PlaylistsSortBy = (typeof PLAYLISTS_SORTS)[number];

/** Settings shared by all tabs, mirroring the app's `Preference` rows. */
export interface Preferences {
  useFlats: boolean;
  /** How chord and note names are shown (H for B, or Do Re Mi). Tab content stays English. */
  chordNotation: ChordNotation;
  instrument: ChordInstrument;
  /** The tuning chosen for each instrument's chord diagrams, by its notes; missing means standard. */
  chordTunings: Partial<Record<StringInstrument, string>>;
  theme: Theme;
  fontStyle: FontStyle;
  /** Whether songs have less space between their lines and sections, to fit more on the screen. */
  compactSpacing: boolean;
  /** How many columns songs are shown in, where there's room for them. */
  songColumns: SongColumns;
  /** Whether each song's text is sized so all of it fits on the screen, where it can. */
  fitSongOnPage: boolean;
  /** How much of every tab is shown, where it has something to show that way. */
  tabViewMode: TabViewMode;
  pageTurnerMode: PageTurnerMode;
  /** Whether the chord diagrams are pinned above the tab in portrait. */
  pinChords: boolean;
  /** Whether the chord diagrams are pinned in a rail beside the tab in landscape: remembered apart from portrait. */
  pinChordsLandscape: boolean;
  /** How many chords wide the pinned chords are in landscape, in every tab; null fits them to the screen until the user chooses. */
  pinnedChordColumns: number | null;
  /** How many rows of chords are pinned above the tab in portrait, in every tab; null for one, until the user drags them taller. */
  pinnedChordRows: number | null;
  /** How Favorites are sorted. One that needs the play history stays chosen while that's off (`availableSort`). */
  favoritesSort: SortBy;
  popularSort: PopularSortBy;
  playlistsSort: PlaylistsSortBy;
  /** How far chords are simplified, from 0 (majors only) to ORIGINAL_LEVEL (every chord as written). */
  simplifyLevel: number;
  /** Whether `chordCustomization` is on. It only applies with Tabs Lite Pro. */
  simplifyCustom: boolean;
  chordCustomization: ChordCustomization;
  /** Whether to remember which tabs are opened and played */
  keepPlayHistory: boolean;
  /** Only followed in songs that can be, by someone signed in; autoscroll is timed otherwise */
  autoscrollMode: AutoscrollMode;
  /** How chord following reads this device's microphone, from the last calibration that helped; null for the defaults */
  chordFollowCalibration: ChordFollowCalibration | null;
  /** Whether it was said once that a tap on a chord follows from it */
  chordFollowTapTipShown: boolean;
}

export const DEFAULT_TAB_SETTINGS: TabSettings = { transpose: 0, autoscrollSpeed: DEFAULT_AUTOSCROLL_SPEED };
/** The tab text size on phones; tablets show it bigger unless the tab has its own size (`defaultFontSize`). */
export const DEFAULT_FONT_SIZE = 15;
/** The smallest and largest text size a tab can be given, in px */
export const MIN_FONT_SIZE = 10;
export const MAX_FONT_SIZE = 28;
const DEFAULT_PREFERENCES: Preferences = {
  useFlats: false,
  chordNotation: 'english',
  instrument: 'guitar',
  chordTunings: {},
  theme: 'system',
  fontStyle: 'modern',
  compactSpacing: false,
  songColumns: 'One',
  fitSongOnPage: false,
  tabViewMode: 'Default',
  pageTurnerMode: 'autoscroll',
  pinChords: false,
  pinChordsLandscape: true,
  pinnedChordColumns: null,
  pinnedChordRows: null,
  favoritesSort: 'dateAdded',
  popularSort: 'popularity',
  playlistsSort: 'name',
  simplifyLevel: ORIGINAL_LEVEL,
  simplifyCustom: false,
  chordCustomization: NO_CUSTOMIZATION,
  keepPlayHistory: true,
  autoscrollMode: 'Timed',
  chordFollowCalibration: null,
  chordFollowTapTipShown: false,
};

export function loadTabSettings(tabId: string): TabSettings {
  return parseTabSettings(read(`tab:${tabId}`));
}

export function saveTabSettings(tabId: string, settings: TabSettings): void {
  write(`tab:${tabId}`, settings);
}

/** The settings of every tab that has any in this browser, by tab ID */
export function allTabSettings(): Map<string, TabSettings> {
  const prefix = `${PREFIX}tab:`;
  const tabs = new Map<string, TabSettings>();
  try {
    for (let i = 0; i < localStorage.length; i++) {
      const key = localStorage.key(i);
      if (key?.startsWith(prefix)) tabs.set(key.slice(prefix.length), loadTabSettings(key.slice(prefix.length)));
    }
  } catch {
    // storage disabled: no tab has any
  }
  return tabs;
}

/** A stored whole number from 1 up, or null for anything else */
function count(value: unknown): number | null {
  return typeof value === 'number' && Number.isInteger(value) && value >= 1 ? value : null;
}

/**
 * Stored settings, with the default for each one that's missing or isn't a value this version
 * knows: another version of the page may have stored it.
 */
export function parsePreferences(value: unknown): Preferences {
  const stored = isObject(value) ? value : {};
  const defaults = DEFAULT_PREFERENCES;
  const level = stored.simplifyLevel;
  return {
    useFlats: bool(stored.useFlats, defaults.useFlats),
    chordNotation: oneOf(CHORD_NOTATIONS, stored.chordNotation, defaults.chordNotation),
    instrument: oneOf(
      INSTRUMENTS.map((i) => i.id),
      stored.instrument,
      defaults.instrument,
    ),
    chordTunings: isObject(stored.chordTunings) ? Object.fromEntries(Object.entries(stored.chordTunings).filter((entry): entry is [string, string] => typeof entry[1] === 'string')) : {},
    theme: oneOf(THEMES, stored.theme, defaults.theme),
    fontStyle: oneOf(FONT_STYLES, stored.fontStyle, defaults.fontStyle),
    compactSpacing: bool(stored.compactSpacing, defaults.compactSpacing),
    songColumns: oneOf(SONG_COLUMNS, stored.songColumns, defaults.songColumns),
    fitSongOnPage: bool(stored.fitSongOnPage, defaults.fitSongOnPage),
    tabViewMode: oneOf(TAB_VIEW_MODES, stored.tabViewMode, defaults.tabViewMode),
    pageTurnerMode: oneOf(PAGE_TURNER_MODES, stored.pageTurnerMode, defaults.pageTurnerMode),
    pinChords: bool(stored.pinChords, defaults.pinChords),
    pinChordsLandscape: bool(stored.pinChordsLandscape, defaults.pinChordsLandscape),
    pinnedChordColumns: count(stored.pinnedChordColumns),
    pinnedChordRows: count(stored.pinnedChordRows),
    favoritesSort: oneOf<SortBy>(FAVORITES_SORTS, stored.favoritesSort, defaults.favoritesSort),
    popularSort: oneOf(POPULAR_SORTS, stored.popularSort, defaults.popularSort),
    playlistsSort: oneOf(PLAYLISTS_SORTS, stored.playlistsSort, defaults.playlistsSort),
    simplifyLevel: typeof level === 'number' && Number.isInteger(level) && level >= 0 && level <= ORIGINAL_LEVEL ? level : defaults.simplifyLevel,
    simplifyCustom: bool(stored.simplifyCustom, defaults.simplifyCustom),
    chordCustomization: parseCustomization(stored.chordCustomization),
    keepPlayHistory: bool(stored.keepPlayHistory, defaults.keepPlayHistory),
    autoscrollMode: oneOf(AUTOSCROLL_MODES, stored.autoscrollMode, defaults.autoscrollMode),
    chordFollowCalibration: parseCalibration(stored.chordFollowCalibration),
    chordFollowTapTipShown: bool(stored.chordFollowTapTipShown, defaults.chordFollowTapTipShown),
  };
}

/** Every number of a calibration */
const CALIBRATION_FIELDS: Record<keyof ChordFollowCalibration, true> = {
  minRms: true,
  maxFlatness: true,
  minMatch: true,
  sharpness: true,
  rootWeight: true,
  toneWeight: true,
  extensionWeight: true,
  fifthAboveWeight: true,
  majorThirdAboveWeight: true,
};

/** A stored calibration, or null if it's missing or not whole: following can't do with part of one */
function parseCalibration(value: unknown): ChordFollowCalibration | null {
  if (!isObject(value)) return null;
  const fields = Object.keys(CALIBRATION_FIELDS).map((name) => [name, value[name]]);
  return fields.every(([, number]) => Number.isFinite(number)) ? (Object.fromEntries(fields) as ChordFollowCalibration) : null;
}

function parseCustomization(value: unknown): ChordCustomization {
  if (!isObject(value)) return NO_CUSTOMIZATION;
  const qualities = (list: unknown): ChordQuality[] => (Array.isArray(list) ? list : []).filter((q): q is ChordQuality => QUALITIES.includes(q));
  return {
    added: qualities(value.added),
    removed: qualities(value.removed),
    keepBass: typeof value.keepBass === 'boolean' ? value.keepBass : null,
    // false was once the default, stored without the user choosing it
    keepRepeats: value.keepRepeats === true ? true : null,
  };
}

export function parseTabSettings(value: unknown): TabSettings {
  const stored = isObject(value) ? value : {};
  const number = (v: unknown): number | undefined => (typeof v === 'number' && Number.isFinite(v) ? v : undefined);
  const slider = number(stored.autoscrollSpeed);
  // stored before the slider had the app's speeds, from 1 to 10: keep the pace the tab was played at
  const oldSpeed = number(stored.scrollSpeed);
  const settings: TabSettings = {
    transpose: number(stored.transpose) ?? DEFAULT_TAB_SETTINGS.transpose,
    autoscrollSpeed:
      slider !== undefined ? Math.min(1, Math.max(0, slider)) : oldSpeed !== undefined ? autoscrollSliderFor(4 * 1.4 ** oldSpeed) : DEFAULT_TAB_SETTINGS.autoscrollSpeed,
  };
  const fontSize = number(stored.fontSize);
  return fontSize === undefined ? settings : { ...settings, fontSize };
}

const bool = (value: unknown, fallback: boolean): boolean => (typeof value === 'boolean' ? value : fallback);

function oneOf<T>(allowed: readonly T[], value: unknown, fallback: T): T {
  return allowed.find((a) => a === value) ?? fallback;
}

const preferences = stored('tabslite:preferences', parsePreferences, () => DEFAULT_PREFERENCES);

export const {
  /** The preferences now */
  get: loadPreferences,
  /** Calls a listener whenever the preferences change, here or in another tab. Returns an unsubscribe function. */
  subscribe: subscribePreferences,
} = preferences;

/** Changes the preferences in `change`, keeping the others, and returns them all. */
export const updatePreferences = (change: Partial<Preferences>): Preferences => preferences.update((current) => ({ ...current, ...change }));

/** The preferences, kept up to date, and `updatePreferences` to change them. */
export const usePreferences = (): [Preferences, (change: Partial<Preferences>) => void] => [preferences.use(), updatePreferences];

/** The page background (`--bg` in style.css) in each theme, which the browser's status bar matches */
export const THEME_COLORS = { light: '#fffbff', dark: '#1e1b16' } as const;

/** Applies the theme and font style to the page (`data-theme` / `data-font` on <html>), and the theme to the browser's status bar. */
export function applyTheme(preferences: Preferences = loadPreferences()): void {
  const root = document.documentElement;
  if (preferences.theme === 'system') delete root.dataset.theme;
  else root.dataset.theme = preferences.theme;
  root.dataset.font = preferences.fontStyle;
  // index.html has one of these per system theme, and the browser picks by the system's: a chosen theme sets both.
  // Read the attribute: Chrome before 93 and other old browsers have no `media` property on a meta element
  for (const meta of document.querySelectorAll<HTMLMetaElement>('meta[name="theme-color"]')) {
    const system = meta.getAttribute('media')?.includes('dark') ? 'dark' : 'light';
    meta.content = THEME_COLORS[preferences.theme === 'system' ? system : preferences.theme];
  }
}

// before any page's listener, so the theme has changed by the time pages are drawn again
preferences.subscribe(applyTheme);

const PREFIX = 'tabslite:';

function read(key: string): unknown {
  try {
    const raw = localStorage.getItem(PREFIX + key);
    return raw ? JSON.parse(raw) : undefined;
  } catch {
    return undefined; // storage disabled or corrupt: fall back to defaults
  }
}

function write(key: string, value: unknown): void {
  try {
    localStorage.setItem(PREFIX + key, JSON.stringify(value));
  } catch {
    // storage full or disabled: settings just won't persist
  }
}
