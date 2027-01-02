/**
 * Notes, instruments and tunings for the tuner. Port of the app's `data/tuner/Note.kt`,
 * `Tuning.kt` and `TuningPresets.kt`; keep both in step. MIDI note 69 is A4, middle C (C4) is 60.
 */
import { displayChord, type ChordNotation } from './chord';
import { noteName } from './pianoChord';
import type { ProFeature } from './proMetrics';

export const A4_MIDI = 69;
export const DEFAULT_A4_HZ = 440;
export const MIN_A4_HZ = 415;
export const MAX_A4_HZ = 466;

/** The frequency in Hz of a (possibly fractional) MIDI note. */
export function frequency(midi: number, a4Hz = DEFAULT_A4_HZ): number {
  return a4Hz * 2 ** ((midi - A4_MIDI) / 12);
}

/** The fractional MIDI note for a frequency (e.g. 69.1 is 10 cents sharp of A4). */
export function midiFromFrequency(hz: number, a4Hz = DEFAULT_A4_HZ): number {
  return A4_MIDI + 12 * Math.log2(hz / a4Hz);
}

/** Not used by the tuner page; kept in step with the app's `Note`. */
export function nearestMidi(hz: number, a4Hz = DEFAULT_A4_HZ): number {
  return Math.round(midiFromFrequency(hz, a4Hz));
}

/** How many cents `hz` is from `targetMidi`. Positive is sharp. */
export function cents(hz: number, targetMidi: number, a4Hz = DEFAULT_A4_HZ): number {
  return 1200 * Math.log2(hz / frequency(targetMidi, a4Hz));
}

export function octave(midi: number): number {
  return Math.floor(midi / 12) - 1;
}

/** The note name with octave, e.g. "E2" (or "Mi2" in solfège), like the app's `Note.nameWithOctave`. */
export function nameWithOctave(midi: number, useFlats: boolean, notation: ChordNotation = 'english'): string {
  return displayChord(noteName(midi, useFlats), notation) + octave(midi);
}

export type TunerInstrument =
  | 'Guitar'
  | 'Guitar12'
  | 'Guitar7'
  | 'BaritoneGuitar'
  | 'Bass'
  | 'Bass5'
  | 'Ukulele'
  | 'Banjo'
  | 'TenorBanjo'
  | 'Mandolin'
  | 'Violin'
  | 'Viola'
  | 'Cello';

/** Display name and whether the instrument needs Pro, in the app's order. */
export const INSTRUMENTS: Record<TunerInstrument, { name: string; isPlus: boolean }> = {
  Guitar: { name: 'Guitar', isPlus: false },
  BaritoneGuitar: { name: 'Baritone guitar', isPlus: true },
  Guitar12: { name: '12-string guitar', isPlus: false },
  Guitar7: { name: '7-string guitar', isPlus: true },
  Bass: { name: 'Bass', isPlus: false },
  Bass5: { name: '5-string bass', isPlus: false },
  Ukulele: { name: 'Ukulele', isPlus: false },
  Banjo: { name: 'Banjo', isPlus: false },
  TenorBanjo: { name: 'Tenor banjo', isPlus: false },
  Mandolin: { name: 'Mandolin', isPlus: true },
  Violin: { name: 'Violin', isPlus: true },
  Viola: { name: 'Viola', isPlus: true },
  Cello: { name: 'Cello', isPlus: true },
};

export const INSTRUMENT_IDS = Object.keys(INSTRUMENTS) as TunerInstrument[];

/** The headings the tuning picker lists instruments under, in its order; the same as the app's `InstrumentGroup`. */
export const INSTRUMENT_GROUPS: { name: string; instruments: TunerInstrument[] }[] = [
  { name: 'Guitars', instruments: ['Guitar', 'BaritoneGuitar', 'Guitar7', 'Guitar12'] },
  { name: 'Basses', instruments: ['Bass', 'Bass5'] },
  { name: 'Folk', instruments: ['Ukulele', 'Banjo', 'TenorBanjo', 'Mandolin'] },
  { name: 'Orchestral', instruments: ['Violin', 'Viola', 'Cello'] },
];

/** The lowest and highest MIDI notes a string of a custom tuning can be given, A0 and E6 */
export const MIN_CUSTOM_NOTE = 21;
export const MAX_CUSTOM_NOTE = 88;
/** The longest name a custom tuning can be given */
export const MAX_CUSTOM_NAME_LENGTH = 40;

