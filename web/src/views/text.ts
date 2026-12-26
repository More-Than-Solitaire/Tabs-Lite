import { runsAsApp } from '../store/install';

/** `text` with its first letter in upper case. */
export const capitalize = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);

/** Where the site keeps what isn't synced, as its user knows it: "on this device" in the installed app, which shows no browser */
export const inThisPlace = (): string => (runsAsApp() ? 'on this device' : 'in this browser');
