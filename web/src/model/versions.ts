/** Which versions of a song the song page lists, and the tab types it lets you pick between. */

/** The type the song page shows first. It's always offered, even when a song has no chords yet. */
export const DEFAULT_TYPE = 'Chords';

/** Order of the type pills; any other type comes after these, alphabetically. */
const TYPE_ORDER = ['Chords', 'Tabs', 'Ukulele Chords', 'Bass Tabs', 'Drum Tabs'];

/** Types whose content isn't text we can show. "Video" versions only hold a YouTube video ID. */
const UNDISPLAYABLE_TYPES = new Set(['Video']);

export interface Version {
  type: string;
  content: string;
}

/** Whether the tab page can show this version: it has text content of a type we render. */
export function canDisplay(tab: Version): boolean {
  return !UNDISPLAYABLE_TYPES.has(tab.type) && tab.content.trim() !== '';
}

/** A version's type, with untyped versions counted as chords (the app's default type). */
export function typeOf(tab: Pick<Version, 'type'>): string {
  return tab.type || DEFAULT_TYPE;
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

/** The displayable versions of one type, keeping their order. */
export function versionsOfType<T extends Version>(tabs: T[], type: string): T[] {
  return tabs.filter((tab) => canDisplay(tab) && typeOf(tab) === type);
}
