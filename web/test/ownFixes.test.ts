import { beforeEach, expect, it, vi } from 'vitest';
import type { TabFixFields } from '../src/model/newTab';

const getDoc = vi.hoisted(() => vi.fn());
const account = vi.hoisted(() => ({ user: { uid: 'alice' } as { uid: string } | null }));
const refreshReviewResponses = vi.hoisted(() => vi.fn(async () => {}));
const refreshTab = vi.hoisted(() => vi.fn(async (id: string) => ({ id })));

vi.mock('../src/firebase', () => ({ db: {} }));
vi.mock('../src/data/tabs', () => ({ refreshTab }));
vi.mock('../src/data/reviewResponses', () => ({ refreshReviewResponses, useReviewResponses: () => [] }));
vi.mock('../src/account/account', () => ({ getAccount: () => account, loadAuth: async () => {}, subscribeAccount: () => () => {} }));
vi.mock('firebase/firestore/lite', () => ({ getDoc, doc: (_: unknown, ...path: string[]) => path.join('/') }));

const KEY = 'tabslite:suggestedFixes';
const fix: TabFixFields = { content: 'fixed', versionDescription: '', difficulty: 'novice', tuning: 'E A D G B E', capo: 0, summary: '' };
const onServer = (fields: object | null) => getDoc.mockResolvedValue({ exists: () => fields !== null, data: () => fields });
let storage: Map<string, string>;
const stored = () => JSON.parse(storage.get(KEY) ?? 'null')?.fixes;
let fixes: typeof import('../src/data/ownFixes');

beforeEach(async () => {
  vi.resetModules();
  vi.clearAllMocks();
  account.user = { uid: 'alice' };
  storage = new Map();
  vi.stubGlobal('localStorage', { getItem: (k: string) => storage.get(k) ?? null, setItem: (k: string, v: string) => storage.set(k, v) });
  fixes = await import('../src/data/ownFixes');
});

it('keeps a fix suggested on another device', async () => {
  onServer({ content: 'fixed', difficulty: 'novice', tuning: 'E A D G B E' });
  expect(await fixes.refreshPendingFix('t1')).toBeNull();
  expect(getDoc).toHaveBeenCalledWith('tabs/t1/edits/alice');
  expect(stored()).toEqual({ t1: fix });
  expect(refreshTab).not.toHaveBeenCalled();
});

it('fetches the answer and the tab before forgetting a reviewed fix', async () => {
  fixes.rememberPendingFix('t1', fix);
  onServer(null);
  refreshReviewResponses.mockImplementationOnce(async () => expect(stored()).toEqual({ t1: fix }));
  expect(await fixes.refreshPendingFix('t1')).toEqual({ id: 't1' });
  expect(refreshReviewResponses).toHaveBeenCalledOnce();
  expect(stored()).toEqual({});
});

it('keeps a reviewed fix until the tab could be downloaded again', async () => {
  fixes.rememberPendingFix('t1', fix);
  onServer(null);
  refreshTab.mockRejectedValueOnce(new Error('offline'));
  await expect(fixes.refreshPendingFix('t1')).rejects.toThrow('offline');
  expect(stored()).toEqual({ t1: fix });
});

it('keeps a fix for this page when storage refuses it', async () => {
  vi.stubGlobal('localStorage', {
    getItem: () => null,
    setItem: () => {
      throw new Error('storage full');
    },
  });
  fixes.rememberPendingFix('t1', fix);
  onServer(null);
  // known to have been waiting, so the tab is fetched again
  expect(await fixes.refreshPendingFix('t1')).toEqual({ id: 't1' });
});

it("doesn't show one account's fix to another", async () => {
  fixes.rememberPendingFix('t1', fix);
  account.user = { uid: 'bob' };
  onServer(null);
  expect(await fixes.refreshPendingFix('t1')).toBeNull();
  expect(refreshTab).not.toHaveBeenCalled();

  fixes.rememberPendingFix('t2', fix);
  expect(stored()).toEqual({ t2: fix });
});
