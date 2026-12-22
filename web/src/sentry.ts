/**
 * Error reporting, logs and metrics with Sentry. Off unless VITE_SENTRY_DSN is set at build time,
 * and loaded as a separate chunk so it doesn't slow the first render; errors thrown before it
 * loads are kept and sent once it has.
 *
 * Report unexpected failures with [reportError]; expected ones (offline, a closed popup) are
 * dropped. Never put emails or account IDs in messages or tags (tab, song and playlist IDs and
 * search queries are fine). The account's ID is only in the user field of errors and logs, added by
 * [initSentry] as they're sent: the SDK's own `setUser` would add it to metrics, traces and sessions.
 */
import { isExpected, routeName } from './model/errors';
import { scrubAccountIds, scrubBreadcrumb, scrubEvent, scrubMetric, scrubSpan } from './model/scrub';

type SentrySdk = typeof import('@sentry/browser');

const dsn = import.meta.env.VITE_SENTRY_DSN as string | undefined;
const enabled = !!dsn && !import.meta.env.DEV;
/** Whether reports are sent anywhere, so the page only says something was reported if it was */
export const isReporting = enabled;

let sdk: Promise<SentrySdk> | null = null;

/** The signed-in account's ID, or null */
let accountId: string | null = null;
/** Every account signed in since the page loaded: Firestore still warns about one's documents after it signs out */
const seenAccountIds = new Set<string>();

/** Says which account later errors and logs come from: its ID, or null when signed out */
export function setReportAccount(id: string | null): void {
  accountId = id;
  if (id) seenAccountIds.add(id);
}

function withSentry(use: (Sentry: SentrySdk) => void): void {
  void sdk?.then(use);
}

export function initSentry(): void {
  if (!enabled) return;

  // errors from before the SDK loads would otherwise be lost
  const early: unknown[] = [];
  const onError = (e: ErrorEvent) => early.push(e.error ?? e.message);
  const onRejection = (e: PromiseRejectionEvent) => early.push(e.reason);
  addEventListener('error', onError);
  addEventListener('unhandledrejection', onRejection);

  sdk = import('@sentry/browser').then((Sentry) => {
    Sentry.init({
      dsn,
      release: import.meta.env.VITE_RELEASE || undefined,
      environment: location.hostname === 'localhost' ? 'development' : location.hostname.startsWith('tabslite--') ? 'preview' : 'production',
      // the site works offline: keep reports until there's a connection
      transport: Sentry.makeBrowserOfflineTransport(Sentry.makeFetchTransport),
      integrations: [
        Sentry.browserTracingIntegration({
          // one transaction name per kind of page, not per tab
          beforeStartSpan: (options) => ({
            ...options,
            name: routeName(options.name),
            attributes: { ...options.attributes, 'sentry.source': 'route' },
          }),
        }),
        Sentry.consoleLoggingIntegration({ levels: ['warn', 'error'] }),
      ],
      tracesSampleRate: 0.1,
      // don't have Sentry work out and store the IP address
      dataCollection: { userInfo: false },
      // page URLs can hold secrets in their query string (invite links, sign-in codes): keep only the path
      beforeSend: (event, hint) => {
        if (isExpected(hint.originalException, navigator.onLine)) return null;
        for (const exception of event.exception?.values ?? []) {
          if (exception.value) exception.value = scrubAccountIds(exception.value, seenAccountIds);
        }
        if (event.message) event.message = scrubAccountIds(event.message, seenAccountIds);
        if (accountId) event.user = { id: accountId };
        return scrubEvent(event);
      },
      beforeSendLog: (log) => ({
        ...log,
        message: scrubAccountIds(String(log.message), seenAccountIds),
        attributes: accountId ? { ...log.attributes, 'user.id': accountId } : log.attributes,
      }),
      // the SDK streams spans one by one, so it never calls beforeSendTransaction
      beforeSendSpan: (span) => scrubSpan(span),
      beforeSendMetric: (metric) => scrubMetric(metric),
      beforeBreadcrumb: (breadcrumb) => {
        if (breadcrumb.message) breadcrumb.message = scrubAccountIds(breadcrumb.message, seenAccountIds);
        return scrubBreadcrumb(breadcrumb);
      },
    });
    removeEventListener('error', onError);
    removeEventListener('unhandledrejection', onRejection);
    for (const error of early.splice(0)) {
      if (!isExpected(error, navigator.onLine)) Sentry.captureException(error, { mechanism: { type: 'early', handled: false } });
    }
    return Sentry;
  });
}

/**
 * Log [error] and, unless it's expected, report it as an issue.
 *
 * @param what the operation that failed, e.g. `tab.load`, which stays the same whatever the
 *   error says, so issues can be searched for by it
 * @param tags extra searchable context, e.g. `tab_id`
 */
export function reportError(error: unknown, what: string, tags: Record<string, string> = {}): void {
  console.error(what, error);
  if (!enabled || isExpected(error, navigator.onLine)) return;
  withSentry((Sentry) => Sentry.captureException(error, { tags: { what, ...tags } }));
}

/** Tags added to every later report, e.g. whether someone is signed in; undefined removes one */
export function setReportTags(tags: Record<string, string | undefined>): void {
  withSentry((Sentry) => Sentry.setTags(tags));
}

/** How an operation the user started turned out, so failure rates can be compared with attempts */
export type Outcome = 'success' | 'offline' | 'unavailable' | 'cancelled' | 'error';

/** The outcome for a failure: offline when it's an expected network failure */
export function failureOutcome(error: unknown): Outcome {
  return isExpected(error, navigator.onLine) ? 'offline' : 'error';
}

/** Count one occurrence of [name] (same names as the app's metrics) */
export function countMetric(name: string, attributes: Record<string, string | number | boolean> = {}): void {
  if (!enabled) return;
  withSentry((Sentry) => Sentry.metrics.count(name, 1, { attributes }));
}

/** Record a value of [name] (same names as the app's metrics) */
export function recordMetric(name: string, value: number, unit: 'millisecond' | 'second' | undefined, attributes: Record<string, string | number | boolean> = {}): void {
  if (!enabled) return;
  withSentry((Sentry) => Sentry.metrics.distribution(name, value, { unit, attributes }));
}

/**
 * Report chord shapes the server has none of (`error` undefined) or that couldn't be fetched, so
 * missing shapes can be added to the backend. Shape events are grouped into one issue per
 * instrument and tuning, whose `chord` tag lists the missing chords. Offline failures aren't
 * reported.
 */
export function reportChordFetch(chord: string, instrument: string, tuning: string, error?: unknown): void {
  if (!enabled) return;
  if (error && isExpected(error, navigator.onLine)) return;
  withSentry((Sentry) => {
    Sentry.withScope((scope) => {
      scope.setTags({ chord, instrument, tuning });
      if (error) {
        Sentry.captureException(error);
      } else {
        scope.setFingerprint(['chord-shapes-not-found', instrument, tuning]);
        Sentry.captureMessage(`No chord shapes on ${instrument} in ${tuning}`, 'warning');
      }
    });
  });
}
