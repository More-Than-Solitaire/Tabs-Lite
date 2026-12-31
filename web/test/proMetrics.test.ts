import { beforeEach, describe, expect, it, vi } from 'vitest';
import { finishedCheckout, ledBy, parseProMetricsState, proFeaturesInEffect, takeDuePeriods } from '../src/model/proMetrics';
import { countMetric } from '../src/sentry';

describe('what is remembered', () => {
  it('reports each key once a day, and once a month', () => {
    const first = takeDuePeriods({ reported: {} }, 'used:cast', '2026-12-30');
    expect(first.periods).toEqual(['day', 'month']);
    expect(takeDuePeriods(first.state, 'used:cast', '2026-12-30').periods).toEqual([]);
    expect(takeDuePeriods(first.state, 'used:sync', '2026-12-30').periods).toEqual(['day', 'month']);
    expect(takeDuePeriods(first.state, 'used:cast', '2026-12-31').periods).toEqual(['day']);
    expect(takeDuePeriods(first.state, 'used:cast', '2027-01-01').periods).toEqual(['day', 'month']);
  });

  it('takes a locked feature as the reason for a week', () => {
    const state = { reported: {}, prompt: { feature: 'cast', day: '2026-12-30' } };
    expect(ledBy(state, '2026-12-30')).toBe('cast');
    expect(ledBy(state, '2027-01-06')).toBe('cast');
    expect(ledBy(state, '2027-01-07')).toBe('none');
    expect(ledBy({ reported: {} }, '2026-12-30')).toBe('none');
  });

  it('forgets a checkout after a week', () => {
    const checkout = { plan: 'yearly' as const, feature: 'search', day: '2026-12-30' };
    expect(finishedCheckout({ reported: {}, checkout }, '2027-01-02')).toEqual(checkout);
    expect(finishedCheckout({ reported: {}, checkout }, '2027-02-02')).toBeNull();
  });

  it('starts over when the stored state is broken', () => {
    for (const stored of [null, 'null', '{', '{"reported":null}']) expect(parseProMetricsState(stored)).toEqual({ reported: {} });
  });
});

it('knows the Pro features that settings keep on', () => {
  expect(proFeaturesInEffect({ instrument: 'guitar', chordTunings: {}, simplifyCustom: false })).toEqual([]);
  expect(proFeaturesInEffect({ instrument: 'guitar', chordTunings: { guitar: 'D A D G B E' }, simplifyCustom: true })).toEqual(['simplify', 'chord_tuning']);
});

const account = vi.hoisted(() => ({ state: {} as Record<string, unknown>, listener: (_: unknown) => {} }));
vi.mock('../src/sentry', () => ({ countMetric: vi.fn() }));
vi.mock('../src/account/account', () => ({
  getAccount: () => account.state,
  subscribeAccount: (l: (_: unknown) => void) => (account.listener = l),
  whenPlusKnown: async () => account.state,
}));

describe('on the site', () => {
  const later = new Date(Date.now() + 1e10);
  const own = { renews: true, ownProUntil: later, hasStripeSubscription: true };
  const signIn = (uid: string | null, entitlement: unknown = null) => {
    account.state = { ready: true, plusKnown: true, user: uid && { uid }, isPlus: !!entitlement, entitlement };
    account.listener(account.state);
  };
  /** The samples of `name` sent so far, leaving out `day` ones, which the first report always has too */
  const sent = (name: string) =>
    vi
      .mocked(countMetric)
      .mock.calls.filter(([n, a]) => n === name && a?.period !== 'day')
      .map(([, a]) => a);
  let site: typeof import('../src/account/proMetrics');
  /** As after a page load, such as coming back from Stripe */
  const load = async () => {
    vi.resetModules();
    site = await import('../src/account/proMetrics');
    site.startProMetrics();
  };

  beforeEach(async () => {
    const storage = new Map<string, string>();
    vi.stubGlobal('localStorage', { getItem: (k: string) => storage.get(k) ?? null, setItem: (k: string, v: string) => storage.set(k, v) });
    vi.stubGlobal('navigator', { userAgent: 'test', webdriver: false });
    vi.mocked(countMetric).mockClear();
    account.state = { ready: false, plusKnown: false, user: null, isPlus: false, entitlement: null };
    await load();
  });

  it('follows a locked feature through to the purchase', async () => {
    signIn('alice');
    site.proPromptShown('chord_tuning');
    site.proPromptShown('chord_tuning');
    await site.accountPageShown();
    site.proCheckoutStarted('monthly');
    expect(sent('pro.offer')).toEqual(['prompt', 'page', 'checkout'].map((step) => ({ step, feature: 'chord_tuning', period: 'month' })));

    // the account isn't known at first when the site opens again
    account.state = { ready: false, plusKnown: false, user: null, isPlus: false, entitlement: null };
    await load();
    signIn('alice');
    expect(sent('pro.purchase')).toEqual([]);
    signIn('alice', own);
    signIn('alice', own);
    expect(sent('pro.purchase')).toEqual([{ outcome: 'success', plan: 'monthly', feature: 'chord_tuning' }]);
  });

  it("doesn't take sponsored Pro, or another account's, for a purchase", () => {
    signIn('alice');
    site.proCheckoutStarted('yearly');
    signIn('alice', { renews: false, sponsoredUntil: later });
    signIn(null);
    signIn('bob', own);
    expect(sent('pro.purchase')).toEqual([]);
  });

  it('counts the features used by where Pro came from, and only with Pro', () => {
    signIn('alice');
    site.proFeatureInUse('cast');
    expect(sent('pro.feature.used')).toEqual([]);
    signIn('alice', own);
    site.proFeatureInUse('cast');
    site.proFeatureInUse('cast');
    site.proPromptShown('cast');
    signIn('bob', { renews: false, sponsoredUntil: later });
    site.proFeatureInUse('sync');
    expect(sent('pro.feature.used')).toEqual([
      { feature: 'cast', period: 'month', pro_source: 'bought' },
      { feature: 'sync', period: 'month', pro_source: 'sponsored' },
    ]);
    expect(sent('pro.offer')).toEqual([]);
  });

  it('sends nothing for crawlers', () => {
    vi.stubGlobal('navigator', { userAgent: 'Googlebot/2.1', webdriver: false });
    signIn(null);
    site.proPromptShown('search');
    expect(countMetric).not.toHaveBeenCalled();
  });
});
