import { afterEach, beforeEach, expect, it, vi } from 'vitest';

// page timings need a real browser; the spans it makes go through the same filters as the one below
vi.mock('@sentry/browser', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@sentry/browser')>()),
  browserTracingIntegration: () => ({ name: 'BrowserTracing' }),
}));

/** The signed-in account's ID */
const UID = 'aB3dE5fG7hI9jK1lM3nO5pQ7rS9t';

/** Every envelope Sentry sent, as text */
let sent: string[];

beforeEach(() => {
  sent = [];
  vi.resetModules();
  vi.stubEnv('VITE_SENTRY_DSN', 'https://key@o1.ingest.us.sentry.io/1');
  vi.stubEnv('DEV', false);
  vi.stubGlobal('navigator', { onLine: true, userAgent: 'test' });
  vi.stubGlobal('location', { hostname: 'tabslite.com', href: 'https://tabslite.com/tab/1?invite=secret', pathname: '/tab/1' });
  vi.stubGlobal('addEventListener', () => {});
  vi.stubGlobal('removeEventListener', () => {});
  vi.stubGlobal('fetch', async (_url: string, init: { body: string | Uint8Array }) => {
    sent.push(typeof init.body === 'string' ? init.body : new TextDecoder().decode(init.body));
    return new Response('{}');
  });
  vi.spyOn(console, 'error').mockImplementation(() => {});
  vi.spyOn(console, 'warn').mockImplementation(() => {});
});

afterEach(async () => {
  await (await import('@sentry/browser')).close();
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

/** Sends one of everything as signed in, returning the envelopes with an item of each type */
async function sendEverything(): Promise<Record<string, string>> {
  const { initSentry, setReportAccount, reportError, countMetric, sendFeedback } = await import('./sentry');
  const Sentry = await import('@sentry/browser');
  initSentry();
  setReportAccount(UID);
  await vi.waitFor(() => expect(Sentry.getClient()).toBeDefined());
  reportError(new Error(`Write failed at entitlements/${UID}`), 'test.error');
  console.warn(`Listen for Query(playlists where ownerUid==${UID}) failed`);
  countMetric('test.count');
  Sentry.startSpan({ name: '/tab/:id', forceTransaction: true, attributes: { 'url.full': 'https://tabslite.com/tab/1?invite=secret' } }, () => {
    Sentry.startSpan({ name: 'GET https://tabslite.com/x?token=secret' }, () => {});
  });
  await sendFeedback({ message: 'Hello', screenshot: null, tags: {} });
  await Sentry.flush(2000);
  const byType: Record<string, string> = {};
  for (const envelope of sent) {
    const type = /^\{"type":"([^"]+)"/m.exec(envelope.split('\n').slice(1).join('\n'))?.[1] ?? 'unknown';
    byType[type] = (byType[type] ?? '') + envelope;
  }
  return byType;
}

it('names the account in the user field of errors and logs only', async () => {
  vi.spyOn(Math, 'random').mockReturnValue(0); // so the trace is sampled
  const byType = await sendEverything();

  expect(byType.event).toContain(`"user":{"id":"${UID}"}`);
  expect(byType.event).toContain('Write failed at entitlements/[account]');
  expect(byType.log).toContain(`"user.id":{"value":"${UID}"`);
  expect(byType.log).toContain('ownerUid==[account]');
  // and nowhere else in them
  expect(byType.event.split(UID)).toHaveLength(2);
  expect(byType.log.split(UID).length - 1).toBe(byType.log.split('"user.id"').length - 1);
  expect(byType.trace_metric).toBeDefined();
  expect(byType.span).toBeDefined();
  expect(byType.feedback).toBeDefined();
  for (const [type, envelope] of Object.entries(byType)) {
    if (type !== 'event' && type !== 'log') expect(envelope, type).not.toContain(UID);
    expect(envelope, type).not.toContain('secret');
  }
});
