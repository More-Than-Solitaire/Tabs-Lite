import { useEffect, useState } from 'preact/hooks';
import type { ChordNotation } from '../model/chord';
import type { ChordInstrument, StringInstrument } from '../model/chordInstruments';
import { NO_CUSTOMIZATION, ORIGINAL_LEVEL, type ChordCustomization } from '../model/chordSimplify';

/** Settings remembered per tab, like the app does (#209). */
export interface TabSettings {
  transpose: number;
  /** The text size chosen for this tab; missing means the default for the screen (`defaultFontSize`). */
  fontSize?: number;
  scrollSpeed: number;
}

/** Chord diagrams: stringed instruments' shapes come from Firestore, piano voicings are computed. */
export type { ChordInstrument };

export type Theme = 'system' | 'light' | 'dark';
export type FontStyle = 'mono' | 'modern';
/** What arrow/PageDown keys (and the Bluetooth page turners that send them) do in the tab view. */
export type PageTurnerMode = 'off' | 'autoscroll' | 'pageDown' | 'lineDown';
export type SortBy = 'dateAdded' | 'songName' | 'artistName';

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
  pageTurnerMode: PageTurnerMode;
  pinChords: boolean;
  favoritesSort: SortBy;
  /** How far chords are simplified, from 0 (majors only) to ORIGINAL_LEVEL (every chord as written). */
  simplifyLevel: number;
  /** Whether `chordCustomization` is on. It only applies with Tabs Lite Pro. */
  simplifyCustom: boolean;
  chordCustomization: ChordCustomization;
}

export const DEFAULT_TAB_SETTINGS: TabSettings = { transpose: 0, scrollSpeed: 5 };
/** The tab text size on phones; tablets show it bigger unless the tab has its own size (`defaultFontSize`). */
export const DEFAULT_FONT_SIZE = 15;
const DEFAULT_PREFERENCES: Preferences = {
  useFlats: false,
  chordNotation: 'english',
  instrument: 'guitar',
  chordTunings: {},
  theme: 'system',
  fontStyle: 'mono',
  pageTurnerMode: 'autoscroll',
  pinChords: false,
  favoritesSort: 'dateAdded',
  simplifyLevel: ORIGINAL_LEVEL,
  simplifyCustom: false,
  chordCustomization: NO_CUSTOMIZATION,
};

export function loadTabSettings(tabId: string): TabSettings {
  return { ...DEFAULT_TAB_SETTINGS, ...read<Partial<TabSettings>>(`tab:${tabId}`) };
}

export function saveTabSettings(tabId: string, settings: TabSettings): void {
  write(`tab:${tabId}`, settings);
}

export function loadPreferences(): Preferences {
  return { ...DEFAULT_PREFERENCES, ...read<Partial<Preferences>>('preferences') };
}

export function savePreferences(preferences: Preferences): void {
  write('preferences', preferences);
  applyTheme(preferences);
  preferenceListeners.forEach((l) => l(preferences));
}

const preferenceListeners = new Set<(p: Preferences) => void>();

/** Calls `listener` whenever preferences are saved. Returns an unsubscribe function. */
export function subscribePreferences(listener: (p: Preferences) => void): () => void {
  preferenceListeners.add(listener);
  return () => preferenceListeners.delete(listener);
}

export function updatePreferences(change: Partial<Preferences>): Preferences {
  const next = { ...loadPreferences(), ...change };
  savePreferences(next);
  return next;
}

/** The preferences, kept up to date, and `updatePreferences` to change them. */
export function usePreferences(): [Preferences, (change: Partial<Preferences>) => void] {
  const [preferences, setPreferences] = useState(loadPreferences);
  useEffect(() => subscribePreferences(setPreferences), []);
  return [preferences, updatePreferences];
}

/** Applies the theme and font style to the page (`data-theme` / `data-font` on <html>). */
export function applyTheme(preferences: Preferences = loadPreferences()): void {
  const root = document.documentElement;
  if (preferences.theme === 'system') delete root.dataset.theme;
  else root.dataset.theme = preferences.theme;
  root.dataset.font = preferences.fontStyle;
}

const PREFIX = 'tabslite:';

function read<T>(key: string): T | undefined {
  try {
    const raw = localStorage.getItem(PREFIX + key);
    return raw ? (JSON.parse(raw) as T) : undefined;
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
