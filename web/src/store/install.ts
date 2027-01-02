/** Installing the site as an app: the browser's own install dialog, and whether it's already installed. */

/** Chrome and Edge's event for a site that can be installed; `prompt()` works once. */
interface BeforeInstallPromptEvent extends Event {
  prompt(): Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

let promptEvent: BeforeInstallPromptEvent | null = null;
let installedNow = false;

/** Starts listening for the browser's offer to install the site. Call it at startup: the event isn't repeated. */
export function startInstallPrompt(): void {
  addEventListener('beforeinstallprompt', (event) => {
    // otherwise Chrome on Android shows a bar of its own, on top of the Android app's banner
    event.preventDefault();
    promptEvent = event as BeforeInstallPromptEvent;
  });
  addEventListener('appinstalled', () => {
    installedNow = true;
    promptEvent = null;
  });
}

/** Whether `promptInstall` can show the browser's install dialog. */
export const canPromptInstall = (): boolean => promptEvent !== null;

/** Shows the browser's install dialog, once; it does nothing if the browser hasn't offered one. */
export async function promptInstall(): Promise<void> {
  const event = promptEvent;
  promptEvent = null;
  await event?.prompt();
}

/** Whether the site is running as an installed app, or was installed since the page loaded. */
export function isInstalled(): boolean {
  return installedNow || runsAsApp();
}

/** Whether this is the installed app itself, rather than the site in a browser. */
export function runsAsApp(): boolean {
  return isIosApp() || matchMedia('(display-mode: standalone)').matches;
}

/** Whether the page can be printed: iPhones and iPads ignore `window.print()` in an app on the Home Screen. */
export const canPrint = (): boolean => typeof window.print === 'function' && !isIosApp();

/** Whether this is the site opened from an iPhone's or iPad's Home Screen, which shares no sign-in with the browser. */
export function isIosApp(): boolean {
  // Safari's own property, from before it knew the display-mode media query
  return typeof navigator !== 'undefined' && (navigator as { standalone?: boolean }).standalone === true;
}
