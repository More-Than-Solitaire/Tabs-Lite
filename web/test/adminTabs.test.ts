import { beforeEach, expect, it, vi } from 'vitest';
import type { AccountState } from '../src/account/account';

/** What the account and Firestore answer: `answer` gets each query's `where` clauses as "field op value" */
const fake = vi.hoisted(() => ({ isAdmin: false, queries: [] as string[][], answer: (_: string[]): object[] => [] }));

vi.mock('../src/firebase', () => ({ db: {} }));
vi.mock('../src/account/account', () => {
  const account = () => ({ ready: true, plusKnown: true, user: { uid: 'me' }, isAdmin: fake.isAdmin }) as unknown as AccountState;
  return { getAccount: account, whenAccountReady: async () => account(), whenPlusKnown: async () => account(), subscribeAccount: () => () => {} };
});
vi.mock('../src/store/offline', () => ({
  getSavedTabs: async () => new Map(),
  saveTabs: async () => {},
  deleteSavedTabs: async () => {},
  deleteSavedTabsWithStatus: async () => {},
}));
vi.mock('firebase/firestore/lite', () => ({
  collection: () => null,
  where: (field: string, op: string, value: unknown) => [`${field} ${op} ${value}`],
  and: (...clauses: string[][]) => clauses.flat(),
  or: (...clauses: string[][]) => clauses.flat(),
  limit: () => [],
  query: (_: unknown, ...clauses: string[][]) => clauses.flat(),
  getDocs: async (clauses: string[]) => {
    fake.queries.push(clauses);
    return { docs: fake.answer(clauses).map((data) => ({ id: 't1', data: () => data })) };
  },
  Timestamp: class {},
}));

const { refreshTab } = await import('../src/data/tabs');

/** The query for everyone's private and taken-down tabs, which the rules only allow admins */
const asksAsAdmin = (clauses: string[]) => clauses.includes('status in private,takedown');

beforeEach(() => {
  vi.stubGlobal('navigator', { onLine: true });
  fake.queries = [];
  fake.answer = (clauses) => (asksAsAdmin(clauses) ? [{ id: 't1', status: 'private', song_name: 'Secret Song', readers: ['alice'] }] : []);
});

it("lets an admin open someone else's private tab", async () => {
  fake.isAdmin = true;
  expect(await refreshTab('t1')).toMatchObject({ id: 't1', status: 'private', songName: 'Secret Song' });
});

it("doesn't ask for others' private tabs for anyone else", async () => {
  fake.isAdmin = false;
  expect(await refreshTab('t1')).toBeNull();
  expect(fake.queries.some(asksAsAdmin)).toBe(false);
});

it('only asks as an admin for tabs the other queries did not find', async () => {
  fake.isAdmin = true;
  fake.answer = () => [{ id: 't1', status: 'approved', song_name: 'Public Song' }];
  await refreshTab('t1');
  expect(fake.queries).toHaveLength(1);
});
