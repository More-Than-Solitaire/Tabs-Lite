import { forgetSong, parsePlayHistory, recordOpened, recordPlayed, type PlayedTab } from '../model/playHistory';
import { isPrivate } from '../model/sharing';
import type { Tab } from '../model/tab';
import { loadPreferences } from './settings';
import { stored } from './stored';

/** The tabs opened and played in this browser, the last opened first. It never leaves the browser. */
const history = stored<PlayedTab[]>('tabslite:play-history', parsePlayHistory, () => []);

export const usePlayHistory = history.use;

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
