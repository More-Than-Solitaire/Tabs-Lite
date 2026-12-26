import { runsAsApp } from '../store/install';
import { isIos } from './links';

/** `text` with its first letter in upper case. */
export const capitalize = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);

/** Where the site keeps what isn't synced, as its user knows it: "on this device" in the installed app, which shows no browser */
export const inThisPlace = (): string => (runsAsApp() ? 'on this device' : 'in this browser');

/** Whether the browser may delete what the site keeps by itself: Safari does after 7 days of use without a visit, but not to an installed app */
export const mayForgetLibrary = (): boolean => isIos() && !runsAsApp();
