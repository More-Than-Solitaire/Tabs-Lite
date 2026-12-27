/** What a user agent names its browser, most specific first: most of them also say Chrome or Safari */
const BROWSERS: [RegExp, string][] = [
  [/Edg/, 'Edge'],
  [/OPR/, 'Opera'],
  [/SamsungBrowser/, 'Samsung Internet'],
  [/Firefox|FxiOS/, 'Firefox'],
  [/Chrome|CriOS/, 'Chrome'],
  [/Safari/, 'Safari'],
];

/** What a user agent names its device or system. Android ones also say Linux, and iPhones Mac OS X. */
const DEVICES: [RegExp, string][] = [
  [/iPhone/, 'iPhone'],
  [/iPad/, 'iPad'],
  [/Android/, 'Android'],
  [/Windows/, 'Windows'],
  [/CrOS/, 'ChromeOS'],
  [/Macintosh/, 'Mac'],
  [/Linux/, 'Linux'],
];

/** What to call a passkey added in this browser, such as "Chrome on Windows", to tell an account's passkeys apart. */
export function passkeyName(userAgent: string): string {
  const named = (names: [RegExp, string][]) => names.find(([pattern]) => pattern.test(userAgent))?.[1];
  const [browser, device] = [named(BROWSERS), named(DEVICES)];
  if (browser && device) return `${browser} on ${device}`;
  return browser ?? device ?? 'Passkey';
}
