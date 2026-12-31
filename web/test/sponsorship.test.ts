import { beforeEach, describe, expect, it, vi } from 'vitest';
import { countMetric } from '../src/sentry';
import { isOnlySponsored, isUsableSponsorName, joinNames, noticeFor, sponsoredUntil, type Sponsorship } from '../src/model/sponsorship';

const DAY = 24 * 60 * 60 * 1000;
const now = new Date('2027-01-15T00:00:00Z');
const inDays = (days: number) => new Date(now.getTime() + days * DAY);
const sponsorship = (id: string, name: string | null, days = 200): Sponsorship => ({ id, name, endsAt: inDays(days), proUntil: inDays(days) });
const sponsored = { sponsoredUntil: inDays(200), isSponsor: false, ownProUntil: null };

describe('whose Pro it is', () => {
  it('is only sponsored without any other active source', () => {
    expect(isOnlySponsored(sponsored, now)).toBe(true);
    expect(isOnlySponsored({ ...sponsored, ownProUntil: inDays(-1) }, now)).toBe(true);
    expect(isOnlySponsored({ ...sponsored, ownProUntil: inDays(10) }, now)).toBe(false);
    // a subscription whose renewal is on its way
    expect(isOnlySponsored({ ...sponsored, ownProUntil: inDays(-0.001), renews: true }, now)).toBe(false);
    expect(isOnlySponsored({ ...sponsored, sponsoredUntil: inDays(-1) }, now)).toBe(false);
    expect(isOnlySponsored({}, now)).toBe(false); // saved before sponsorships existed
    expect(isOnlySponsored(null, now)).toBe(false);
  });
});

describe('the notice', () => {
  it('names an approved sponsor once', () => {
    expect(noticeFor(sponsored, [sponsorship('a', 'Sam')], [], now)).toEqual({ names: ['Sam'], until: inDays(200), ids: ['a'], forAccount: false });
    expect(noticeFor(sponsored, [sponsorship('a', 'Sam')], ['a'], now)).toBeNull();
  });

  it('waits until a name is approved', () => {
    expect(noticeFor(sponsored, [sponsorship('a', null)], [], now)).toBeNull();
    expect(noticeFor(sponsored, [sponsorship('a', 'Sam'), sponsorship('b', null)], ['a'], now)).toBeNull();
  });

  it('shows again with both names for a second sponsor', () => {
    const notice = noticeFor(sponsored, [sponsorship('a', 'Sam'), sponsorship('b', 'Kim', 300)], ['a'], now);
    expect(notice).toEqual({ names: ['Sam', 'Kim'], until: inDays(300), ids: ['a', 'b'], forAccount: false });
  });

  it("isn't for subscribers, sponsors or people without Pro", () => {
    const active = [sponsorship('a', 'Sam')];
    expect(noticeFor({ ...sponsored, ownProUntil: inDays(10) }, active, [], now)).toBeNull();
    expect(noticeFor({ ...sponsored, isSponsor: true }, active, [], now)).toBeNull();
    expect(noticeFor(null, active, [], now)).toBeNull();
  });

  it("names the account's own sponsor first, once, and not when they have their own Pro", () => {
    const own = { accountSponsorship: { id: 'own', name: 'Kim', until: inDays(100) } };
    const notice = { names: ['Kim'], until: inDays(100), ids: ['own'], forAccount: true };
    expect(noticeFor(own, [], [], now)).toEqual(notice);
    expect(noticeFor({ ...sponsored, ...own }, [sponsorship('a', 'Sam')], [], now)).toEqual(notice);
    expect(noticeFor({ ...sponsored, ...own }, [sponsorship('a', 'Sam')], ['own'], now)?.names).toEqual(['Sam']);
    // Sam sponsors everyone, but it hasn't reached this account
    expect(noticeFor(own, [sponsorship('a', 'Sam')], ['own'], now)).toBeNull();
    expect(noticeFor({ ...own, ownProUntil: inDays(10) }, [], [], now)).toBeNull();
    expect(noticeFor({ accountSponsorship: { ...own.accountSponsorship, name: null } }, [], [], now)).toBeNull();
    expect(noticeFor(own, [], [], inDays(100))).toBeNull();
  });

  it('leaves out one that has ended', () => {
    expect(noticeFor(sponsored, [sponsorship('a', 'Sam', -1), sponsorship('b', 'Kim')], [], now)?.names).toEqual(['Kim']);
  });
});

describe('dates and names', () => {
  it('shows when Pro really ends while a renewal is late', () => {
    expect(sponsoredUntil([{ id: 'a', name: null, endsAt: inDays(-1), proUntil: inDays(2) }], now)).toEqual(inDays(2));
    expect(sponsoredUntil([], now)).toBeNull();
  });

  it('joins names', () => {
    expect(joinNames(['Sam'])).toBe('Sam');
    expect(joinNames(['Sam', 'Kim'])).toBe('Sam and Kim');
    expect(joinNames(['Sam', 'Kim', 'Lee'])).toBe('Sam, Kim and Lee');
  });

  // the same cases as the backend's cleanSponsorName tests
  it('refuses the names the backend does', () => {
    for (const name of ['Sam', 'J. R. Smith', 'Zoë & the Band', '山田太郎', ' Sam ', 'x'.repeat(40)]) expect(isUsableSponsorName(name), name).toBe(true);
    const refused = ['', '   ', 'x'.repeat(41), 'a\nb', 'https://spam.example', 'www.spam', 'spam.com', 'me@example.com', '\u202Eevil'];
    for (const name of refused) expect(isUsableSponsorName(name), name).toBe(false);
  });
});

