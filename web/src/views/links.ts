/** Addresses outside the site that several pages link to. */

const ANDROID_PACKAGE = 'com.gbros.tabslite';
export const PLAY_STORE_URL = `https://play.google.com/store/apps/details?id=${ANDROID_PACKAGE}`;
/** Where someone who subscribed in the Roku app cancels it, signed in to their Roku account */
export const ROKU_SUBSCRIPTIONS_URL = 'https://my.roku.com/subscriptions';
export const PLAY_SUBSCRIPTIONS_URL = `https://play.google.com/store/account/subscriptions?package=${ANDROID_PACKAGE}`;
export const SOURCE_CODE_URL = 'https://github.com/More-Than-Solitaire/Tabs-Lite';
export const SUPPORT_EMAIL = 'support@tabslite.com';

export const isAndroid = () => /Android/i.test(navigator.userAgent);

/** Whether the device is mostly used by touch, for text that says to tap rather than click. */
export const isTouchScreen = () => matchMedia('(pointer: coarse)').matches;

/**
 * An Android intent URL that opens `path` in the app if it's installed (it handles
 * https://tabslite.com links) and falls back to the Play Store otherwise.
 */
export function openInAppUrl(path: string): string {
  return `intent://tabslite.com${path}#Intent;scheme=https;package=${ANDROID_PACKAGE};S.browser_fallback_url=${encodeURIComponent(PLAY_STORE_URL)};end`;
}
