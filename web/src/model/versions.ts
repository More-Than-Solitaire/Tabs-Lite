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

/** One section of the version menu: a song's versions of one kind, where Chords are those for every instrument */
export interface VersionGroup<T> {
  /** What the section is called, such as "Chords" or "Bass Tabs" */
  kind: string;
  /** Most voted first; never empty */
  versions: T[];
}

/** The section of the version menu a version is in */
function versionKind(tab: Version): string {
  const type = fullTypeOf(tab);
  if (type === 'Tabs') return 'Guitar Tabs';
  return type === DEFAULT_TYPE || type.endsWith(` ${DEFAULT_TYPE}`) ? DEFAULT_TYPE : type;
}

/** The sections' order, after the one of the tab shown; the app's `NewTabKind` */
const KIND_ORDER = [
  DEFAULT_TYPE,
  'Guitar Tabs',
  '7-String Guitar Tabs',
  'Bass Tabs',
  'Ukulele Tabs',
  'Banjo Tabs',
  'Tenor Banjo Tabs',
  'Drum Tabs',
];

/**
 * The sections of the version menu of the tab `current`, like the app's: its own kind first, then the others the song has.
 * `current` is always in it, though `versions` leaves out private and pending tabs.
 */
export function versionGroups<T extends Version & { id: string; votes: number }>(versions: T[], current: T): VersionGroup<T>[] {
  const groups = new Map<string, T[]>([[versionKind(current), [current]]]);
  for (const tab of versions) {
    if (tab.id === current.id || !canDisplay(tab)) continue;
    const kind = versionKind(tab);
    groups.set(kind, [...(groups.get(kind) ?? []), tab]);
  }
  const rank = (kind: string) => {
    if (kind === versionKind(current)) return -1;
    const i = KIND_ORDER.indexOf(kind);
    return i === -1 ? KIND_ORDER.length : i;
  };
  return [...groups]
    .map(([kind, ofKind]) => ({ kind, versions: ofKind.sort((a, b) => b.votes - a.votes) }))
    .sort((a, b) => rank(a.kind) - rank(b.kind) || a.kind.localeCompare(b.kind));
}

/** What the version menu says when `groups` has nothing else to switch to, or no other section; null when it has both */
export function noOthersText(groups: VersionGroup<unknown>[]): string | null {
  if (groups.length > 1) return null;
  return groups[0].versions.length === 1 ? 'This is the only version of this song.' : 'This song has no other types of tab.';
}

/** The instrument a chord sheet is for ("Ukulele"), which tells it apart in the menu's Chords section; blank for guitar and tablature */
export function chordsInstrument(tab: Pick<Version, 'type' | 'instrument'>): string {
  const type = fullTypeOf(tab);
  if (type.endsWith(` ${DEFAULT_TYPE}`)) return type.slice(0, -DEFAULT_TYPE.length - 1);
  // chords for piano have no type of their own
  return type === DEFAULT_TYPE && tab.instrument?.trim().toLowerCase() === 'piano' ? 'Piano' : '';
}

/** The version most people rated, or undefined if there are none */
export function mostVoted<T extends { votes: number }>(versions: T[]): T | undefined {
  return versions.reduce<T | undefined>((best, tab) => (best && best.votes >= tab.votes ? best : tab), undefined);
}

/** The displayable versions of one type, keeping their order. */
export function versionsOfType<T extends Version>(tabs: T[], type: string): T[] {
  return tabs.filter((tab) => canDisplay(tab) && typeOf(tab) === type);
}
