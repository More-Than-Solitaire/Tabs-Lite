import { beforeEach, expect, it, vi } from 'vitest';

type Fields = Record<string, unknown>;
const server = vi.hoisted(() => ({ lists: [] as { id: string; fields: Record<string, unknown> }[][], approvedTabs: new Set<string>(), tabReads: 0 }));

vi.mock('../src/firebase', () => ({ db: {} }));
vi.mock('firebase/firestore/lite', () => ({
  collection: (_: unknown, name: string) => name,
  query: (from: unknown, ...parts: unknown[]) => [from, ...parts].flat(),
  where: (field: string, _: string, value: unknown) => ({ [field]: value }),
  orderBy: () => 'orderBy',
  limit: () => 'limit',
  startAfter: () => 'startAfter',
  getDocs: async (q: unknown[]) => {
    if (q[0] === 'tabs') {
      server.tabReads++;
      const { song_id, artist_id } = Object.assign({}, ...q.filter((part) => typeof part === 'object')) as Fields;
      return { empty: !server.approvedTabs.has(String(song_id ?? artist_id)) };
    }
    const docs = (server.lists.shift() ?? []).map(({ id, fields }) => ({ id, data: () => fields, get: (field: string) => fields[field] }));
    return { docs };
  },
}));

const { artistsByLetterPager, songsByLetterPager } = await import('../src/data/browse');

beforeEach(() => Object.assign(server, { lists: [], approvedTabs: new Set(), tabReads: 0 }));

const song = (id: string, status?: string) => ({ id, fields: { song_id: id, song_name: `A ${id}`, artist_name: 'X', ...(status && { status }) } });

it('leaves out songs nobody has reviewed', async () => {
  server.lists = [[song('1', 'approved'), song('2', 'pending'), song('3', 'pending'), song('4')]];
  server.approvedTabs.add('3'); // a tab of it was approved, though the song never was
  const songs = await songsByLetterPager('A').next();
  expect(songs.map((s) => s.id)).toEqual(['1', '3', '4']);
  expect(server.tabReads).toBe(2);
});

it('leaves out artists nobody has reviewed', async () => {
  const artist = (id: string, status?: string) => ({ id, fields: { artist_id: id, artist_name: `A ${id}`, ...(status && { status }) } });
  server.lists = [[artist('1'), artist('2', 'pending')]];
  expect((await artistsByLetterPager('A').next()).map((a) => a.artistId)).toEqual(['1']);
});

it('goes on to the next page when none on one can be shown', async () => {
  server.lists = [Array.from({ length: 50 }, (_, i) => song(`p${i}`, 'pending')), [song('1')]];
  const pager = songsByLetterPager('A');
  expect((await pager.next()).map((s) => s.id)).toEqual(['1']);
  expect(pager.done).toBe(true);
});
