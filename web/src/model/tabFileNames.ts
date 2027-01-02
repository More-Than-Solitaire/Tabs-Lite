/**
 * The names of tab files in a folder: which ones can be imported and what song they name. Ported from the import half of the app's
 * `TabFileNames.kt`; test/tabFileNames.test.ts has the same cases as `TabFileNamesTest`.
 */
import type { TabFileSong } from './tabFile';

/** The extensions of the text files `readTabFile` reads: plain text and the ones ChordPro files use */
const TAB_EXTENSIONS = new Set(['txt', 'tab', 'cho', 'chordpro', 'chopro', 'crd', 'chord', 'pro']);

/** A track number before the song's name: `01 - `, `1. ` or `3) `, but not the one in `99 Luftballons` */
const TRACK_NUMBER = /^\d{1,4}\s*(-|\.|\))\s+/;

/** What separates a song's name and its artist */
const SEPARATOR = /\s+[-–—]\s+/;

/** Whether the file is one a folder import reads, by its extension; hidden files aren't */
export function isTabFile(fileName: string): boolean {
  const dot = fileName.lastIndexOf('.');
  return dot > 0 && !fileName.startsWith('.') && TAB_EXTENSIONS.has(fileName.slice(dot + 1).toLowerCase());
}

/**
 * The songs a file's name may mean, likeliest first. `A - B` is song A by B, as the app names its files, or the other way around, as
 * others do; a name without an artist is just a song's.
 */
export function songsNamedBy(fileName: string): TabFileSong[] {
  const dot = fileName.lastIndexOf('.');
  const base = dot < 0 ? fileName : fileName.slice(0, dot);
  // underscores stand for spaces only in a name without any
  const spaced = base.includes(' ') ? base : base.replaceAll('_', ' ');
  const name = spaced.trim().replace(TRACK_NUMBER, '').trim();
  const separator = SEPARATOR.exec(name);
  const parts = separator ? [name.slice(0, separator.index), name.slice(separator.index + separator[0].length)] : [name];
  const [first, second] = parts.map((part) => part.trim()).filter(Boolean);
  if (!first) return [];
  if (!second) return [{ title: first, artist: null }];
  return [
    { title: first, artist: second },
    { title: second, artist: first },
  ];
}

/** `name`, or if it's in `taken` (in any case), the first of `name (2)`, `name (3)`, ... that isn't */
export function unusedName(name: string, taken: readonly string[]): string {
  const used = new Set(taken.map((t) => t.trim().toLowerCase()));
  let unused = name;
  for (let number = 2; used.has(unused.toLowerCase()); number++) unused = `${name} (${number})`;
  return unused;
}

/** Sorts names as people do: ignoring case, and `2` before `10` */
export function compareNames(a: string, b: string): number {
  const partsA = a.toLowerCase().match(/\d+|\D+/g) ?? [];
  const partsB = b.toLowerCase().match(/\d+|\D+/g) ?? [];
  for (let i = 0; i < Math.min(partsA.length, partsB.length); i++) {
    const order = compareParts(partsA[i], partsB[i]);
    if (order) return order;
  }
  return partsA.length - partsB.length || compareText(a, b);
}

const compareText = (a: string, b: string): number => (a < b ? -1 : a > b ? 1 : 0);

/** Compares digits by their value, and anything else as text */
function compareParts(a: string, b: string): number {
  if (!/^\d/.test(a) || !/^\d/.test(b)) return compareText(a, b);
  const valueA = a.replace(/^0+/, '');
  const valueB = b.replace(/^0+/, '');
  return valueA.length - valueB.length || compareText(valueA, valueB);
}
