import { afterEach, beforeEach, expect, it, vi } from 'vitest';

/** A browser's session history, which goes back and forward a moment after it's asked to, like a real one */
class FakeHistory {
  scrollRestoration = 'auto';
  entries: { state: unknown; url: string }[] = [{ state: null, url: 'https://tabslite.com/songs' }];
  index = 0;
  get state() {
    return this.entries[this.index].state;
  }
  get length() {
    return this.entries.length;
  }
  pushState(state: unknown, _: string, url: string) {
    const entry = { state, url: this.resolve(url) };
    this.entries.splice(++this.index, Infinity, entry);
  }
  replaceState(state: unknown, _: string, url: string) {
    this.entries[this.index] = { state, url: this.resolve(url) };
  }
  go(steps: number) {
    setTimeout(() => {
      if (!this.entries[this.index + steps]) return;
      this.index += steps;
      page.dispatchEvent(new Event('popstate'));
    });
  }
  back() {
    this.go(-1);
  }
  private resolve(url: string) {
    return new URL(url, this.entries[this.index].url).href;
  }
  /** The paths in the history */
  get paths() {
    return this.entries.map((e) => new URL(e.url).pathname);
  }
}

let page: EventTarget;
let fake: FakeHistory;
let storage: Map<string, string>;
/** Whether the site is open as an installed app */
let installed: boolean;
/** Runs what components do in their layout effects, without rendering them */
const layoutEffects: (() => void | (() => void))[] = [];

vi.mock('preact/hooks', () => ({
  useEffect: () => {},
  useLayoutEffect: (effect: () => void | (() => void)) => void layoutEffects.push(effect),
  useRef: (value: unknown) => ({ current: value }),
  useState: (initial: unknown) => [typeof initial === 'function' ? initial() : initial, () => {}],
}));

beforeEach(() => {
  // real ones would make the tests depend on how busy the computer is
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
  vi.resetModules();
  layoutEffects.length = 0;
  page = Object.assign(new EventTarget(), {
    scrollY: 0,
    scrollTo(this: { scrollY: number }, to: number | { top: number }, y?: number) {
      this.scrollY = typeof to === 'object' ? to.top : y!;
    },
  });
  fake = new FakeHistory();
  storage = new Map();
  vi.stubGlobal('window', page);
  vi.stubGlobal('history', fake);
  const href = () => fake.entries[fake.index].url;
  vi.stubGlobal('location', {
    get href() {
      return href();
    },
    get pathname() {
      return new URL(href()).pathname;
    },
    get hash() {
      return new URL(href()).hash;
    },
  });
  vi.stubGlobal('document', Object.assign(new EventTarget(), { visibilityState: 'visible' }));
  vi.stubGlobal('sessionStorage', { getItem: (k: string) => storage.get(k) ?? null, setItem: (k: string, v: string) => storage.set(k, v) });
  vi.stubGlobal('localStorage', { getItem: (k: string) => storage.get(k) ?? null, setItem: (k: string, v: string) => storage.set(k, v), removeItem: (k: string) => storage.delete(k) });
  installed = false;
  vi.stubGlobal('matchMedia', () => ({ matches: installed }));
  vi.stubGlobal('requestAnimationFrame', (f: () => void) => setTimeout(f));
  vi.stubGlobal('cancelAnimationFrame', (id: number) => clearTimeout(id));
});

afterEach(() => void vi.useRealTimers());

/** Long enough for the fake history and the router to settle */
const settle = () => vi.advanceTimersByTimeAsync(100);
const scroll = (y: number) => Object.assign(page, { scrollY: y });
const scrollY = () => (page as unknown as { scrollY: number }).scrollY;

/** The router, with helpers standing in for components */
async function load() {
  const router = await import('../src/router');
  const run = (use: () => void) => {
    const before = layoutEffects.length;
    use();
    return layoutEffects.splice(before).map((effect) => effect());
  };
  /** Renders the page for the current URL */
  const show = () => void run(() => router.useShownLocation());
  /** Opens something over the page; returns what closes it without Back */
  const open = (onBack: () => void) => run(() => router.useBackToClose(true, onBack))[0] as () => void;
  /** Has the router ask before Back leaves the site */
  const openUnder = (ask: () => void) => void run(() => router.useAskBeforeBackLeavesSite(true, ask));
  show();
  return { ...router, show, open, openUnder };
}

it('goes back to where a page was scrolled, and opens new pages at the top', async () => {
  const { navigate, show } = await load();
  scroll(1100);
  navigate('/tab/1');
  show();
  expect(scrollY()).toBe(0);
  scroll(300);
  fake.back();
  await settle();
  show();
  expect(scrollY()).toBe(1100);
  fake.go(1);
  await settle();
  show();
  expect(scrollY()).toBe(300);
});

it('scrolls back after a reload', async () => {
  await load();
  scroll(700);
  Object.assign(document, { visibilityState: 'hidden' });
  document.dispatchEvent(new Event('visibilitychange'));
  vi.resetModules();
  scroll(0);
  await load();
  expect(scrollY()).toBe(700);
});

