import { beforeEach, expect, it, vi } from 'vitest';

const HOUR = 60 * 60 * 1000;
const firestore = vi.hoisted(() => ({ getDocs: vi.fn(), updateDoc: vi.fn(), deleteDoc: vi.fn() }));
const account = vi.hoisted(() => ({ state: { ready: true, user: null as { uid: string } | null }, listeners: [] as (() => void)[] }));
const refreshTabs = vi.hoisted(() => vi.fn());

vi.mock('../src/firebase', () => ({ db: {} }));
vi.mock('../src/sentry', () => ({ reportError: vi.fn() }));
vi.mock('../src/data/tabs', () => ({ refreshTabs }));
vi.mock('../src/account/account', () => ({
  getAccount: () => account.state,
  loadAuth: async () => {},
  subscribeAccount: (listener: () => void) => {
    account.listeners.push(listener);
    return () => {};
  },
}));
vi.mock('firebase/firestore/lite', () => ({
  ...firestore,
  collectionGroup: (_: unknown, id: string) => `*/${id}`,
  doc: (_: unknown, ...path: string[]) => path.join('/'),
  query: (path: string, ...rest: unknown[]) => ({ path, rest }),
  where: (...filter: unknown[]) => filter,
  limit: (n: number) => n,
  Timestamp: class {
    constructor(private millis: number) {}
    toMillis = () => this.millis;
  },
}));

let storage: Map<string, string>;

/** Opens the page afresh with `uid` signed in, keeping what the browser stored */
async function open(uid: string | null) {
  vi.resetModules();
  account.listeners = [];
  account.state = { ready: true, user: uid ? { uid } : null };
  const module = await import('../src/data/reviewResponses');
  module.startReviewResponses();
  await vi.waitFor(() => expect(firestore.getDocs.mock.results.every((r) => r.type === 'return')).toBe(true));
  await Promise.resolve();
  return module;
}

/** The server has these answers, as `{tabId: fields}` */
function answers(docs: Record<string, object>) {
  firestore.getDocs.mockResolvedValue({ docs: Object.entries(docs).map(([tabId, data]) => ({ data: () => ({ ...data, tab_id: tabId }) })) });
}

const declined = { kind: 'tab', decision: 'reject', reason: 'Say why.', read: false, song_name: 'A', artist_name: 'B' };
const approved = { ...declined, decision: 'approve', reason: '' };

beforeEach(() => {
  vi.useRealTimers();
  storage = new Map();
  vi.stubGlobal('navigator', { onLine: true });
  vi.stubGlobal('document', { addEventListener: () => {} });
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => storage.set(key, value),
    removeItem: (key: string) => storage.delete(key),
  });
  Object.values(firestore).forEach((f) => f.mockReset().mockResolvedValue(undefined));
  refreshTabs.mockReset().mockResolvedValue(new Map());
});

it('fetches the account’s answers with a limit, and downloads their tabs again', async () => {
  answers({ t1: declined });
  const { getReviewResponses } = await open('alice');

  await vi.waitFor(() => expect(getReviewResponses().map((r) => r.tabId)).toEqual(['t1']));
  const asked = firestore.getDocs.mock.calls[0][0] as { path: string; rest: unknown[] };
  expect(asked.path).toBe('*/responses');
  expect(asked.rest).toEqual([['uid', '==', 'alice'], 50]);
  expect(refreshTabs).toHaveBeenCalledWith(['t1']);
});

it('doesn’t fetch again within the hour, even on a new page', async () => {
  answers({ t1: declined });
  const first = await open('alice');
  await vi.waitFor(() => expect(first.getReviewResponses()).toHaveLength(1));

  const second = await open('alice');
  expect(second.getReviewResponses()).toHaveLength(1);
  expect(firestore.getDocs).toHaveBeenCalledTimes(1);

  vi.useFakeTimers({ now: Date.now() + 2 * HOUR, toFake: ['Date'] });
  await open('alice');
  expect(firestore.getDocs).toHaveBeenCalledTimes(2);
});

it('keeps a declined answer once it’s seen, and forgets an approval', async () => {
  answers({ t1: declined, t2: approved });
  const { getReviewResponses, markResponseSeen } = await open('alice');
  await vi.waitFor(() => expect(getReviewResponses()).toHaveLength(2));

  getReviewResponses().forEach(markResponseSeen);

  expect(getReviewResponses()).toMatchObject([{ tabId: 't1', isRead: true }]);
  await vi.waitFor(() => {
    expect(firestore.updateDoc).toHaveBeenCalledWith('tabs/t1/responses/author', { read: true });
    expect(firestore.deleteDoc).toHaveBeenCalledWith('tabs/t2/responses/author');
  });
});

it('deletes the answer about the user’s fix, not the one about the tab', async () => {
  answers({ t1: { ...declined, kind: 'fix' } });
  const { getReviewResponses, discardFixResponse } = await open('alice');
  await vi.waitFor(() => expect(getReviewResponses()).toHaveLength(1));

  discardFixResponse('t1');

  expect(getReviewResponses()).toEqual([]);
  await vi.waitFor(() => expect(firestore.deleteDoc).toHaveBeenCalledWith('tabs/t1/responses/alice'));
});

it('doesn’t count a review that takes longer as an answer', async () => {
  answers({ t1: declined, t2: { ...approved, decision: 'escalate', read: true } });
  const { getReviewResponses } = await open('alice');

  await vi.waitFor(() => expect(getReviewResponses().map((r) => r.tabId)).toEqual(['t1']));
  // it's as it was, so it isn't downloaded again
  expect(refreshTabs).toHaveBeenCalledWith(['t1']);
  // but it's kept, for its tab to say so
  expect(storage.get('tabslite:reviewResponses')).toContain('"t2"');
});

it('shows an account only its own answers, and forgets them at sign-out', async () => {
  answers({ t1: declined });
  const alices = await open('alice');
  await vi.waitFor(() => expect(alices.getReviewResponses()).toHaveLength(1));

  answers({});
  const bobs = await open('bob');
  expect(bobs.getReviewResponses()).toEqual([]);

  await open(null);
  expect(JSON.parse(storage.get('tabslite:reviewResponses')!)).toMatchObject({ uid: '', responses: [] });
});