export interface Tuning {
  /** Stable identifier, remembered to restore the selected tuning */
  id: string;
  instrument: TunerInstrument;
  /** MIDI note of each string, in display order (lowest string first) */
  strings: number[];
  /** Whether this tuning needs Pro (custom tunings always do) */
  isPlus: boolean;
  name: string;
  isCustom?: boolean;
}

/** Whether a tuning can be used without Pro. */
export function isAvailable(tuning: Tuning, isPlus: boolean): boolean {
  return isPlus || (!tuning.isPlus && !INSTRUMENTS[tuning.instrument].isPlus);
}

/** The Pro feature that using `tuning` is, or null if it needs none. */
export function proFeature(tuning: Tuning): ProFeature | null {
  return isAvailable(tuning, false) ? null : tuning.isCustom ? 'custom_tuning' : 'tuner_tuning';
}

/** A tuning's notes, e.g. "E A D G B E". */
export function tuningNotes(tuning: Tuning, useFlats: boolean, notation: ChordNotation = 'english'): string {
  return tuning.strings.map((midi) => displayChord(noteName(midi, useFlats), notation)).join(' ');
}

/** A tuning's instrument and name, e.g. "Guitar · Drop D". */
export function tuningLabel(tuning: Tuning): string {
  return `${INSTRUMENTS[tuning.instrument].name} · ${tuning.name}`;
}

/** How a custom tuning is stored; the same shape as the app's `StoredCustomTuning`. */
export interface StoredCustomTuning {
  id: string;
  instrument: string;
  name: string;
  strings: number[];
}

export function fromStored(stored: StoredCustomTuning): Tuning | null {
  if (!(stored.instrument in INSTRUMENTS) || !Array.isArray(stored.strings) || stored.strings.length === 0) return null;
  return {
    id: stored.id,
    instrument: stored.instrument as TunerInstrument,
    strings: stored.strings,
    isPlus: true,
    name: stored.name,
    isCustom: true,
  };
}

export function toStored(tuning: Tuning): StoredCustomTuning {
  return { id: tuning.id, instrument: tuning.instrument, name: tuning.name, strings: tuning.strings };
}

const t = (id: string, instrument: TunerInstrument, strings: number[], isPlus: boolean, name: string): Tuning => ({
  id,
  instrument,
  strings,
  isPlus,
  name,
});

export const GUITAR_STANDARD = t('guitar_standard', 'Guitar', [40, 45, 50, 55, 59, 64], false, 'Standard');

