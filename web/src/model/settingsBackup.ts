/**
 * The `settings` section of a backup file (`BACKUP_FORMAT.md`), ported from the app's `PortableSettings` and `SettingsBackup`.
 * Files keep these names forever, so never change one. Settings only the app has are ignored. Pure functions only, so they're unit
 * tested directly.
 */
import type { AutoscrollMode, PageTurnerMode, PlaylistsSortBy, Preferences, FontStyle, TabSettings, Theme } from '../store/settings';
import type { TunerSettings } from '../store/tuner';
import type { ChordNotation } from './chord';
import { TUNINGS, instrumentInfo, standardTuning, type ChordInstrument, type ChordTuning, type StringInstrument } from './chordInstruments';
import { NO_CUSTOMIZATION, QUALITIES, SUFFIX, type ChordCustomization, type ChordQuality } from './chordSimplify';
import { isObject, str } from './parse';
import { FAVORITES_SORTS, POPULAR_SORTS, type PopularSortBy, type SortBy } from './sortBy';
import type { SongColumns } from './songColumns';
import type { TabViewMode } from './tabViewMode';
import { favoriteTunings as starredTunings, fromStored, isAvailable, MAX_A4_HZ, MIN_A4_HZ, presetById, type StoredCustomTuning, type TunerInstrument, type TunerMode, type Tuning } from './tuner';

/** The settings that aren't of one tab, as this browser stores them */
export interface SharedSettings {
  preferences: Preferences;
  tuner: TunerSettings;
}

/** What restoring a backup's settings did */
export interface Restored {
  settings: SharedSettings;
  /** Whether some weren't restored because they need Tabs Lite Pro */
  needPro: boolean;
}

/** What the user restoring a backup has, which some settings need */
export interface BackupUser {
  isPlus: boolean;
  isSignedIn: boolean;
}

/** A setting that goes in backup files */
interface PortableSetting {
  /** Its key in the file, which can never change or be used for something else */
  name: string;
  /** Its value in the file, or undefined to leave it out */
  export: (settings: SharedSettings) => unknown;
  /** Puts the file's value in `settings` if it's valid and this user could choose it by hand */
  restore: (element: unknown, settings: SharedSettings, user: BackupUser) => Restored;
}

/** A setting whose value is `T` here. `parse` returns null for a value that isn't valid, and `withoutPro` the part anyone can choose, or null. Values that `needsAccount` are skipped while signed out. */
function setting<T>(
  name: string,
  toFile: (settings: SharedSettings) => unknown,
  parse: (element: unknown, settings: SharedSettings) => T | null,
  save: (value: T, settings: SharedSettings) => SharedSettings,
  withoutPro: (value: T) => T | null = (value) => value,
  needsAccount: (value: T) => boolean = () => false,
): PortableSetting {
  const same = (a: T | null, b: T | null) => JSON.stringify(a) === JSON.stringify(b);
  return {
    name,
    export: toFile,
    restore: (element, settings, { isPlus, isSignedIn }) => {
      const value = parse(element, settings);
      // what the browser has already needs no Pro, or a free user's own backup would mention it
      if (value === null || same(value, parse(toFile(settings), settings))) return { settings, needPro: false };
      if (needsAccount(value) && !isSignedIn) return { settings, needPro: false };
      const allowed = isPlus ? value : withoutPro(value);
      return { settings: allowed === null ? settings : save(allowed, settings), needPro: !same(allowed, value) };
    },
  };
}

/** `settings` with some of the preferences changed */
const withPreferences = (settings: SharedSettings, change: Partial<Preferences>): SharedSettings => ({ ...settings, preferences: { ...settings.preferences, ...change } });

/** `settings` with some of the tuner's changed */
const withTuner = (settings: SharedSettings, change: Partial<TunerSettings>): SharedSettings => ({ ...settings, tuner: { ...settings.tuner, ...change } });

/** The preferences that are a `T` */
type KeysOf<T> = { [K in keyof Preferences]-?: Preferences[K] extends T ? (T extends Preferences[K] ? K : never) : never }[keyof Preferences];

/** Whether the phone vibrates when a string comes in tune */
const tunerHaptics = setting<boolean>(
  'tunerHaptics',
  (s) => s.tuner.haptics,
  (element) => (typeof element === 'boolean' ? element : null),
  (haptics, s) => withTuner(s, { haptics }),
);

/** An on or off preference, as true or false */
const toggle = (name: string, key: KeysOf<boolean>): PortableSetting =>
  setting<boolean>(
    name,
    (s) => s.preferences[key],
    (element) => (typeof element === 'boolean' ? element : null),
    (value, s) => withPreferences(s, { [key]: value }),
  );

