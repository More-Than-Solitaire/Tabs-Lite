/** Tuner settings, in localStorage like the other settings. Mirrors the app's TUNER_* preferences. */
import { DEFAULT_A4_HZ, fromStored, MAX_A4_HZ, MIN_A4_HZ, presetsFor, type StoredCustomTuning, type Tuning, type TunerMode, toStored } from '../model/tuner';
import { hasFlag, setFlag } from './flags';
import { stored } from './stored';

export interface TunerSettings {
  tuningId: string;
  mode: TunerMode;
  a4Hz: number;
  customTunings: StoredCustomTuning[];
  /** The IDs of the starred tunings, in the order they were starred; one may no longer exist (`favoriteTunings`) */
  favoriteTuningIds: string[];
  /** Whether the phone vibrates when another string comes in tune */
  haptics: boolean;
}

const DEFAULTS: TunerSettings = {
  tuningId: 'guitar_standard',
  mode: 'Auto',
  a4Hz: DEFAULT_A4_HZ,
  customTunings: [],
  favoriteTuningIds: [],
  haptics: true,
};

/** Stored settings, with the defaults for what's missing or can't be used */
function parseTunerSettings(value: unknown): TunerSettings {
  const settings: TunerSettings = { ...DEFAULTS, ...(value as Partial<TunerSettings> | null) };
  settings.a4Hz = clampA4(Number(settings.a4Hz));
  if (!Array.isArray(settings.customTunings)) settings.customTunings = [];
  const ids: unknown = settings.favoriteTuningIds;
  settings.favoriteTuningIds = Array.isArray(ids) ? [...new Set(ids.filter((id) => typeof id === 'string'))] : [];
  if (typeof settings.haptics !== 'boolean') settings.haptics = DEFAULTS.haptics;
  return settings;
}

/** The tuner's settings. Change them from the value `update` gives, never from a render's: another tab may have added a custom tuning since. */
export const { get: getTunerSettings, update: updateTunerSettings, use: useTunerSettings } = stored('tabslite:tuner', parseTunerSettings, () => DEFAULTS);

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

/** Stars a tuning, or takes its star away. */
export function withFavoriteToggled(settings: TunerSettings, id: string): TunerSettings {
  const ids = settings.favoriteTuningIds;
  return { ...settings, favoriteTuningIds: ids.includes(id) ? ids.filter((i) => i !== id) : [...ids, id] };
}

/** Remove a custom tuning and its star. If it was the selected one, its instrument's first preset is selected instead. */
export function withoutCustomTuning(settings: TunerSettings, tuning: Tuning): TunerSettings {
  const customTunings = settings.customTunings.filter((t) => t.id !== tuning.id);
  const favoriteTuningIds = settings.favoriteTuningIds.filter((id) => id !== tuning.id);
  const tuningId = settings.tuningId === tuning.id ? presetsFor(tuning.instrument)[0].id : settings.tuningId;
  return { ...settings, customTunings, favoriteTuningIds, tuningId };
}

/** `list` with `item` added at `index`, or at the end if it's shorter than that */
const inserted = <T>(list: T[], index: number, item: T): T[] => [...list.slice(0, index), item, ...list.slice(index)];

/** Puts back a custom tuning that `withoutCustomTuning` took out of `before`, where it was, with its star, and selected if it was. */
export function withTuningRestored(settings: TunerSettings, tuning: Tuning, before: TunerSettings): TunerSettings {
  const index = before.customTunings.findIndex((t) => t.id === tuning.id);
  if (index === -1 || settings.customTunings.some((t) => t.id === tuning.id)) return settings;
  const favorite = before.favoriteTuningIds.indexOf(tuning.id);
  return {
    ...settings,
    customTunings: inserted(settings.customTunings, index, before.customTunings[index]),
    favoriteTuningIds: favorite === -1 ? settings.favoriteTuningIds : inserted(settings.favoriteTuningIds, favorite, tuning.id),
    tuningId: before.tuningId === tuning.id ? tuning.id : settings.tuningId,
  };
}
