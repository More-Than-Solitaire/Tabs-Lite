/** Narrowing a list of songs down, as `SongFilter` does in the app; keep them in step. */
import { findByText } from './searchText';
import { SEARCH_KINDS } from './songSearch';
import { DIFFICULTIES } from './newTab';
import { kindOf } from './savedSearch';
import type { Tab } from './tab';

/** What songs can be filtered by, in the order it's offered, by what metrics call it */
export const FILTER_GROUPS = ['tags', 'playlists', 'kind', 'difficulty', 'capo', 'tuning'] as const;
export type FilterGroup = (typeof FILTER_GROUPS)[number];

/** Whether a group's values come from the tab itself, so they're only known once it's downloaded */
export const isTabDetail = (group: FilterGroup): boolean => group !== 'tags' && group !== 'playlists';

/** A tab as it's filtered: one that isn't downloaded has only its names, and matches no kind, difficulty, capo or tuning */
export type FilteredTab = Pick<Tab, 'id' | 'songName' | 'artistName'> & Partial<Tab>;

/** Groups of which a song must have every picked value; of the others, any will do */
const NEEDS_ALL: readonly FilterGroup[] = ['tags', 'playlists'];

/** A value to filter by: `<group>:<value>`, such as `kind:Chords`, `capo:0` for none, or a playlist's or tag's ID */
export type FilterValue = `${FilterGroup}:${string}`;

/** The group of `value` */
export const groupOf = (value: FilterValue) => value.slice(0, value.indexOf(':')) as FilterGroup;
/** What `value` is in its group */
export const nameOf = (value: FilterValue) => value.slice(value.indexOf(':') + 1);

/** What the user narrows a list down to: what they typed (`searchText.ts`), and the values they picked */
export interface SongFilter {
  text: string;
  picked: readonly FilterValue[];
}

export const NO_FILTER: SongFilter = { text: '', picked: [] };

/** `filter` with `value` picked, or not if it was */
export const toggleValue = (filter: SongFilter, value: FilterValue): SongFilter => ({
  ...filter,
  picked: filter.picked.includes(value) ? filter.picked.filter((v) => v !== value) : [...filter.picked, value],
});

/** A value to pick, and how many songs would be left with it */
export interface FilterOption {
  value: FilterValue;
  count: number;
  picked: boolean;
}

export interface FilteredSongs<T> {
  /** The items that match, in the order they were given */
  items: T[];
  /** The values to pick in each group: ones some song that matches the rest of the filter has, and the picked ones. Groups that can't narrow down the unfiltered list are left out. */
  options: Partial<Record<FilterGroup, FilterOption[]>>;
}

/** The songs of a playlist or tag, as the filter needs them */
interface SongSet {
  id: string;
  entries: readonly { tabId: string }[];
}

/** The items `filter` leaves. An item whose `tab` isn't known yet only matches an empty filter. */
export function filterSongs<T>(
  items: readonly T[],
  filter: SongFilter,
  { playlists = [], tags = [] }: { playlists?: readonly SongSet[]; tags?: readonly SongSet[] },
  tab: (item: T) => FilteredTab | undefined,
): FilteredSongs<T> {
  const membersOf = (group: FilterGroup, sets: readonly SongSet[]) => sets.map((s) => ({ value: `${group}:${s.id}` as FilterValue, tabIds: new Set(s.entries.map((e) => e.tabId)) }));
  const members = [...membersOf('tags', tags), ...membersOf('playlists', playlists)];
  const songs = items.map((item) => ({ item, tab: tab(item), values: valuesOf(tab(item), members) }));
  const withText = findByText(songs, filter.text, (song) => song.tab);
  const pickedOf = (group: FilterGroup) => filter.picked.filter((v) => groupOf(v) === group);
  const matches = (song: (typeof songs)[number], group: FilterGroup) => {
    const picked = pickedOf(group);
    if (!picked.length) return true;
    return NEEDS_ALL.includes(group) ? picked.every((v) => song.values.has(v)) : picked.some((v) => song.values.has(v));
  };
  const count = (list: typeof songs, group: FilterGroup) => {
    const counts = new Map<FilterValue, number>();
    for (const song of list) for (const value of song.values) if (groupOf(value) === group) counts.set(value, (counts.get(value) ?? 0) + 1);
    return counts;
  };

  const options: FilteredSongs<T>['options'] = {};
  for (const group of FILTER_GROUPS) {
    const picked = pickedOf(group);
    const narrows = [...count(songs, group).values()].some((n) => n < songs.length);
    if (!narrows && !picked.length) continue;
    // the picked values of a group where any will do don't change what its other values would leave
    const others = FILTER_GROUPS.filter((g) => g !== group || NEEDS_ALL.includes(g));
    const counts = count(withText.filter((song) => others.every((g) => matches(song, g))), group);
    options[group] = [...new Set([...counts.keys(), ...picked])]
      .map((value) => ({ value, count: counts.get(value) ?? 0, picked: picked.includes(value) }))
      .sort((a, b) => orderOf(a.value) - orderOf(b.value) || b.count - a.count);
  }
  return { items: withText.filter((song) => FILTER_GROUPS.every((g) => matches(song, g))).map((song) => song.item), options };
}

/** Where a kind, difficulty or capo goes in its group; tags, playlists and tunings are equal, for the ones with most songs to be first */
function orderOf(value: FilterValue): number {
  const name = nameOf(value);
  switch (groupOf(value)) {
    case 'kind':
      return (SEARCH_KINDS as readonly string[]).indexOf(name);
    case 'difficulty':
      return (DIFFICULTIES as readonly string[]).indexOf(name);
    case 'capo':
      return Number(name);
    default:
      return 0;
  }
}

/** Every value `tab` can be filtered by; a difficulty or tuning that isn't known is left out */
function valuesOf(tab: FilteredTab | undefined, members: { value: FilterValue; tabIds: Set<string> }[]): Set<FilterValue> {
  const values = new Set<FilterValue>();
  if (!tab) return values;
  for (const { value, tabIds } of members) if (tabIds.has(tab.id)) values.add(value);
  const { type, instrument, difficulty: level, capo, tuning } = tab;
  if (type === undefined || instrument === undefined || level === undefined || capo === undefined || tuning === undefined) return values;
  const kind = kindOf({ type, instrument });
  if (kind) values.add(`kind:${kind}`);
  const difficulty = DIFFICULTIES.find((d) => d === level.toLowerCase());
  if (difficulty) values.add(`difficulty:${difficulty}`);
  values.add(`capo:${capo}`);
  if (tuning.trim()) values.add(`tuning:${tuning.trim()}`);
  return values;
}