it('Back closes what is open instead of leaving the page', async () => {
  const { navigate, show, open } = await load();
  navigate('/tab/1');
  show();
  const closed = vi.fn();
  open(closed);
  await settle();
  expect(fake.paths).toEqual(['/songs', '/tab/1', '/tab/1']);
  fake.back();
  await settle();
  expect(closed).toHaveBeenCalledTimes(1);
  expect(location.pathname).toBe('/tab/1');
  fake.back();
  await settle();
  expect(location.pathname).toBe('/songs');
  expect(closed).toHaveBeenCalledTimes(1);
});

it('leaves no entry behind when it is closed another way', async () => {
  const { navigate, show, open } = await load();
  navigate('/tab/1');
  show();
  const closed = vi.fn();
  const close = open(closed);
  await settle();
  close();
  await settle();
  expect(fake.index).toBe(1);
  expect(closed).not.toHaveBeenCalled();
  // Forward, to what was closed
  fake.go(1);
  await settle();
  expect(fake.index).toBe(1);
});

it('closes one thing at a time', async () => {
  const { open } = await load();
  const menu = vi.fn();
  const dialog = vi.fn();
  open(menu);
  await settle();
  open(dialog);
  await settle();
  fake.back();
  await settle();
  expect([menu.mock.calls.length, dialog.mock.calls.length]).toEqual([0, 1]);
  fake.back();
  await settle();
  expect(menu).toHaveBeenCalledTimes(1);
  expect(fake.index).toBe(0);
});

it('swaps one dialog for another without touching the history', async () => {
  const { open } = await load();
  const first = open(() => {});
  await settle();
  const pushes = vi.spyOn(fake, 'pushState');
  const steps = vi.spyOn(fake, 'go');
  first();
  open(() => {});
  await settle();
  expect(pushes).not.toHaveBeenCalled();
  expect(steps).not.toHaveBeenCalled();
});

it('follows a link from inside a dialog in a menu', async () => {
  const { navigate, show, open } = await load();
  open(() => {});
  open(() => {});
  await settle();
  navigate('/account');
  await settle();
  show();
  expect(fake.paths).toEqual(['/songs', '/account']);
  fake.back();
  await settle();
  expect(location.pathname).toBe('/songs');
});

it('replaces the page under a dialog', async () => {
  const { navigate, show, open } = await load();
  navigate('/create');
  show();
  open(() => {});
  await settle();
  navigate('/tab/1', true);
  await settle();
  expect(fake.paths.slice(0, fake.index + 1)).toEqual(['/songs', '/tab/1']);
});

it('changes the URL of the page under a dialog, which stays open', async () => {
  const { replaceUrl, open } = await load();
  const closed = vi.fn();
  open(closed);
  await settle();
  replaceUrl('/songs?letter=B');
  expect(closed).not.toHaveBeenCalled();
  fake.back();
  await settle();
  expect(closed).toHaveBeenCalled();
  expect(location.href).toBe('https://tabslite.com/songs?letter=B');
});

it('leaves with Back after the guard asked in a dialog', async () => {
  const { navigate, show, open, guardNavigation } = await load();
  navigate('/create');
  show();
  let leave: (() => void) | null = null;
  guardNavigation((l) => {
    leave = l;
    return false;
  });
  fake.back();
  await settle();
  expect(location.pathname).toBe('/create');
  open(() => {});
  await settle();
  leave!();
  await settle();
  expect(location.pathname).toBe('/songs');
});

it('does not ask the guard when Back only closes something', async () => {
  const { guardNavigation, open } = await load();
  const asked = vi.fn(() => false);
  guardNavigation(asked);
  open(() => {});
  await settle();
  fake.back();
  await settle();
  expect(asked).not.toHaveBeenCalled();
});

it('asks before Back leaves the site from its first page, once what is over the page is closed', async () => {
  const { open, openUnder } = await load();
  const closed = vi.fn();
  const asked = vi.fn();
  open(closed);
  openUnder(asked);
  await settle();
  fake.back();
  await settle();
  expect(closed).toHaveBeenCalled();
  expect(asked).not.toHaveBeenCalled();
  fake.back();
  await settle();
  expect(asked).toHaveBeenCalled();
  expect(location.pathname).toBe('/songs');
});

it('leaves asking to the guard when a page of the site is behind', async () => {
  const { navigate, show, openUnder } = await load();
  navigate('/create');
  show();
  const entries = fake.length;
  openUnder(() => {});
  await settle();
  expect(fake.length).toBe(entries);
});

it('knows whether there is a page of its own to go back to', async () => {
  const { navigate, show, open, canGoBack } = await load();
  expect(canGoBack()).toBe(false);
  // Previous and Next in a playlist replace the page, so there's still nothing behind it
  navigate('/tab/1', true);
  show();
  expect(canGoBack()).toBe(false);
  navigate('/tab/2');
  show();
  expect(canGoBack()).toBe(true);
  open(() => {});
  await settle();
  fake.back();
  await settle();
  expect(canGoBack()).toBe(true);
  fake.back();
  await settle();
  expect(canGoBack()).toBe(false);
});

