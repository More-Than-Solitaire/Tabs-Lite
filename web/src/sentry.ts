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