export const PRESETS: Tuning[] = [
  // 6-string guitar
  GUITAR_STANDARD,
  t('guitar_drop_d', 'Guitar', [38, 45, 50, 55, 59, 64], false, 'Drop D'),
  t('guitar_half_step_down', 'Guitar', [39, 44, 49, 54, 58, 63], true, 'Half step down'),
  t('guitar_full_step_down', 'Guitar', [38, 43, 48, 53, 57, 62], true, 'Full step down'),
  t('guitar_drop_c', 'Guitar', [36, 43, 48, 53, 57, 62], true, 'Drop C'),
  t('guitar_dadgad', 'Guitar', [38, 45, 50, 55, 57, 62], true, 'DADGAD'),
  t('guitar_open_g', 'Guitar', [38, 43, 50, 55, 59, 62], true, 'Open G'),
  t('guitar_open_d', 'Guitar', [38, 45, 50, 54, 57, 62], true, 'Open D'),
  t('guitar_open_e', 'Guitar', [40, 47, 52, 56, 59, 64], true, 'Open E'),
  // 12-string guitar: the four lowest courses are octave pairs, the top two are unison pairs
  t('guitar12_standard', 'Guitar12', [40, 52, 45, 57, 50, 62, 55, 67, 59, 59, 64, 64], false, 'Standard'),
  t('guitar12_drop_d', 'Guitar12', [38, 50, 45, 57, 50, 62, 55, 67, 59, 59, 64, 64], false, 'Drop D'),
  // 7-string guitar
  t('guitar7_standard', 'Guitar7', [35, 40, 45, 50, 55, 59, 64], true, 'Standard'),
  t('guitar7_drop_a', 'Guitar7', [33, 40, 45, 50, 55, 59, 64], true, 'Drop A'),
  // Baritone guitar: a 6-string with a longer scale, tuned a fourth (B), fifth (A) or major third (C) below standard
  t('baritone_b_standard', 'BaritoneGuitar', [35, 40, 45, 50, 54, 59], true, 'B Standard'),
  t('baritone_a_standard', 'BaritoneGuitar', [33, 38, 43, 48, 52, 57], true, 'A Standard'),
  t('baritone_c_standard', 'BaritoneGuitar', [36, 41, 46, 51, 55, 60], true, 'C Standard'),
  // 4-string bass
  t('bass_standard', 'Bass', [28, 33, 38, 43], false, 'Standard'),
  t('bass_drop_d', 'Bass', [26, 33, 38, 43], false, 'Drop D'),
  t('bass_half_step_down', 'Bass', [27, 32, 37, 42], true, 'Half step down'),
  t('bass_drop_c', 'Bass', [24, 31, 36, 41], true, 'Drop C'),
  // 5-string bass
  t('bass5_standard', 'Bass5', [23, 28, 33, 38, 43], false, 'Standard'),
  // Ukulele (standard is re-entrant: the G string is above middle C)
  t('ukulele_standard', 'Ukulele', [67, 60, 64, 69], false, 'Standard'),
  t('ukulele_low_g', 'Ukulele', [55, 60, 64, 69], true, 'Low G'),
  t('ukulele_baritone', 'Ukulele', [50, 55, 59, 64], true, 'Baritone'),
  // 5-string banjo (the short fifth string is first)
  t('banjo_open_g', 'Banjo', [67, 50, 55, 59, 62], false, 'Open G'),
  t('banjo_double_c', 'Banjo', [67, 48, 55, 60, 62], true, 'Double C'),
  // Tenor banjo
  t('tenor_banjo_standard', 'TenorBanjo', [48, 55, 62, 69], false, 'Standard'),
  // Pro instruments
  t('mandolin_standard', 'Mandolin', [55, 62, 69, 76], true, 'Standard'),
  t('violin_standard', 'Violin', [55, 62, 69, 76], true, 'Standard'),
  t('viola_standard', 'Viola', [48, 55, 62, 69], true, 'Standard'),
  t('cello_standard', 'Cello', [36, 43, 50, 57], true, 'Standard'),
];

/** The built-in tunings for an instrument; the first is its standard tuning. */
export function presetsFor(instrument: TunerInstrument): Tuning[] {
  return PRESETS.filter((p) => p.instrument === instrument);
}

export function presetById(id: string | null | undefined): Tuning | undefined {
  return PRESETS.find((p) => p.id === id);
}

/** The built-in or custom tuning with `id`, or undefined if there's none. */
export function findTuning(id: string, custom: Tuning[]): Tuning | undefined {
  return presetById(id) ?? custom.find((t) => t.id === id);
}

/** The tunings with the starred `ids`, in their order, without those that no longer exist. */
export function favoriteTunings(ids: string[], custom: Tuning[]): Tuning[] {
  return ids.map((id) => findTuning(id, custom)).filter((t): t is Tuning => t !== undefined);
}

/** The tuning the tuner uses: the saved one if the user can use it, or else its `freeFallback`; guitar standard if it isn't found. */
export function currentTuning(savedId: string, custom: Tuning[], isPlus: boolean): Tuning {
  const saved = findTuning(savedId, custom) ?? GUITAR_STANDARD;
  return isAvailable(saved, isPlus) ? saved : freeFallback(saved);
}

/**
 * The tuning to use when `selected` needs Pro but the user doesn't have it: the instrument's
 * free standard tuning, or 6-string guitar standard if the instrument needs Pro.
 */
export function freeFallback(selected: Tuning): Tuning {
  if (INSTRUMENTS[selected.instrument].isPlus) return GUITAR_STANDARD;
  return presetsFor(selected.instrument).find((p) => !p.isPlus) ?? GUITAR_STANDARD;
}

export const TUNER_MODES = ['Auto', 'Manual', 'Chromatic'] as const;
export type TunerMode = (typeof TUNER_MODES)[number];

/** Like "+4¢" or "−12¢", clamped to ±99. */
export function formatCents(cents: number): string {
  const rounded = Math.max(-99, Math.min(99, Math.round(cents)));
  return rounded > 0 ? `+${rounded}¢` : rounded < 0 ? `−${-rounded}¢` : '0¢';
}