/** A whole number from 1, left out until the user chooses one */
const count = (name: string, key: 'pinnedChordRows' | 'pinnedChordColumns'): PortableSetting =>
  setting<number>(
    name,
    (s) => s.preferences[key] ?? undefined,
    (element) => (typeof element === 'number' && Number.isInteger(element) && element >= 1 ? element : null),
    (value, s) => withPreferences(s, { [key]: value }),
  );

/** The option whose name in the file is `element`, or null if there's none */
function named<T extends string>(names: Record<T, string>, element: unknown): T | null {
  return (Object.keys(names) as T[]).find((option) => names[option] === element) ?? null;
}

/** A preference with a fixed list of options, as the option's name in `names` */
const choice = <K extends 'theme' | 'fontStyle' | 'songColumns' | 'tabViewMode' | 'favoritesSort' | 'popularSort' | 'playlistsSort' | 'chordNotation' | 'instrument' | 'pageTurnerMode' | 'autoscrollMode'>(
  name: string,
  key: K,
  names: Record<Preferences[K], string>,
  needsPro: (value: Preferences[K]) => boolean = () => false,
  needsAccount?: (value: Preferences[K]) => boolean,
): PortableSetting =>
  setting<Preferences[K]>(
    name,
    (s) => names[s.preferences[key]],
    (element) => named(names, element),
    (value, s) => withPreferences(s, { [key]: value }),
    (value) => (needsPro(value) ? null : value),
    needsAccount,
  );

// The names of the options are written out, so renaming one here doesn't change what old files mean.

const THEME_NAMES: Record<Theme, string> = { system: 'system', dark: 'dark', light: 'light' };
const FONT_STYLE_NAMES: Record<FontStyle, string> = { monospace: 'monospace', modern: 'modern' };
const SONG_COLUMNS_NAMES: Record<SongColumns, string> = { One: 'one', Two: 'two', Three: 'three', Auto: 'auto' };
const TAB_VIEW_MODE_NAMES: Record<TabViewMode, string> = { Default: 'default', LyricsOnly: 'lyricsOnly', ChordMap: 'chordMap' };
const SORT_NAMES: Record<SortBy, string> = {
  playlistOrder: 'playlistOrder',
  dateAdded: 'dateAdded',
  songName: 'name',
  artistName: 'artist',
  popularity: 'popularity',
  notPlayedRecently: 'notPlayedRecently',
  mostPlayed: 'mostPlayed',
  newlyAdded: 'newlyAdded',
};
/** `SORT_NAMES` of only these orders, the ones a list can have */
const sortNames = <T extends SortBy>(sorts: readonly T[]) => Object.fromEntries(sorts.map((sort) => [sort, SORT_NAMES[sort]])) as Record<T, string>;
const PLAYLISTS_SORT_NAMES: Record<PlaylistsSortBy, string> = { name: 'name', dateCreated: 'dateAdded', dateModified: 'dateModified' };
const NOTATION_NAMES: Record<ChordNotation, string> = { english: 'english', german: 'german', solfege: 'solfege' };
const INSTRUMENT_NAMES: Record<ChordInstrument, string> = {
  guitar: 'guitar',
  bass: 'bass',
  ukulele: 'ukulele',
  banjo: 'banjo',
  tenorBanjo: 'tenorBanjo',
  piano: 'piano',
};
const PAGE_TURNER_NAMES: Record<PageTurnerMode, string> = { off: 'off', autoscroll: 'autoscroll', pageDown: 'page', lineDown: 'line' };
const AUTOSCROLL_MODE_NAMES: Record<AutoscrollMode, string> = { Timed: 'timed', FollowChords: 'followChords' };
const TUNER_MODE_NAMES: Record<TunerMode, string> = { Auto: 'auto', Manual: 'manual', Chromatic: 'chromatic' };
const TUNER_INSTRUMENT_NAMES: Record<TunerInstrument, string> = {
  Guitar: 'guitar',
  Guitar12: 'guitar12',
  Guitar7: 'guitar7',
  BaritoneGuitar: 'baritoneGuitar',
  Bass: 'bass',
  Bass5: 'bass5',
  Ukulele: 'ukulele',
  Banjo: 'banjo',
  TenorBanjo: 'tenorBanjo',
  Mandolin: 'mandolin',
  Violin: 'violin',
  Viola: 'viola',
  Cello: 'cello',
};

/** The names of the simplify slider's levels, from 0 */
export const SIMPLIFY_LEVELS = ['majors', 'majorsAndMinors', 'sevenths', 'seventhsAndBassNotes', 'asWritten'];

