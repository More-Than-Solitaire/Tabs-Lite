import { forgetSong, isForgottenIn, parsePlayHistory, recordOpened, recordPlayed, type PlayedTab, type SongPlays } from '../model/playHistory';
import { isPrivate } from '../model/sharing';
import type { Tab } from '../model/tab';
import { loadPreferences } from './settings';
import { stored } from './stored';

/** The tabs opened and played in this browser, the last opened first. It never leaves the browser. */
const history = stored<PlayedTab[]>('tabslite:play-history', parsePlayHistory, () => []);

export const usePlayHistory = history.use;

/** How long songs stay where they are after they're played, in ms, which is long enough to go through the list in one sitting */
const ORDER_KEPT_FOR_MS = 4 * 3_600_000;

/** The plays songs are sorted by, and since when: a song that moved as soon as it was played would take the list, and the next song, with it */
let held: { plays: SongPlays; since: number } | null = null;

/** The plays to sort songs by: the ones they already were sorted by, or the `latest` if there are none or one was forgotten since */
export function playsToSortBy(latest: SongPlays): SongPlays {
  if (!held || isForgottenIn(held.plays, latest)) held = { plays: latest, since: Date.now() };
  return held.plays;
}

/** Sorts by the latest plays from now on, as when the user picks an order. Without `always`, only if it was hours ago. Returns whether it does. */
export function sortByLatestPlays(always = true): boolean {
  if (!held || (!always && Date.now() - held.since < ORDER_KEPT_FOR_MS)) return false;
  held = null;
  return true;
}

/** Puts `tab` in the history as opened now, unless the user turned it off */
export function onTabOpened(tab: Tab): void {
  if (loadPreferences().keepPlayHistory) history.update((h) => recordOpened(h, tab, isPrivate(tab), Date.now()));
}

/** Notes that the tab, opened before, is being played now */
export function onTabPlayed(tabId: string): void {
  if (loadPreferences().keepPlayHistory) history.update((h) => recordPlayed(h, tabId, Date.now()));
}

/** Forgets that a song was opened or played. Returns a function that undoes it. */
export function forgetPlayed(tabId: string, songId: string): () => void {
  const before = history.get();
  const after = history.update((h) => forgetSong(h, tabId, songId));
  const removed = before.filter((p) => !after.includes(p));
  return () => history.update((h) => [...h, ...removed.filter((p) => !h.some((q) => q.tabId === p.tabId))].sort((a, b) => b.openedAt - a.openedAt));
}

/** Forgets every song that was opened or played */
export function clearPlayHistory(): void {
  history.update(() => []);
}
