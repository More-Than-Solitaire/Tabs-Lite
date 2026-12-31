import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { beforeEach, describe, expect, it, vi } from 'vitest';

const ACCOUNT = '/__/account';
const ARRIVED = '/__/arrived';
const answer = {
  type: 'review',
  uid: 'me',
  tabId: '12',
  kind: 'fix',
  decision: 'approve',
  newVersion: '',
  songName: 'Creep',
  artistName: 'Radiohead',
  reason: '',
  summary: 'Fixed the bridge',
};

let handlers: Record<string, (event: unknown) => void>;
/** What the page shares with the worker; null before it has */
let shared: Map<string, string> | null;
let pages: { url: string; focus: () => void; postMessage: (m: unknown) => void }[];
const showNotification = vi.fn();
const openWindow = vi.fn();

/** Runs the service worker's handler for `type`, until everything it waits for is done */
async function send(type: string, event: object) {
  let work: Promise<unknown> = Promise.resolve();
  handlers[type]({ ...event, waitUntil: (p: Promise<unknown>) => (work = p) });
  await work;
}
const push = (data: object) => send('push', { data: { json: () => ({ data, from: '442430777802' }) } });
/** The title and body a push shows */
async function shown(data: object) {
  await push({ ...answer, ...data });
  const [title, { body }] = showNotification.mock.lastCall!;
  return { title, body };
}

beforeEach(() => {
  vi.clearAllMocks();
  handlers = {};
  shared = new Map([[ACCOUNT, 'me']]);
  pages = [];
  const self = {
    __VERSION__: 'v',
    __PRECACHE__: [],
    location: { origin: 'https://tabslite.com' },
    addEventListener: (type: string, handler: (event: unknown) => void) => (handlers[type] = handler),
    registration: { showNotification },
    clients: { matchAll: async () => pages, openWindow },
  };
  const caches = {
    has: async (name: string) => name === 'review-notifications' && shared !== null,
    open: async () => ({
      match: async (key: string) => (shared!.has(key) ? { text: async () => shared!.get(key) } : undefined),
      put: async (key: string) => void shared!.set(key, ''),
    }),
  };
  runInNewContext(readFileSync('sw/sw.js', 'utf8'), { self, caches, URL, Response, Request, fetch, setTimeout });
});

describe('what a notification says', () => {
  it('approved fix', async () => {
    expect(await shown({})).toEqual({
      title: 'Your fix was approved',
      body: 'Creep by Radiohead.\nEveryone sees it now.\nYou changed: Fixed the bridge',
    });
  });

  it('fix made a new version', async () => {
    expect(await shown({ kind: 'tab', newVersion: 'true' })).toEqual({
      title: 'Your fix is now its own version',
      body: 'Creep by Radiohead.\nEveryone can find it in search next to the original, which stays as it was.\nYou changed: Fixed the bridge',
    });
  });

  it('declined fix', async () => {
    expect(await shown({ decision: 'reject', reason: 'The capo is wrong.' })).toEqual({
      title: 'Your fix wasn’t approved',
      body: 'Creep by Radiohead\nThe capo is wrong.\nYou changed: Fixed the bridge',
    });
  });

  it('approved tab', async () => {
    expect(await shown({ kind: 'tab', summary: '' })).toEqual({
      title: 'Your tab was approved',
      body: 'Creep by Radiohead.\nEveryone can find it in search now.',
    });
  });

  it('declined tab', async () => {
    expect(await shown({ kind: 'tab', decision: 'reject', reason: 'It’s only lyrics.', summary: '' })).toEqual({
      title: 'Your tab wasn’t approved',
      body: 'Creep by Radiohead\nIt’s only lyrics.',
    });
  });

  it('leaves out what it doesn’t know', async () => {
    expect((await shown({ summary: '' })).body).toBe('Creep by Radiohead.\nEveryone sees it now.');
    expect((await shown({ decision: 'reject', artistName: '', summary: '' })).body).toBe('Creep\nYou can change it and submit it again.');
  });
});

describe('push', () => {
  it('replaces an earlier answer about the tab, and opens the tab', async () => {
    await push(answer);
    expect(showNotification.mock.lastCall![1]).toMatchObject({ tag: 'review-12', renotify: true, data: { path: '/tab/12' } });
  });

  it('has the page fetch the answer', async () => {
    const postMessage = vi.fn();
    pages = [{ url: 'https://tabslite.com/', focus: vi.fn(), postMessage }];
    await push(answer);
    expect(shared!.has(ARRIVED)).toBe(true);
    expect(postMessage).toHaveBeenCalledWith(ARRIVED);
  });

  it.each([
    ['another account’s', () => shared!.set(ACCOUNT, 'someone else')],
    ['one while signed out', () => (shared = null)],
  ])('shows no details of %s', async (_, change) => {
    change();
    await push(answer);
    expect(showNotification).toHaveBeenCalledOnce();
    const text = JSON.stringify(showNotification.mock.lastCall);
    for (const detail of ['Creep', 'Radiohead', 'bridge', '12', 'approved']) expect(text).not.toContain(detail.length > 2 ? detail : `/tab/${detail}`);
    expect(shared?.has(ARRIVED) ?? false).toBe(false);
  });

  it('shows something for a message it can’t read', async () => {
    await send('push', { data: null });
    expect(showNotification).toHaveBeenCalledOnce();
  });
});

describe('notificationclick', () => {
  const click = (data?: object) => send('notificationclick', { notification: { close: vi.fn(), data } });

  it('focuses the window that has the tab open', async () => {
    const focus = vi.fn();
    pages = [
      { url: 'https://tabslite.com/create', focus: vi.fn(), postMessage: vi.fn() },
      { url: 'https://tabslite.com/tab/12/?playlist=a', focus, postMessage: vi.fn() },
    ];
    await click({ path: '/tab/12' });
    expect(focus).toHaveBeenCalledOnce();
    expect(openWindow).not.toHaveBeenCalled();
  });

  it('opens the tab if no window has', async () => {
    pages = [{ url: 'https://tabslite.com/tab/123', focus: vi.fn(), postMessage: vi.fn() }];
    await click({ path: '/tab/12' });
    expect(openWindow).toHaveBeenCalledWith('/tab/12');
  });

  it('opens the site for one without details', async () => {
    await click();
    expect(openWindow).toHaveBeenCalledWith('/');
  });
});
