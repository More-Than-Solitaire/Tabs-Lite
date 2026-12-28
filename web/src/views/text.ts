import type { Recent } from '../model/playHistory';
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

/** What the filters for songs in the play history are called */
export const RECENT_LABELS: Record<Recent, string> = { opened: 'Opened', played: 'Played' };
