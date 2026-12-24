import { beforeEach, expect, it, vi } from 'vitest';

const written = vi.hoisted(() => [] as { expiresAt: number }[]);
vi.mock('../src/firebase', () => ({ app: { options: {} }, EMULATOR: {}, useEmulators: false }));
vi.mock('../src/account/account', () => ({ loadAuth: async () => {}, whenAccountReady: async () => ({ user: { uid: 'tv' } }) }));
vi.mock('firebase/app', () => ({ initializeApp: vi.fn() }));
vi.mock('firebase/auth', () => ({}));
vi.mock('firebase/firestore', () => ({
  setLogLevel: vi.fn(),
  getFirestore: () => ({}),
  doc: vi.fn(),
  serverTimestamp: vi.fn(),
  setDoc: async (_: unknown, data: { expiresAt: number }) => void written.push(data),
  Timestamp: { fromMillis: (ms: number) => ms },
}));

const { createPairing } = await import('../src/data/castPairing');
const { PAIRING_LIFETIME_MS } = await import('../src/model/castCode');

const HOUR = 60 * 60 * 1000;
const now = Date.parse('2026-12-24T12:00:00Z');

beforeEach(() => {
  written.length = 0;
  vi.useFakeTimers({ toFake: ['Date'] });
});

it.each([['right', 0], ['an hour fast', HOUR], ['a day slow', -24 * HOUR]])('makes a code the server takes when the TV clock is %s', async (_, wrongBy) => {
  vi.setSystemTime(now + wrongBy);
  vi.stubGlobal('fetch', async () => new Response(null, { headers: { date: new Date(now).toUTCString() } }));
  const { expiresAt } = await createPairing();
  // the rules compare this with the server's clock, and the page the other with its own
  expect(written[0].expiresAt).toBe(now + PAIRING_LIFETIME_MS);
  expect(expiresAt).toBe(now + wrongBy + PAIRING_LIFETIME_MS);
});

it('goes by the clock of the TV if it can’t ask for the time', async () => {
  vi.setSystemTime(now);
  vi.stubGlobal('fetch', async () => Promise.reject(new TypeError('Failed to fetch')));
  await createPairing();
  expect(written[0].expiresAt).toBe(now + PAIRING_LIFETIME_MS);
});
