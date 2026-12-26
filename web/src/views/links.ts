/** Addresses outside the site that several pages link to. */
import { isIosDevice } from '../model/install';

const ANDROID_PACKAGE = 'com.gbros.tabslite';
export const PLAY_STORE_URL = `https://play.google.com/store/apps/details?id=${ANDROID_PACKAGE}`;
/** Where someone who subscribed in the Roku app cancels it, signed in to their Roku account */
export const ROKU_SUBSCRIPTIONS_URL = 'https://my.roku.com/subscriptions';
export const PLAY_SUBSCRIPTIONS_URL = `https://play.google.com/store/account/subscriptions?package=${ANDROID_PACKAGE}`;
export const SOURCE_CODE_URL = 'https://github.com/More-Than-Solitaire/Tabs-Lite';
export const SUPPORT_EMAIL = 'support@tabslite.com';

export const isAndroid = () => /Android/i.test(navigator.userAgent);
/** Whether this is an iPhone or iPad, which has no Tabs Lite app but this site */
export const isIos = () => isIosDevice(navigator.userAgent, navigator.maxTouchPoints);

/** The pages the app has a screen for: the only tabslite.com links its AndroidManifest.xml files accept, with the home page */
const APP_PATHS = /^\/(tab\/|playlist\/|sign-in\/|tv($|\?))/;

/** Whether the device is mostly used by touch, for text that says to tap rather than click. */
export const isTouchScreen = () => matchMedia('(pointer: coarse)').matches;

/**
 * An Android intent URL that opens `path` in the app if it's installed, or the app's home if it has no
 * screen for `path`, and falls back to the Play Store if it isn't installed.
 */
export function openInAppUrl(path: string): string {
  const appPath = APP_PATHS.test(path) ? path : '/';
  return `intent://tabslite.com${appPath}#Intent;scheme=https;package=${ANDROID_PACKAGE};S.browser_fallback_url=${encodeURIComponent(PLAY_STORE_URL)};end`;
}