/** The instruments with strings, whose tunings can be chosen */
const STRING_INSTRUMENTS = Object.keys(TUNINGS) as StringInstrument[];

/** The tuning `instrument`'s chords are shown in with Pro */
const chordTuning = (preferences: Preferences, instrument: StringInstrument): ChordTuning =>
  TUNINGS[instrument].find((t) => t.notes === preferences.chordTunings[instrument]) ?? standardTuning(instrument);

/** The tuning each instrument's chords are shown in, as a map from the instrument to the strings' notes */
const chordTunings = setting<[StringInstrument, ChordTuning][]>(
  'chordTunings',
  (s) => Object.fromEntries(STRING_INSTRUMENTS.map((i) => [INSTRUMENT_NAMES[i], chordTuning(s.preferences, i).notes])),
  (element) =>
    isObject(element)
      ? STRING_INSTRUMENTS.flatMap((i): [StringInstrument, ChordTuning][] => {
          const tuning = TUNINGS[i].find((t) => t.notes === element[INSTRUMENT_NAMES[i]]);
          return tuning ? [[i, tuning]] : [];
        })
      : null,
  (tunings, s) => withPreferences(s, { chordTunings: { ...s.preferences.chordTunings, ...Object.fromEntries(tunings.map(([i, t]) => [i, t.notes])) } }),
  (tunings) => tunings.filter(([, tuning]) => !tuning.pro),
);

/** How chords are simplified: the slider's level and the user's changes to it, which are only right together */
interface ChordSimplify {
  level: number;
  customize: boolean;
  customization: ChordCustomization;
}

/** These kinds of chord as written in chord names (`m7`), in a fixed order; major, which has no suffix, is always kept */
const suffixes = (qualities: ChordQuality[]): string[] => QUALITIES.filter((q) => q !== 'MAJOR' && qualities.includes(q)).map((q) => SUFFIX[q]);

/** The kinds of chord in a file's list that this version knows */
const qualities = (element: unknown): ChordQuality[] => QUALITIES.filter((q) => q !== 'MAJOR' && Array.isArray(element) && element.includes(SUFFIX[q]));

const chordSimplify = setting<ChordSimplify>(
  'chordSimplify',
  ({ preferences: { simplifyLevel, simplifyCustom, chordCustomization: changes } }) => ({
    level: SIMPLIFY_LEVELS[simplifyLevel],
    customize: simplifyCustom,
    keep: suffixes(changes.added),
    simplify: suffixes(changes.removed),
    ...(changes.keepBass !== null && { keepBassNotes: changes.keepBass }),
    ...(changes.keepRepeats !== null && { keepRepeats: changes.keepRepeats }),
  }),
  (element) => {
    const level = isObject(element) ? SIMPLIFY_LEVELS.indexOf(str(element.level)) : -1;
    if (!isObject(element) || level === -1) return null;
    return {
      level,
      customize: element.customize === true,
      customization: {
        added: qualities(element.keep),
        removed: qualities(element.simplify),
        keepBass: typeof element.keepBassNotes === 'boolean' ? element.keepBassNotes : null,
        // stored preferences only keep true (`parsePreferences`), so false would be lost on the next visit
        keepRepeats: element.keepRepeats === true ? true : null,
      },
    };
  },
  ({ level, customize, customization }, s) => withPreferences(s, { simplifyLevel: level, simplifyCustom: customize, chordCustomization: customization }),
  // like moving the slider, which anyone can do
  (value) => (JSON.stringify(value.customization) === JSON.stringify(NO_CUSTOMIZATION) ? value : { level: value.level, customize: false, customization: NO_CUSTOMIZATION }),
);

/** What the app's tuning editor allows (`Tuning.MAX_CUSTOM_STRINGS`, `CUSTOM_STRING_NOTES` and `MAX_CUSTOM_NAME_LENGTH`) */
const MAX_CUSTOM_STRINGS = 12;
const LOWEST_STRING = 21;
const HIGHEST_STRING = 88;
const MAX_CUSTOM_NAME_LENGTH = 40;

/** The custom tuning this describes, or null if it isn't one that the app's tuning editor could have made */
function parseCustomTuning(element: unknown): StoredCustomTuning | null {
  if (!isObject(element)) return null;
  const id = str(element.id);
  // a built-in tuning's ID would hide this one
  if (!id.trim() || presetById(id)) return null;
  const instrument = named(TUNER_INSTRUMENT_NAMES, element.instrument);
  const name = str(element.name).trim().slice(0, MAX_CUSTOM_NAME_LENGTH);
  const notes: unknown[] = Array.isArray(element.strings) ? element.strings : [];
  const strings = notes.filter((n): n is number => typeof n === 'number' && Number.isInteger(n) && n >= LOWEST_STRING && n <= HIGHEST_STRING);
  if (!instrument || !name || strings.length !== notes.length || strings.length < 1 || strings.length > MAX_CUSTOM_STRINGS) return null;
  return { id, instrument, name, strings };
}

