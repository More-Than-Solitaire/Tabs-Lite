import { beforeEach, expect, it, vi } from 'vitest';
import type { NewTabFields } from '../src/model/newTab';

/** The tabs on the server, and whether its next answer to a write gets lost */
const server = vi.hoisted(() => ({ tabs: new Map<string, Record<string, unknown>>(), loseAnswer: false }));
const refused = () => Object.assign(new Error('refused'), { code: 'permission-denied' });

vi.mock('../src/firebase', () => ({ db: {} }));
vi.mock('../src/account/account', () => ({ loadAuth: async () => {}, getAccount: () => ({ user: { uid: 'me' }, isAdmin: false }) }));
vi.mock('../src/data/tabs', () => ({ cacheTab: () => {}, refreshTab: async () => null }));
vi.mock('../src/data/publish', () => ({ publishSubmission: async () => false }));
vi.mock('../src/data/reviewResponses', () => ({ forgetReviewResponse: () => {}, reviewResponseDoc: () => null }));
vi.mock('../src/data/ownFixes', () => ({ forgetPendingFix: () => {}, rememberPendingFix: () => {} }));
vi.mock('firebase/firestore/lite', () => ({
  collection: () => null,
  deleteField: () => undefined,
  serverTimestamp: () => 'now',
  doc: (_: unknown, collection: string, id: string) => ({ collection, id }),
  getDoc: async ({ collection, id }: { collection: string; id: string }) => {
    const data = collection === 'songs' ? { song_name: 'Song', artist_id: 'a', artist_name: 'Artist', song_genre: 'rock' } : server.tabs.get(id);
    return { exists: () => !!data, data: () => data };
  },
  // as the rules have it: a tab that's there can't be created again, and only one that isn't approved can be changed
  setDoc: async ({ id }: { id: string }, data: Record<string, unknown>) => {
    if (server.tabs.has(id)) throw refused();
    server.tabs.set(id, data);
    if (server.loseAnswer) throw Object.assign(new Error('offline'), { code: 'unavailable' });
  },
  updateDoc: async ({ id }: { id: string }, change: Record<string, unknown>) => {
    const tab = server.tabs.get(id);
    if (!tab || tab.status === 'approved') throw refused();
    server.tabs.set(id, { ...tab, ...change });
  },
}));

const { createTab, wasRefused } = await import('../src/data/create');
const fields = (content: string): NewTabFields => ({ content, versionDescription: '', difficulty: 'novice', tuning: 'E A D G B E', capo: 0 });

/** Sends a tab whose answer is lost, though it arrives */
async function sendWithoutAnswer(content: string) {
  server.loseAnswer = true;
  const error = await createTab('id', 'song', fields(content), false, 'Chords').catch((e) => e);
  expect(wasRefused(error)).toBe(false);
  server.loseAnswer = false;
}

beforeEach(() => {
  server.tabs.clear();
  server.loseAnswer = false;
});

it('updates the tab that arrived without an answer instead of adding another', async () => {
  await sendWithoutAnswer('first');
  const tab = await createTab('id', 'song', fields('second'), false, 'Chords');
  expect(tab).toMatchObject({ id: 'id', content: 'second', status: 'pending' });
  expect([...server.tabs.values()].map((t) => t.content)).toEqual(['second']);
});

it('counts a tab that was approved meanwhile as sent, unless it was changed since', async () => {
  await sendWithoutAnswer('first');
  server.tabs.set('id', { ...server.tabs.get('id'), status: 'approved' });
  expect((await createTab('id', 'song', fields('first'), false, 'Chords')).status).toBe('approved');
  const error = await createTab('id', 'song', fields('second'), false, 'Chords').catch((e) => e);
  expect(wasRefused(error)).toBe(true);
});
