/** Which versions of a song the song page lists, and the tab types it lets you pick between. */

/** The type the song page shows first. It's always offered, even when a song has no chords yet. */
export const DEFAULT_TYPE = 'Chords';

/** Order of the type pills; any other type comes after these, alphabetically. */
const TYPE_ORDER = ['Chords', 'Tabs', 'Ukulele Chords', 'Bass Tabs', 'Drum Tabs'];

/** Types whose content isn't text we can show. "Video" versions only hold a YouTube video ID. */
const UNDISPLAYABLE_TYPES = new Set(['Video']);

/**
 * The status of a tab taken down for legal reasons (usually at the copyright holder's request). The
 * server keeps its details, so it can be listed as removed, but not its content.
 */
export const TAKEDOWN_STATUS = 'takedown';

export interface Version {
  type: string;
  content: string;
  status?: string;
}

/** Whether this version was taken down for legal reasons. */
export function isTakenDown(tab: Version): boolean {
  return tab.status === TAKEDOWN_STATUS;
}

/** Whether the tab page can show this version: it has text content of a type we render. */
export function canDisplay(tab: Version): boolean {
  return !UNDISPLAYABLE_TYPES.has(tab.type) && tab.content.trim() !== '';
}

/** Whether the song page lists this version: it can be shown, or it was taken down (listed as removed). */
export function isListed(tab: Version): boolean {
  return canDisplay(tab) || (isTakenDown(tab) && !UNDISPLAYABLE_TYPES.has(tab.type));
}

/** A version's type, with untyped versions counted as chords (the app's default type). */
export function typeOf(tab: Pick<Version, 'type'>): string {
  return tab.type || DEFAULT_TYPE;
}

export interface TypeCount {
  type: string;
  count: number;
}

/**
 * The types to offer, with how many displayable versions each has. Chords always comes first. A type
 * whose only versions were taken down is offered with a count of 0, so they can still be seen.
 */
export function typeCounts(tabs: Version[]): TypeCount[] {
  const counts = new Map<string, number>([[DEFAULT_TYPE, 0]]);
  for (const tab of tabs) {
    if (!isListed(tab)) continue;
    const type = typeOf(tab);
    counts.set(type, (counts.get(type) ?? 0) + (canDisplay(tab) ? 1 : 0));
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

/** The listed versions of one type, keeping their order, with the ones taken down last. */
export function versionsOfType<T extends Version>(tabs: T[], type: string): T[] {
  const listed = tabs.filter((tab) => isListed(tab) && typeOf(tab) === type);
  return [...listed.filter((tab) => !isTakenDown(tab)), ...listed.filter(isTakenDown)];
}

/**
 * The copy of a tab to keep after downloading it again: the download, except that a tab taken down
 * since it was saved (so it was downloaded without content) keeps the saved copy's content.
 */
export function keepSavedContent<T extends Version>(downloaded: T, saved: T | undefined): T {
  if (!isTakenDown(downloaded) || downloaded.content.trim() !== '' || !saved || saved.content.trim() === '') return downloaded;
  return { ...downloaded, content: saved.content };
}
