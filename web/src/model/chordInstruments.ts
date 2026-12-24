/**
 * The instruments and tunings chord diagrams can be shown in, and which need Tabs Lite Pro. Matches
 * the app's `Instrument` and `ChordTuning`; keep the two in step.
 */

/** Instruments whose chord shapes come from Firestore (`chordVariations/{firestoreId}/{tuning}`). */
export type StringInstrument = 'guitar' | 'bass' | 'ukulele' | 'banjo' | 'tenorBanjo';
/** Piano voicings are computed from the chord name instead. */
export type ChordInstrument = StringInstrument | 'piano';

export interface ChordTuning {
  /** The open strings, lowest-numbered course on the left; also the tuning's Firestore collection. */
  notes: string;
  /** The name people know it by, if it has one. */
  name?: string;
  /** Whether it needs Tabs Lite Pro. Only each instrument's standard tuning (its first) is free. */
  pro: boolean;
}

export interface InstrumentInfo {
  id: ChordInstrument;
  label: string;
  pro: boolean;
}

export const INSTRUMENTS: InstrumentInfo[] = [
  { id: 'guitar', label: 'Guitar', pro: false },
  { id: 'bass', label: 'Bass', pro: false },
  { id: 'ukulele', label: 'Ukulele', pro: false },
  { id: 'banjo', label: 'Banjo', pro: false },
  { id: 'tenorBanjo', label: 'Tenor banjo', pro: true },
  { id: 'piano', label: 'Piano', pro: false },
];

/** The instrument document under `chordVariations`. */
export const FIRESTORE_IDS: Record<StringInstrument, string> = {
  guitar: 'guitar',
  bass: 'bass',
  ukulele: 'ukulele',
  banjo: 'banjo',
  tenorBanjo: 'tenor banjo',
};

const free = (notes: string, name?: string): ChordTuning => ({ notes, name, pro: false });
const pro = (notes: string, name?: string): ChordTuning => ({ notes, name, pro: true });

/**
 * Each instrument's tunings, standard first. Firestore can't list collections from the browser, so
 * these must match the collections under `chordVariations`.
 */
export const TUNINGS: Record<StringInstrument, ChordTuning[]> = {
  guitar: [
    free('E A D G B E', 'Standard'),
    pro('D A D G B E', 'Drop D'),
    pro('Eb Ab Db Gb Bb Eb', 'Half step down'),
    pro('D A D G A D', 'DADGAD'),
    pro('D A D F# A D', 'Open D'),
    pro('D G D G B D', 'Open G'),
    pro('E B E G# B E', 'Open E'),
    pro('C G C F A D', 'Drop C'),
    pro('C# F# B E G# C#', 'C# Standard'),
    pro('C F Bb Eb G C', 'C Standard'),
    pro('B E A D F# B', 'B Standard'),
    pro('B F# B E G# C#', 'Drop B'),
    pro('Bb F Bb Eb G C', 'Drop Bb'),
    pro('D A D G B D', 'Double Drop D'),
    pro('C G C G C E', 'Open C'),
  ],
  bass: [free('E A D G', 'Standard'), pro('D A D G', 'Drop D'), pro('Eb Ab Db Gb', 'Half step down'), pro('C G C F', 'Drop C')],
  ukulele: [free('G C E A', 'Standard'), pro('D G B E', 'Baritone')],
  banjo: [
    free('G D G B D', 'Open G'),
    pro('G C G C D', 'Double C'),
    pro('G C G B D', 'Drop C'),
    pro('G D G C D', 'Sawmill'),
    pro('F# D F# A D', 'Open D'),
    pro('A D A D E', 'Double D'),
  ],
  tenorBanjo: [free('C G D A', 'Standard'), pro('G D A E', 'Irish')],
};

export const isStringInstrument = (i: ChordInstrument): i is StringInstrument => i !== 'piano';

export const instrumentInfo = (id: ChordInstrument): InstrumentInfo => INSTRUMENTS.find((i) => i.id === id) ?? INSTRUMENTS[0];

export const standardTuning = (instrument: StringInstrument): ChordTuning => TUNINGS[instrument][0];

/** "Drop D (D A D G B E)", or just the notes for a tuning without a name. */
export const tuningLabel = (t: ChordTuning): string => (t.name ? `${t.name} (${t.notes})` : t.notes);

/**
 * The names under a chord diagram's strings, leftmost first: the tuning's notes, with the highest string in lower case
 * when another string has the same note. Same rule as the app's `ChordTuning.stringLabels`.
 */
export function stringLabels(instrument: StringInstrument, tuning: ChordTuning): string[] {
  const names = tuning.notes.split(' ');
  // the 5-string banjo's short 5th string is its highest; on the others it's string 1
  const highest = instrument === 'banjo' ? 0 : names.length - 1;
  const repeated = names.some((name, i) => i !== highest && name === names[highest]);
  return names.map((name, i) => (i === highest && repeated ? name.toLowerCase() : name));
}

/** Whether someone can show chords in this instrument and tuning. */
export function isAvailable(instrument: ChordInstrument, tuning: ChordTuning | null, isPlus: boolean): boolean {
  return isPlus || (!instrumentInfo(instrument).pro && !tuning?.pro);
}

export interface ChordChoice {
  instrument: ChordInstrument;
  /** Null for piano. */
  tuning: ChordTuning | null;
}

/**
 * The instrument and tuning to show chords in: the chosen ones, falling back to guitar and the
 * standard tuning when the choice needs Tabs Lite Pro and `isPlus` is false, or is unknown (e.g.
 * stored by a newer version).
 */
export function chordChoice(
  prefs: { instrument: string; chordTunings?: Partial<Record<string, string>> },
  isPlus: boolean,
): ChordChoice {
  let instrument = INSTRUMENTS.find((i) => i.id === prefs.instrument)?.id ?? 'guitar';
  if (instrumentInfo(instrument).pro && !isPlus) instrument = 'guitar';
  if (!isStringInstrument(instrument)) return { instrument, tuning: null };
  const chosen = TUNINGS[instrument].find((t) => t.notes === prefs.chordTunings?.[instrument]);
  const tuning = chosen && (!chosen.pro || isPlus) ? chosen : standardTuning(instrument);
  return { instrument, tuning };
}
