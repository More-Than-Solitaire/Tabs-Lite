/** Tuner settings, in localStorage like the other settings. Mirrors the app's TUNER_* preferences. */
import { DEFAULT_A4_HZ, fromStored, MAX_A4_HZ, MIN_A4_HZ, presetsFor, type StoredCustomTuning, type Tuning, type TunerMode, toStored } from '../model/tuner';
import { hasFlag, setFlag } from './flags';

export interface TunerSettings {
  tuningId: string;
  mode: TunerMode;
  a4Hz: number;
  customTunings: StoredCustomTuning[];
}

const KEY = 'tabslite:tuner';
const DEFAULTS: TunerSettings = { tuningId: 'guitar_standard', mode: 'Auto', a4Hz: DEFAULT_A4_HZ, customTunings: [] };

export function loadTunerSettings(): TunerSettings {
  try {
    const raw = localStorage.getItem(KEY);
    const stored = raw ? (JSON.parse(raw) as Partial<TunerSettings>) : {};
    const settings = { ...DEFAULTS, ...stored };
    settings.a4Hz = clampA4(Number(settings.a4Hz));
    if (!Array.isArray(settings.customTunings)) settings.customTunings = [];
    return settings;
  } catch {
    return { ...DEFAULTS };
  }
}

export function saveTunerSettings(settings: TunerSettings): void {
  try {
    localStorage.setItem(KEY, JSON.stringify(settings));
  } catch {
    // storage disabled: settings just won't persist
  }
}

/** Set once the tuner has listened here, until the microphone is refused */
const MICROPHONE_KEY = 'tabslite:tunerMicrophone';

/** Whether the tuner was allowed to use the microphone the last time it asked. */
export const hasUsedMicrophone = (): boolean => hasFlag(MICROPHONE_KEY);

/** Remembers whether the tuner was allowed to use the microphone. */
export const rememberMicrophone = (allowed: boolean): void => setFlag(MICROPHONE_KEY, allowed);

export function clampA4(hz: number): number {
  return Number.isFinite(hz) ? Math.min(MAX_A4_HZ, Math.max(MIN_A4_HZ, hz)) : DEFAULT_A4_HZ;
}

export function customTunings(settings: TunerSettings): Tuning[] {
  return settings.customTunings.map(fromStored).filter((t): t is Tuning => t !== null);
}

/** Add or replace a custom tuning; a blank id gets a new one. It becomes the selected one. */
export function withCustomTuning(settings: TunerSettings, tuning: Tuning): TunerSettings {
  const saved = { ...tuning, id: tuning.id || `custom_${crypto.randomUUID()}`, isCustom: true, isPlus: true };
  const others = settings.customTunings.filter((t) => t.id !== saved.id);
  return { ...settings, customTunings: [...others, toStored(saved)], tuningId: saved.id };
}

/** Remove a custom tuning. If it was the selected one, its instrument's first preset is selected instead. */
export function withoutCustomTuning(settings: TunerSettings, tuning: Tuning): TunerSettings {
  const customTunings = settings.customTunings.filter((t) => t.id !== tuning.id);
  const tuningId = settings.tuningId === tuning.id ? presetsFor(tuning.instrument)[0].id : settings.tuningId;
  return { ...settings, customTunings, tuningId };
}
