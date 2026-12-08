/**
 * Error reporting with Sentry. Off unless VITE_SENTRY_DSN is set at build time, and loaded as a
 * separate chunk so it doesn't slow the first render.
 */
const dsn = import.meta.env.VITE_SENTRY_DSN as string | undefined;

export function initSentry(): void {
  if (!dsn || import.meta.env.DEV) return;
  void import('@sentry/browser').then((Sentry) => {
    Sentry.init({
      dsn,
      release: import.meta.env.VITE_RELEASE || undefined,
      environment: location.hostname === 'localhost' ? 'development' : location.hostname.startsWith('tabslite--') ? 'preview' : 'production',
      integrations: [Sentry.browserTracingIntegration(), Sentry.consoleLoggingIntegration({ levels: ['warn', 'error'] })],
      tracesSampleRate: 0.1,
    });
  });
}

/**
 * Report chord shapes the server has none of (`error` undefined) or that couldn't be fetched, so
 * missing shapes can be added to the backend. Shape events are grouped into one issue per
 * instrument and tuning, whose `chord` tag lists the missing chords. Offline failures aren't
 * reported.
 */
export function reportChordFetch(chord: string, instrument: string, tuning: string, error?: unknown): void {
  if (!dsn || import.meta.env.DEV) return;
  if (error && (!navigator.onLine || (error as { code?: string }).code === 'unavailable')) return;
  void import('@sentry/browser').then((Sentry) => {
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
