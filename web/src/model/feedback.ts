/** What the Send feedback form checks and says, kept free of the page and Sentry's SDK so it can be tested. */

/** The largest screenshot that can be attached, in bytes */
export const MAX_SCREENSHOT_BYTES = 10 * 1024 * 1024;

/** Why `file` can't be sent as a screenshot, to show the user, or null if it can */
export function screenshotProblem(file: { type: string; size: number }): string | null {
  if (!file.type.startsWith('image/')) return 'Only images can be attached.';
  if (file.size > MAX_SCREENSHOT_BYTES) return 'That image is too big. Attach one under 10 MB.';
  return null;
}

/** How sending feedback went: `queued` is kept on this device until there's a connection */
export type FeedbackResult = 'sent' | 'queued' | 'failed';

/**
 * The result for what Sentry answered. `statusCode` is undefined when the request never got through, which while
 * `online` is usually an ad blocker, so the feedback may never arrive.
 */
export function feedbackResult(statusCode: number | undefined, online: boolean): FeedbackResult {
  if (statusCode === undefined) return online ? 'failed' : 'queued';
  return statusCode >= 200 && statusCode < 300 ? 'sent' : 'failed';
}

/** A link that writes the feedback as an email to `address` instead, naming the tab it's about if there is one */
export function feedbackEmailUrl(address: string, tabId?: string): string {
  const subject = tabId ? `Tabs Lite feedback (tab ${tabId})` : 'Tabs Lite feedback';
  return `mailto:${address}?subject=${encodeURIComponent(subject)}`;
}
