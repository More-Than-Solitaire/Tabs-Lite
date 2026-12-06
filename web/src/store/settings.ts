import type { Instrument } from '../data/chords';

/** Settings remembered per tab, like the app does (#209). */
export interface TabSettings {
  transpose: number;
  fontSize: number;
  scrollSpeed: number;
}

/** Settings shared by all tabs. */
export interface Preferences {
  useFlats: boolean;
  instrument: Instrument;
}

export const DEFAULT_TAB_SETTINGS: TabSettings = { transpose: 0, fontSize: 15, scrollSpeed: 5 };
const DEFAULT_PREFERENCES: Preferences = { useFlats: false, instrument: 'guitar' };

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