/** The tunings the user made. The browser keeps its others: restoring only adds, and replaces ones with the same ID. */
const customTunings = setting<StoredCustomTuning[]>(
  'customTunings',
  (s) =>
    s.tuner.customTunings.flatMap((stored) => {
      const tuning = fromStored(stored);
      return tuning ? [{ id: tuning.id, instrument: TUNER_INSTRUMENT_NAMES[tuning.instrument], name: tuning.name, strings: tuning.strings }] : [];
    }),
  (element) => {
    if (!Array.isArray(element)) return null;
    const tunings = element.map(parseCustomTuning).filter((t): t is StoredCustomTuning => t !== null);
    return tunings.filter((t, i) => tunings.findIndex((other) => other.id === t.id) === i);
  },
  (restored, s) => (restored.length ? withTuner(s, { customTunings: [...s.tuner.customTunings.filter((t) => !restored.some((r) => r.id === t.id)), ...restored] }) : s),
  () => [],
);

/** The built-in or custom tuning with this ID, or null if there's none */
function findTuning(id: unknown, tuner: TunerSettings): Tuning | null {
  if (typeof id !== 'string') return null;
  const custom = tuner.customTunings.find((t) => t.id === id);
  return presetById(id) ?? (custom ? fromStored(custom) : null);
}

/** The tuning selected in the tuner, by its ID */
const tunerTuning = setting<Tuning>(
  'tunerTuning',
  (s) => s.tuner.tuningId,
  (element, s) => findTuning(element, s.tuner),
  (tuning, s) => withTuner(s, { tuningId: tuning.id }),
  (tuning) => (isAvailable(tuning, false) ? tuning : null),
);

/** The tunings with these IDs, without those that don't exist or aren't valid */
const starred = (ids: string[], tuner: TunerSettings): Tuning[] => starredTunings(ids, tuner.customTunings.map(fromStored).filter((t): t is Tuning => t !== null));

/** The IDs of the tunings with a star. Restoring only adds to the browser's own. */
const favoriteTunings = setting<Tuning[]>(
  'favoriteTunings',
  (s) => starred(s.tuner.favoriteTuningIds, s.tuner).map((t) => t.id),
  (element, s) => (Array.isArray(element) ? starred([...new Set(element.filter((id): id is string => typeof id === 'string'))], s.tuner) : null),
  (restored, s) => withTuner(s, { favoriteTuningIds: [...new Set([...s.tuner.favoriteTuningIds, ...restored.map((t) => t.id)])] }),
  (tunings) => tunings.filter((t) => isAvailable(t, false)),
);

const tunerMode = setting<TunerMode>(
  'tunerMode',
  (s) => TUNER_MODE_NAMES[s.tuner.mode],
  (element) => named(TUNER_MODE_NAMES, element),
  (mode, s) => withTuner(s, { mode }),
);

/** The tuner's reference pitch, in Hz */
const tunerA4 = setting<number>(
  'tunerA4',
  (s) => s.tuner.a4Hz,
  (element) => (typeof element === 'number' && element >= MIN_A4_HZ && element <= MAX_A4_HZ ? element : null),
  (a4Hz, s) => withTuner(s, { a4Hz }),
  () => null,
);

