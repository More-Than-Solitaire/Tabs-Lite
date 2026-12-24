/** Which versions of a song the song page lists, and the tab types it lets you pick between. */

/** The type the song page shows first. It's always offered, even when a song has no chords yet. */
export const DEFAULT_TYPE = 'Chords';

/**
 * The kinds of tab with a name of their own, in the order of the type pills (any other type comes
 * after these, alphabetically). Tabs are stored as a `type` ("Chords" or "Tabs") plus an `instrument`
 * (blank for guitar), but older documents and Ultimate Guitar use only the combined name, so a kind is
 * named by that. Matches the app's `TabType`.
 */
const KINDS = [
  { name: 'Chords', type: 'Chords', instrument: '' },
  { name: 'Tabs', type: 'Tabs', instrument: '' },
  { name: 'Ukulele Chords', type: 'Chords', instrument: 'ukulele' },
  { name: 'Bass Tabs', type: 'Tabs', instrument: 'bass' },
  { name: 'Drum Tabs', type: 'Tabs', instrument: 'drums' },
];
const TYPE_ORDER = KINDS.map((k) => k.name);

/** Types whose content isn't text we can show. "Video" versions only hold a YouTube video ID. */
const UNDISPLAYABLE_TYPES = new Set(['Video']);

export interface Version {
  type: string;
  /** Blank or missing for guitar */
  instrument?: string;
  content: string;
}

/** Whether the tab page can show this version: it has text content of a type we render. */
export function canDisplay(tab: Version): boolean {
  return !UNDISPLAYABLE_TYPES.has(tab.type) && tab.content.trim() !== '';
}

/**
 * A version's kind, named as in `KINDS` whether it's stored as a combined name or as a type and an
 * instrument. Untyped versions count as chords (the app's default type), and a form on an instrument
 * without a kind of its own (piano chords) as that form, as in the app.
 */
export function typeOf(tab: Pick<Version, 'type' | 'instrument'>): string {
  const type = tab.type || DEFAULT_TYPE;
  const instrument = (tab.instrument ?? '').trim().toLowerCase();
  if (!instrument || instrument === 'guitar') return type;
  const form = KINDS.find((k) => k.name.toLowerCase() === type.toLowerCase());
  if (!form || form.instrument) return type;
  return KINDS.find((k) => k.type === form.type && k.instrument === instrument)?.name ?? type;
}

/** The instruments other than guitar a tab can be for, by the ID in its `instrument`, and what its type is called before "Tabs" or "Chords" */
const INSTRUMENT_NAMES: Record<string, string> = {
  '7-string guitar': '7-String Guitar',
  bass: 'Bass',
  ukulele: 'Ukulele',
  banjo: 'Banjo',
  'tenor banjo': 'Tenor Banjo',
  drums: 'Drum',
};

/** Each combined type, such as "Bass Tabs", with the form and instrument it stands for */
export const INSTRUMENT_TYPES = Object.entries(INSTRUMENT_NAMES).flatMap(([instrument, name]) =>
  ['Tabs', 'Chords'].map((form) => ({ type: `${name} ${form}`, form, instrument })),
);

/** `typeOf`, but always with the instrument ("Banjo Tabs"), to show it and to know its tunings */
export function fullTypeOf(tab: Pick<Version, 'type' | 'instrument'>): string {
  const type = typeOf(tab);
  const instrument = (tab.instrument ?? '').trim().toLowerCase();
  return INSTRUMENT_TYPES.find((t) => t.form === type && t.instrument === instrument)?.type ?? type;
}

export interface TypeCount {
  type: string;
  count: number;
}

/** The types to offer, with how many displayable versions each has. Chords always comes first. */
export function typeCounts(tabs: Version[]): TypeCount[] {
  const counts = new Map<string, number>([[DEFAULT_TYPE, 0]]);
  for (const tab of tabs) {
    if (!canDisplay(tab)) continue;
    const type = typeOf(tab);
    counts.set(type, (counts.get(type) ?? 0) + 1);
  }
  const rank = (type: string) => {
    const i = TYPE_ORDER.indexOf(type);
    return i === -1 ? TYPE_ORDER.length : i;
  };
  return [...counts.entries()]
    .map(([type, count]) => ({ type, count }))
    .sort((a, b) => rank(a.type) - rank(b.type) || a.type.localeCompare(b.type));
}

/** The type to show: the requested one if it's offered, otherwise chords. */
export function selectedType(requested: string | null | undefined, offered: TypeCount[]): string {
  return requested && offered.some((t) => t.type === requested) ? requested : DEFAULT_TYPE;
}

/**
 * What the tab page's version menu lists, like the app's: the song's displayable versions of the same type as `current`,
 * most voted first. `current` is always in it, though `versions` leaves out private and pending tabs.
 */
export function versionOptions<T extends Version & { id: string; votes: number }>(versions: T[], current: T): T[] {
  const others = versionsOfType(versions, typeOf(current)).filter((tab) => tab.id !== current.id);
  return [current, ...others].sort((a, b) => b.votes - a.votes);
}

/** The displayable versions of one type, keeping their order. */
export function versionsOfType<T extends Version>(tabs: T[], type: string): T[] {
  return tabs.filter((tab) => canDisplay(tab) && typeOf(tab) === type);
}
