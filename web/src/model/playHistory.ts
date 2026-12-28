/**
 * Which tabs were opened and played in this browser, as the app's `PlayHistoryRepository` keeps on a device. It's never sent anywhere,
 * and isn't in backup files. Pure functions only, so they're unit tested directly.
 */
import { isObject } from './parse';
import type { Tab } from './tab';

/** Which of the tabs in the history to look for: every one that was opened, or only the ones that were played */
export type Recent = 'opened' | 'played';
export const RECENTS: readonly Recent[] = ['opened', 'played'];

/** What's shown of a song in the history */
type SongFacts = Pick<Tab, 'songId' | 'songName' | 'artistName' | 'type' | 'instrument'>;

/** One tab in the history, however often it was opened */
export interface PlayedTab {
  tabId: string;
  /** Kept with it, since the browser only saves the last few tabs opened; null for a private tab, whose name mustn't outlive its copy */
  song: SongFacts | null;
  /** When it was last opened, in ms since the epoch */
  openedAt: number;
  /** When it was last played, in ms since the epoch; null if it was only opened */
  playedAt: number | null;
}

/** How long the history goes back, in ms: a year */
export const KEPT_FOR_MS = 365 * 86_400_000;
/** The most tabs kept, for the history to stay a small part of what a browser lets a site store */
export const MAX_TABS = 1000;
/** How long a tab is on screen before it counts as played rather than only looked at, in ms */
export const PLAYED_AFTER_MS = 60_000;

/** `history` with `tab` opened now, without what's older than a year */
export function recordOpened(history: readonly PlayedTab[], tab: Pick<Tab, 'id' | keyof SongFacts>, isPrivate: boolean, now: number): PlayedTab[] {
  const { id, songId, songName, artistName, type, instrument } = tab;
  const playedAt = history.find((p) => p.tabId === id)?.playedAt ?? null;
  const opened: PlayedTab = { tabId: id, song: isPrivate ? null : { songId, songName, artistName, type, instrument }, openedAt: now, playedAt };
  return [opened, ...history.filter((p) => p.tabId !== id && p.openedAt >= now - KEPT_FOR_MS)].slice(0, MAX_TABS);
}

/** `history` with the tab played now, unless it was cleared since the tab was opened */
export const recordPlayed = (history: readonly PlayedTab[], tabId: string, now: number): PlayedTab[] => history.map((p) => (p.tabId === tabId ? { ...p, playedAt: now } : p));

/** Whether two versions are of the same song; "0" is a song that isn't known */
const isSameSong = (a: string | undefined, b: string | undefined) => !!a && a !== '0' && a === b;

/** `history` without the tab, and without every other version of its song, since they're shown as one */
export function forgetSong(history: readonly PlayedTab[], tabId: string, songId: string | undefined): PlayedTab[] {
  return history.filter((p) => p.tabId !== tabId && !isSameSong(p.song?.songId, songId));
}

/** A stored history, without anything in it that can't be read */
export function parsePlayHistory(value: unknown): PlayedTab[] {
  return (Array.isArray(value) ? value : []).filter(isObject).flatMap((p): PlayedTab[] => {
    if (typeof p.tabId !== 'string' || typeof p.openedAt !== 'number') return [];
    const text = (field: unknown) => (typeof field === 'string' ? field : '');
    const song = isObject(p.song)
      ? { songId: text(p.song.songId), songName: text(p.song.songName), artistName: text(p.song.artistName), type: text(p.song.type), instrument: text(p.song.instrument) }
      : null;
    return [{ tabId: p.tabId, song, openedAt: p.openedAt, playedAt: typeof p.playedAt === 'number' ? p.playedAt : null }];
  });
}

/**
 * Calls `onPlayed` once a tab counts as played: when it has been on screen for a minute in all, or at once when something starts that says
 * it's being played, such as autoscroll. As the app's `PlayRecorder`.
 */
export function playTimer(onPlayed: () => void) {
  let remaining = PLAYED_AFTER_MS;
  let shownSince: number | null = null;
  let timer: ReturnType<typeof setTimeout> | undefined;
  let done = false;
  const finish = () => {
    if (done) return;
    done = true;
    clearTimeout(timer);
    onPlayed();
  };
  return {
    /** The tab came on screen, or left it */
    shown(visible: boolean) {
      if (done || visible === (shownSince !== null)) return;
      if (visible) {
        shownSince = Date.now();
        timer = setTimeout(finish, remaining);
      } else {
        clearTimeout(timer);
        // the clock may have been changed meanwhile
        remaining -= Math.min(remaining, Math.max(0, Date.now() - shownSince!));
        shownSince = null;
      }
    },
    /** Something started that says it's being played */
    playing: finish,
    /** The page was left */
    stop() {
      done = true;
      clearTimeout(timer);
    },
  };
}
