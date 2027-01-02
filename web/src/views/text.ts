import type { Plays, Recent } from '../model/playHistory';
import type { SortBy } from '../model/sortBy';
import { runsAsApp } from '../store/install';
import { isIos } from './links';

/** `text` with its first letter in upper case. */
export const capitalize = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);

/** What tells a version of a song apart from the others, as in the app: its capo, key and difficulty, whichever it has. */
export const versionDetails = (version: { capo: number; tonality: string; difficulty: string }): string =>
  [version.capo > 0 && `Capo ${version.capo}`, version.tonality, capitalize(version.difficulty)].filter(Boolean).join(' · ');

/** Where the site keeps what isn't synced, as its user knows it: "on this device" in the installed app, which shows no browser */
export const inThisPlace = (): string => (runsAsApp() ? 'on this device' : 'in this browser');

/** Whether the browser may delete what the site keeps by itself: Safari does after 7 days of use without a visit, but not to an installed app */
export const mayForgetLibrary = (): boolean => isIos() && !runsAsApp();

/** How many songs a playlist has, like `1 song` or `12 songs` */
export const songCount = (count: number): string => (count === 1 ? '1 song' : `${count} songs`);

/** How long before `now` something at `at` was, like `2 hours ago` or `3 months ago`; both in ms since the epoch */
export function longAgo(at: number, now = Date.now()): string {
  const minutes = Math.max(1, Math.floor((now - at) / 60_000));
  const days = Math.floor(minutes / 1440);
  const [count, unit]: [number, Intl.RelativeTimeFormatUnit] =
    minutes < 60
      ? [minutes, 'minute']
      : days < 1
        ? [Math.floor(minutes / 60), 'hour']
        : days < 7
          ? [days, 'day']
          : days < 30
            ? [Math.floor(days / 7), 'week']
            : days < 365
              ? [Math.min(Math.floor(days / 30), 11), 'month'] // 360 days are not yet a year
              : [Math.floor(days / 365), 'year'];
  // not by the browser's language, as the words around it are English
  return new Intl.RelativeTimeFormat('en', { numeric: unit === 'day' ? 'auto' : 'always' }).format(-count, unit);
}

/** What a song added at `dateAdded` (0 if that isn't known) says about its `plays` in a list in `sortBy`'s order, or null if it isn't sorted by them */
export function playsLabel(sortBy: SortBy, plays: Plays | null | undefined, dateAdded: number): string | null {
  if (sortBy === 'mostPlayed') return !plays ? 'No recorded plays' : `Played ${plays.count} ${plays.count === 1 ? 'time' : 'times'} in the past year`;
  if (sortBy !== 'notPlayedRecently') return null;
  if (plays) return `Last played ${longAgo(plays.lastAt)}`;
  return dateAdded > 0 ? `No recorded plays · Added ${longAgo(dateAdded)}` : 'No recorded plays';
}

/** What the filters for songs in the play history are called */
export const RECENT_LABELS: Record<Recent, string> = { opened: 'Opened', played: 'Played' };
