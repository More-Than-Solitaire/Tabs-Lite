import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import type { AccountState } from '../src/account/account';
import { toTab, type Tab } from '../src/model/tab';

/** The tabs saved on this device, and how the server answers */
const fake = vi.hoisted(() => ({ saved: new Map<string, unknown>(), server: (): Promise<{ docs: object[] }> => Promise.resolve({ docs: [] }) }));

vi.mock('../src/firebase', () => ({ db: {} }));
vi.mock('../src/account/account', () => {
  const account = () => ({ ready: true, plusKnown: true, user: { uid: 'me' }, isAdmin: false }) as unknown as AccountState;
  return { getAccount: account, whenAccountReady: async () => account(), whenPlusKnown: async () => account(), subscribeAccount: () => () => {} };
});
vi.mock('../src/store/offline', () => ({
  getSavedTabs: async (ids: string[]) => new Map(ids.filter((id) => fake.saved.has(id)).map((id) => [id, { id, tab: fake.saved.get(id), savedAt: Date.now() }])),
  saveTabs: async () => {},
  deleteSavedTabs: async (ids: string[]) => ids.forEach((id) => fake.saved.delete(id)),
  deleteSavedTabsWithStatus: async () => {},
}));
vi.mock('firebase/firestore/lite', () => ({
  collection: () => null,
  where: () => null,
  and: () => null,
  or: () => null,
  limit: () => null,
  query: () => null,
  getDocs: () => fake.server(),
  Timestamp: class {},
}));

let tabs: typeof import('../src/data/tabs');
const save = (id: string, status: Tab['status']) => fake.saved.set(id, toTab({ id, status, song_name: `Song ${id}` }));

beforeEach(async () => {
  vi.useFakeTimers();
  vi.spyOn(console, 'warn').mockImplementation(() => {});
  vi.stubGlobal('navigator', { onLine: true });
  fake.saved.clear();
  vi.resetModules();
  tabs = await import('../src/data/tabs');
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

it("shows a playlist's saved tabs though another can't be downloaded", async () => {
  save('a', 'approved');
  fake.server = () => Promise.reject(new Error('unavailable'));
  const onSaved = vi.fn();
  await expect(tabs.fetchTabs(['a', 'gone'], onSaved)).rejects.toThrow('unavailable');
  expect([...onSaved.mock.calls[0][0].keys()]).toEqual(['a']);
});

it('opens the saved copy of a private tab when the server does not answer', async () => {
  save('mine', 'private');
  fake.server = () => new Promise(() => {});
  const opened = tabs.fetchTab('mine');
  await vi.advanceTimersByTimeAsync(5000);
  expect(await opened).toMatchObject({ songName: 'Song mine' });
});

it('closes a private tab next time if the server says late that it is not shared any more', async () => {
  save('theirs', 'private');
  fake.server = () => new Promise((resolve) => setTimeout(() => resolve({ docs: [] }), 6000));
  const opened = tabs.fetchTab('theirs');
  await vi.advanceTimersByTimeAsync(5000);
  expect(await opened).not.toBeNull();
  await vi.advanceTimersByTimeAsync(60_000);
  expect(fake.saved.has('theirs')).toBe(false);
  fake.server = () => Promise.resolve({ docs: [] });
  expect(await tabs.fetchTab('theirs')).toBeNull();
});