it('changes the page once a transition has its picture of the old one, and still scrolls back', async () => {
  const { navigate, show } = await load();
  const moves: (string | undefined)[] = [];
  const pictures: (() => void)[] = [];
  const dataset: { pageMove?: string } = {};
  const urls: string[] = [];
  page.addEventListener('locationchange', () => urls.push(location.pathname));
  vi.stubGlobal('matchMedia', () => ({ matches: false }));
  Object.assign(document, {
    documentElement: { dataset },
    startViewTransition: (update: () => Promise<void>) => {
      moves.push(dataset.pageMove);
      pictures.push(() => void update());
      return { finished: new Promise(() => {}), ready: Promise.resolve() };
    },
  });

  scroll(1100);
  navigate('/tab/1');
  expect([urls, scrollY()]).toEqual([[], 1100]); // still the old page
  pictures.shift()!();
  show();
  expect([urls, scrollY()]).toEqual([['/tab/1'], 0]);

  fake.back();
  await settle();
  expect(scrollY()).toBe(0);
  pictures.shift()!();
  show();
  expect([urls.at(-1), scrollY()]).toEqual(['/songs', 1100]);
  expect(moves).toEqual(['forward', 'back']);

  // Back before the next page showed: it mustn't scroll the first one to the top
  navigate('/tab/2');
  fake.back();
  await settle();
  pictures.forEach((ready) => ready());
  show();
  expect([location.pathname, scrollY()]).toEqual(['/songs', 1100]);
});

it('goes back to a section of the navigation as it was left', async () => {
  const { navigate, openSection, show } = await load();
  openSection('/playlists');
  show();
  scroll(150);
  navigate('/playlist/x');
  show();
  scroll(800);
  openSection('/favorites');
  show();
  expect(scrollY()).toBe(0);
  openSection('/playlists');
  show();
  expect(location.pathname).toBe('/playlist/x');
  expect(scrollY()).toBe(800);
  // Back goes to the section's first page, not the section before
  fake.back();
  await settle();
  show();
  expect(location.pathname).toBe('/playlists');
  expect(scrollY()).toBe(150);
  navigate('/playlist/y');
  show();
  openSection('/playlists');
  show();
  expect(location.pathname).toBe('/playlists');
  expect(scrollY()).toBe(150);
});

it('opens the installed app where it was left, with the pages behind it', async () => {
  installed = true;
  fake.entries = [{ state: null, url: 'https://tabslite.com/' }];
  const { navigate, openSection, show } = await load();
  openSection('/favorites');
  show();
  navigate('/tab/1');
  show();
  scroll(640);
  Object.assign(document, { visibilityState: 'hidden' });
  document.dispatchEvent(new Event('visibilitychange'));

  // closed by the phone, and opened again at the start URL
  const reopen = async () => {
    vi.resetModules();
    fake.entries = [{ state: null, url: 'https://tabslite.com/' }];
    fake.index = 0;
    scroll(0);
    return load();
  };
  await reopen();
  expect(location.pathname).toBe('/tab/1');
  expect(scrollY()).toBe(640);
  expect(fake.paths).toEqual(['/favorites', '/tab/1']);

  installed = false;
  await reopen();
  expect(fake.paths).toEqual(['/']);
});

it("keeps only the open section in the installed app's history, so Back stops at its first page", async () => {
  installed = true;
  fake.entries = [{ state: null, url: 'https://tabslite.com/' }];
  const { navigate, openSection, show, canGoBack } = await load();
  openSection('/playlists');
  show();
  navigate('/playlist/x');
  show();
  scroll(500);
  const pages: string[] = [];
  page.addEventListener('locationchange', () => pages.push(location.pathname));
  page.addEventListener('popstate', () => pages.push(`popstate ${location.pathname}`));
  openSection('/favorites');
  await settle();
  show();
  // the pages it went back past never showed
  expect(pages).toEqual(['/favorites']);
  expect(fake.index).toBe(0);
  expect(canGoBack()).toBe(false);

  openSection('/playlists');
  await settle();
  show();
  expect(fake.paths).toEqual(['/playlists', '/playlist/x']);
  expect(scrollY()).toBe(500);
  expect(canGoBack()).toBe(true);
  fake.back();
  await settle();
  show();
  expect(location.pathname).toBe('/playlists');
  expect(canGoBack()).toBe(false);
});

it('leaves an open dialog and the section together in the installed app', async () => {
  installed = true;
  fake.entries = [{ state: null, url: 'https://tabslite.com/' }];
  const { navigate, openSection, show, open } = await load();
  navigate('/tab/1');
  show();
  open(() => {});
  await settle();
  openSection('/tuner');
  await settle();
  show();
  expect([location.pathname, fake.index]).toEqual(['/tuner', 0]);
});