const account = vi.hoisted(() => ({
  state: {} as Record<string, unknown>,
  listener: (_: unknown) => {},
  callFunction: vi.fn(),
  refreshEntitlement: vi.fn(),
}));
const firestore = vi.hoisted(() => ({ getDocs: vi.fn(), setDoc: vi.fn() }));
vi.mock('../src/firebase', () => ({ db: {} }));
vi.mock('../src/sentry', () => ({ countMetric: vi.fn(), reportError: vi.fn() }));
vi.mock('../src/account/account', () => ({
  getAccount: () => account.state,
  subscribeAccount: (l: (_: unknown) => void) => (account.listener = l),
  callFunction: account.callFunction,
  refreshEntitlement: account.refreshEntitlement,
}));
vi.mock('firebase/firestore/lite', () => ({
  collection: vi.fn(),
  doc: (_: unknown, ...path: string[]) => path.join('/'),
  limit: vi.fn(),
  query: vi.fn(),
  where: vi.fn(),
  serverTimestamp: () => 'now',
  getDocs: firestore.getDocs,
  setDoc: firestore.setDoc,
  Timestamp: class {
    static now = () => null;
    constructor(private millis: number) {}
    toDate = () => new Date(this.millis);
  },
}));

describe('on the site', () => {
  const soon = () => new Date(Date.now() + 100 * DAY);
  const signIn = (uid: string | null, entitlement: unknown) => {
    account.state = { user: uid && { uid }, isPlus: !!entitlement, plusKnown: true, entitlement };
    account.listener(account.state);
  };
  const sponsors = async (...names: (string | null)[]) => {
    const { Timestamp } = (await import('firebase/firestore/lite')) as unknown as { Timestamp: new (millis: number) => unknown };
    const end = new Timestamp(soon().getTime());
    firestore.getDocs.mockResolvedValue({ docs: names.map((name, i) => ({ id: `s${i}`, data: () => ({ name, endsAt: end, proUntil: end }) })) });
  };
  let site: typeof import('../src/account/sponsorship');
  let storage: Map<string, string>;

  beforeEach(async () => {
    storage = new Map();
    vi.stubGlobal('localStorage', {
      getItem: (k: string) => storage.get(k) ?? null,
      setItem: (k: string, v: string) => storage.set(k, v),
    });
    vi.clearAllMocks();
    vi.resetModules();
    site = await import('../src/account/sponsorship');
    site.startSponsorships();
  });

  it('thanks every sponsor as the account, then stays quiet', async () => {
    await sponsors('Sam', 'Kim');
    signIn('alice', { sponsoredUntil: soon() });
    await site.onProFeatureUsed('cast');
    await site.thankSponsors();
    expect(firestore.setDoc.mock.calls).toEqual([
      ['sponsorships/s0/thanks/alice', { uid: 'alice', createdAt: 'now' }],
      ['sponsorships/s1/thanks/alice', { uid: 'alice', createdAt: 'now' }],
    ]);
    expect(JSON.parse(storage.get('tabslite:sponsorsShown')!)).toEqual(['s0', 's1']);
    await site.onProFeatureUsed('cast');
    await site.thankSponsors();
    expect(firestore.setDoc).toHaveBeenCalledTimes(2);
  });

  it("reads nothing for an account with its own Pro, and reads once for one whose sponsor isn't approved", async () => {
    await sponsors(null);
    signIn('subscriber', { sponsoredUntil: soon(), ownProUntil: soon() });
    await site.onProFeatureUsed('cast');
    expect(firestore.getDocs).not.toHaveBeenCalled();
    signIn('alice', { sponsoredUntil: soon() });
    for (let i = 0; i < 5; i++) await site.onProFeatureUsed('cast');
    expect(firestore.getDocs).toHaveBeenCalledTimes(1);
    await site.thankSponsors();
    expect(firestore.setDoc).not.toHaveBeenCalled();
  });

  it("thanks the account's own sponsor, without reading who sponsors everyone", async () => {
    signIn('alice', { accountSponsorship: { id: 'own', name: 'Kim', until: soon() } });
    // shown by signing in, or opening the site signed in, and not again
    expect(countMetric).toHaveBeenCalledWith('sponsor.notice_shown', { sponsors: 1 });
    await site.thankSponsors();
    account.listener(account.state);
    await site.onProFeatureUsed('cast');
    await site.thankSponsors();
    expect(firestore.setDoc.mock.calls).toEqual([['accountSponsorships/alice/thanks/own', { uid: 'alice', createdAt: 'now' }]]);
    expect(firestore.getDocs).not.toHaveBeenCalled();
  });

  it('waits for a Pro feature to say who sponsors everyone', async () => {
    await sponsors('Sam');
    signIn('alice', { sponsoredUntil: soon() });
    expect(countMetric).not.toHaveBeenCalled();
    await site.onProFeatureUsed('cast');
    expect(countMetric).toHaveBeenCalledWith('sponsor.notice_shown', { sponsors: 1 });
  });

  it('gets sponsored Pro for a new account, once', async () => {
    await sponsors(null);
    signIn('new', null);
    signIn('new', null);
    await vi.waitFor(() => expect(account.refreshEntitlement).toHaveBeenCalled());
    expect(account.callFunction.mock.calls).toEqual([['claimSponsoredPro']]);
  });

  it("doesn't ask for it while nobody sponsors Pro", async () => {
    await sponsors();
    signIn('new', null);
    await vi.waitFor(() => expect(firestore.getDocs).toHaveBeenCalled());
    await Promise.resolve();
    expect(account.callFunction).not.toHaveBeenCalled();
  });
});