/** Every setting of the website's that goes in a backup, in the order they're restored */
export const PORTABLE_SETTINGS: PortableSetting[] = [
  choice('theme', 'theme', THEME_NAMES),
  choice('fontStyle', 'fontStyle', FONT_STYLE_NAMES),
  toggle('compactSpacing', 'compactSpacing'),
  choice('songColumns', 'songColumns', SONG_COLUMNS_NAMES),
  toggle('fitSongOnPage', 'fitSongOnPage'),
  choice('tabViewMode', 'tabViewMode', TAB_VIEW_MODE_NAMES),
  choice('favoritesSort', 'favoritesSort', sortNames<SortBy>(FAVORITES_SORTS)),
  choice('popularSort', 'popularSort', sortNames<PopularSortBy>(POPULAR_SORTS)),
  choice('playlistSort', 'playlistsSort', PLAYLISTS_SORT_NAMES),
  choice('instrument', 'instrument', INSTRUMENT_NAMES, (instrument) => instrumentInfo(instrument).pro),
  chordTunings,
  choice('chordNotation', 'chordNotation', NOTATION_NAMES),
  toggle('useFlats', 'useFlats'),
  chordSimplify,
  toggle('pinChords', 'pinChords'),
  toggle('pinChordsInLandscape', 'pinChordsLandscape'),
  count('pinnedChordRows', 'pinnedChordRows'),
  count('pinnedChordColumns', 'pinnedChordColumns'),
  choice('autoscrollMode', 'autoscrollMode', AUTOSCROLL_MODE_NAMES, undefined, (mode) => mode === 'FollowChords'),
  // as in the app, where autoscroll is free: here it's the default, and does nothing without Pro
  choice('pageTurner', 'pageTurnerMode', PAGE_TURNER_NAMES, (mode) => mode === 'pageDown' || mode === 'lineDown'),
  toggle('keepPlayHistory', 'keepPlayHistory'),
  // before the tuning selected and those with a star, which may be some of them
  customTunings,
  tunerTuning,
  favoriteTunings,
  tunerMode,
  tunerA4,
  tunerHaptics,
];

/** The key of the settings of single tabs, by tab ID */
const TABS = 'tabs';
/** The text sizes the app's files can have, in sp, which are the same size as the website's px */
const MIN_FILE_TEXT_SIZE = 6;
const MAX_FILE_TEXT_SIZE = 42;

/** What a backup has of a tab's settings */
export type PortableTabSettings = Partial<Pick<TabSettings, 'fontSize' | 'autoscrollSpeed'>>;

/** The `settings` section of a backup, with the settings of the tabs in `tabs` that have any. `defaultSpeed` is what a tab's autoscroll has until it's changed. */
export function exportSettings(settings: SharedSettings, tabs: ReadonlyMap<string, TabSettings>, defaultSpeed: number): Record<string, unknown> {
  const file: Record<string, unknown> = {};
  for (const { name, export: toFile } of PORTABLE_SETTINGS) {
    const value = toFile(settings);
    if (value !== undefined) file[name] = value;
  }
  const tabEntries = [...tabs].flatMap(([id, { fontSize, autoscrollSpeed }]) => {
    // the website stores a speed with every tab, also when only its key was changed: leave those out, or they'd replace the app's
    const entry = { ...(fontSize !== undefined && { textSize: fontSize }), ...(autoscrollSpeed !== defaultSpeed && { autoscrollSpeed }) };
    return Object.keys(entry).length ? [[id, entry]] : [];
  });
  if (tabEntries.length) file[TABS] = Object.fromEntries(tabEntries);
  return file;
}

/** `current` with the settings in the `file` section of a backup, leaving those it doesn't have or that can't be read as they are */
export function restoreSettings(current: SharedSettings, file: Record<string, unknown>, user: BackupUser): Restored {
  let result: Restored = { settings: current, needPro: false };
  for (const { name, restore } of PORTABLE_SETTINGS) {
    if (!Object.hasOwn(file, name)) continue;
    const { settings, needPro } = restore(file[name], result.settings, user);
    result = { settings, needPro: needPro || result.needPro };
  }
  return result;
}

/** The settings of single tabs in the `file` section of a backup, by tab ID, without those missing or out of range. Text sizes are kept between `minSize` and `maxSize`. */
export function fileTabSettings(file: Record<string, unknown>, minSize: number, maxSize: number): Map<string, PortableTabSettings> {
  const tabs = new Map<string, PortableTabSettings>();
  for (const [id, element] of Object.entries(isObject(file[TABS]) ? file[TABS] : {})) {
    if (!id.trim() || !isObject(element)) continue;
    const { textSize, autoscrollSpeed } = element;
    const settings: PortableTabSettings = {};
    if (typeof textSize === 'number' && textSize >= MIN_FILE_TEXT_SIZE && textSize <= MAX_FILE_TEXT_SIZE) settings.fontSize = Math.min(maxSize, Math.max(minSize, textSize));
    if (typeof autoscrollSpeed === 'number' && autoscrollSpeed >= 0 && autoscrollSpeed <= 1) settings.autoscrollSpeed = autoscrollSpeed;
    if (Object.keys(settings).length) tabs.set(id, settings);
  }
  return tabs;
}

/** Whether the `settings` section of a backup has any this version knows, so it's worth asking whether to restore them */
export function hasSettings(file: unknown): file is Record<string, unknown> {
  return isObject(file) && [TABS, ...PORTABLE_SETTINGS.map((s) => s.name)].some((name) => Object.hasOwn(file, name));
}
