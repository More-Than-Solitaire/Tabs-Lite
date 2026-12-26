import { useEffect, useLayoutEffect, useRef, useState, type Dispatch, type StateUpdater } from 'preact/hooks';
import { EntryStore } from './model/entryStore';
import { asSection, leftAt, parseLeftAt, sectionOf, SectionStacks, type Section, type SectionPage } from './model/sections';
import { runsAsApp } from './store/install';
import { animatesPages, changePage, moveOf, pageRendered, type PageMove } from './pageTransition';

/**
 * Client-side navigation with the History API; Hosting rewrites every path to index.html.
 *
 * Every history entry carries an ID, which its scroll position and loaded data are kept under. What opens over a page
 * (`useBackToClose`) has an entry of its own above the page's, with the same ID and URL, for Back to close it.
 */
interface EntryState {
  id: string;
  /** How many overlays are open in this entry; 0 for the page itself */
  overlays: number;
  /** How many of the app's pages are behind this one, for Back to go to; 0 when it was opened from outside */
  depth: number;
  /** The section of the phone's navigation the page was opened in */
  section: Section;
}

/** How many pages back keep their data and scroll position */
const KEPT_ENTRIES = 40;
/** Where the scroll positions are kept for a reload, or for a phone closing the page in the background */
const SCROLLS_KEY = 'tabslite:scroll';
/** Where the installed app keeps what was on screen, for when the phone closes it (see `leftAt`) */
const LEFT_AT_KEY = 'tabslite:leftAt';
/** How long to wait for a page to load enough to scroll back to where it was, in ms */
const RESTORE_SCROLL_MS = 4_000;
/** How long to wait for the browser to go back before carrying on without it, in ms */
const TRAVERSE_TIMEOUT_MS = 1_000;

const store = new EntryStore(KEPT_ENTRIES);
let entryCount = 0;
// entries outlive a reload, so the IDs have to differ between page loads
const newId = () => `${Date.now().toString(36)}-${(entryCount++).toString(36)}`;

/** The state the router gave the current history entry, or null for one it didn't make (a `#hash` typed in the address bar) */
function readState(): EntryState | null {
  const state = history.state as Partial<EntryState> | null;
  if (typeof state?.id !== 'string' || typeof state.overlays !== 'number') return null;
  return { id: state.id, overlays: state.overlays, depth: state.depth ?? 0, section: asSection(state.section) ?? '/' };
}

/** The URL on screen without its origin */
const shownUrl = () => location.href.slice(new URL(location.href).origin.length);

/**
 * Opens the installed app where it was left a while ago: iOS closes apps in the background, and starts them at the home
 * page. Returns the pages that are now in the history, or null for an ordinary start.
 */
function reopen(): { section: Section; pages: SectionPage[]; scroll: number } | null {
  if (history.state !== null || shownUrl() !== '/' || !runsAsApp()) return null;
  let left;
  try {
    left = parseLeftAt(localStorage.getItem(LEFT_AT_KEY), Date.now());
  } catch {
    return null; // storage is blocked
  }
  if (!left) return null;
  const { section, scroll } = left;
  const pages = left.urls.map((url) => ({ id: newId(), url }));
  pages.forEach(({ id, url }, depth) => {
    const state: EntryState = { id, overlays: 0, depth, section };
    if (depth === 0) history.replaceState(state, '', url);
    else history.pushState(state, '', url);
  });
  return { section, pages, scroll };
}

const reopened = reopen();

/** The entry the user is on. `href` is the URL to go back to when they decline to leave it with Back. */
let current = { ...(readState() ?? { id: newId(), overlays: 0, depth: 0, section: sectionOf(location.pathname) ?? '/' }), href: location.href };
const sections = new SectionStacks(current.section, { id: current.id, url: shownUrl() });
if (reopened) sections.switched(reopened.section, reopened.pages);
/** The current entry's state, as it's kept in the history */
const entryState = (): EntryState => ({ id: current.id, overlays: current.overlays, depth: current.depth, section: current.section });
/** The entry whose page is on screen, which is behind `current` until the page has rendered */
let shownId = current.id;
/** Whether the current page was reached with Back or Forward */
let traversed = false;

// The router scrolls itself: browsers do it before a page has its content, or not at all.
history.scrollRestoration = 'manual';
history.replaceState(entryState(), '', location.href);
try {
  store.restoreScrolls(sessionStorage.getItem(SCROLLS_KEY));
} catch {
  // storage is blocked: a reload opens at the top
}
if (reopened) store.setScroll(current.id, reopened.scroll);
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState !== 'hidden') return;
  keepEntry();
  rememberPlace();
  try {
    sessionStorage.setItem(SCROLLS_KEY, store.scrollsJson());
  } catch {
    // storage is blocked or full
  }
});

/** Keeps what's on screen for `reopen`, in the installed app. */
function rememberPlace() {
  if (!runsAsApp()) return;
  const left = leftAt(sections.current, sections.open, store.scrollOf(current.id) ?? 0, Date.now());
  try {
    if (left) localStorage.setItem(LEFT_AT_KEY, JSON.stringify(left));
    else localStorage.removeItem(LEFT_AT_KEY);
  } catch {
    // storage is blocked or full: the app opens at its home page
  }
}

/**
 * Goes to a section of the phone's navigation as it was left: the same page, scrolled to where it was, with Back leading to
 * the pages before it. From inside the section, it goes to its first page. In a browser, Back goes on to the section before;
 * the installed app's history only has the section that's open, as an iPhone app's Back stops at its first page.
 */
export function openSection(section: Section) {
  const own = runsAsApp();
  const leave = () =>
    atPage(() => {
      keepEntry();
      if (own) rewind(open);
      else open();
    });
  const open = () => {
    const pages = sections.pagesToOpen(section).map(({ id, url }, index) => {
      const page = { id: newId(), url };
      if (id) store.copy(id, page.id);
      current = { id: page.id, overlays: 0, depth: own ? index : current.depth + 1, section, href: new URL(url, location.href).href };
      if (own && index === 0) history.replaceState(entryState(), '', url);
      else history.pushState(entryState(), '', url);
      return page;
    });
    sections.switched(section, pages);
    traversed = true; // it's come back to, so nothing in it takes focus
    restoreScroll(store.scrollOf(current.id) ?? 0);
    changePage('fade', () => window.dispatchEvent(new Event('locationchange')));
  };
  if (guardAllows(leave)) leave();
}

/** Goes back to the app's first history entry without showing it, then runs `then`, which replaces it. */
function rewind(then: () => void) {
  if (current.depth === 0) return then();
  rewinding = true;
  traverseBack(current.depth, [then]);
}

/**
 * Goes to `url` in the app. `replace` takes the current page's place in the history, so Back skips it; when only the
 * page's parameters change, that also keeps its scroll position. `move` is how the new page comes in.
 */
export function navigate(url: string, replace = false, move: PageMove = 'forward') {
  const samePage = replace && new URL(url, location.href).pathname === location.pathname;
  const leave = samePage
    ? () => {
        replaceUrl(url);
        window.dispatchEvent(new Event('locationchange'));
      }
    : () => atPage(() => go(url, replace, move));
  if (guardAllows(leave)) leave();
}

/** Goes to `url` in place of the current page, opening it at the top even if it's the same page. */
export function replacePage(url: string, move: PageMove = 'forward') {
  const leave = () => atPage(() => go(url, true, move));
  if (guardAllows(leave)) leave();
}

/** Goes back to the page before this one, asking the navigation guard first. */
export function goBack() {
  atPage(() => history.back());
}

/** Whether the page before this one is the app's own, rather than another site or nothing (opened from a link). */
export const canGoBack = () => current.depth > 0;

/** Changes the current page's URL without navigating. */
export function replaceUrl(url: string) {
  // under an open overlay, the page's own entry gets it once Back reaches it (see `popstate`)
  history.replaceState(entryState(), '', url);
  current.href = location.href;
  sections.urlChanged(shownUrl());
}

function go(url: string, replace: boolean, move: PageMove) {
  keepEntry();
  const state: EntryState = { id: newId(), overlays: 0, depth: replace ? current.depth : current.depth + 1, section: sections.sectionFor(url) };
  sections.opened({ id: state.id, url }, replace);
  if (replace) history.replaceState(state, '', url);
  else history.pushState(state, '', url);
  current = { ...state, href: location.href };
  traversed = false;
  stopRestoring();
  changePage(move, () => {
    window.dispatchEvent(new Event('locationchange'));
    // going Back before the page changed has its own place to scroll to
    if (current.id === state.id) window.scrollTo(0, 0);
  });
}

let guard: ((leave: () => void) => boolean) | null = null;
/** Set while leaving after the guard first declined, so going Back again isn't questioned */
let leavingPast = false;

/** Whether the page may be left now: true unless a guard is set and the user declines */
function guardAllows(leave: () => void): boolean {
  return !guard || guard(leave);
}

/**
 * Asks `confirmLeave` before in-app navigation (links, `navigate`) and Back/Forward leave the
 * current page; it returns false to stay. It's given `leave`, which goes where the user was going
 * without asking again, for when it asks in a dialog of its own and the user then decides to leave.
 * Returns a function that removes the guard. (Reloading and closing the tab are for `beforeunload`.)
 */
export function guardNavigation(confirmLeave: (leave: () => void) => boolean): () => void {
  guard = confirmLeave;
  return () => {
    if (guard === confirmLeave) guard = null;
  };
}

/** Closes something open over the page */
type Overlay = { close: () => void };
/** What's open over the page, the topmost last */
const overlays: Overlay[] = [];
/** While the router itself is going back through the history: what to do once it has. Null otherwise. */
let afterTraverse: (() => void)[] | null = null;
/** Whether that's past other pages (`rewind`), which mustn't show */
let rewinding = false;

/** Goes back `steps` entries of the current page, then runs what's in `afterTraverse`. */
function traverseBack(steps: number, then: (() => void)[]) {
  const waiting = then;
  afterTraverse = waiting;
  history.go(-steps);
  // a browser that ignores it mustn't leave links dead
  setTimeout(() => afterTraverse === waiting && finishTraverse(), TRAVERSE_TIMEOUT_MS);
}

function finishTraverse() {
  const waiting = afterTraverse ?? [];
  afterTraverse = null;
  rewinding = false;
  waiting.forEach((action) => action());
  matchOverlays();
}

/** Runs `action` with the history at the page's own entry, first leaving the entries of anything open over it. */
function atPage(action: () => void) {
  overlays.length = 0;
  if (afterTraverse) afterTraverse.push(() => atPage(action));
  else if (current.overlays > 0) {
    const steps = current.overlays;
    traverseBack(steps, [
      () => {
        current.overlays = 0;
        action();
      },
    ]);
  } else action();
}

/** Makes the history have an entry for each open overlay, and none for closed ones. */
function matchOverlays() {
  if (afterTraverse) return;
  if (overlays.length < current.overlays) {
    traverseBack(current.overlays - overlays.length, []);
    return;
  }
  while (current.overlays < overlays.length) {
    current.overlays++;
    history.pushState(entryState(), '', location.href);
  }
}

/**
 * While `open`, Back calls `close` instead of leaving the page. For what covers the page, such as a dialog or a menu;
 * closing it any other way leaves no history entry behind. `isUnderneath` is for what everything else open is over.
 */
export function useBackToClose(open: boolean, close: () => void, isUnderneath = false) {
  const closeRef = useRef(close);
  closeRef.current = close;
  // a layout effect, so one dialog closing as another opens is seen as one change
  useLayoutEffect(() => {
    if (!open) return;
    const overlay: Overlay = { close: () => closeRef.current() };
    if (isUnderneath) overlays.unshift(overlay);
    else overlays.push(overlay);
    queueMicrotask(matchOverlays);
    return () => {
      const index = overlays.indexOf(overlay);
      if (index < 0) return; // closed by Back, or the page was left
      overlays.splice(index, 1);
      queueMicrotask(matchOverlays);
    };
  }, [open]);
}

/**
 * While `active`, Back calls `ask` on a page that has none of the app's own behind it. Back would leave the site there, or
 * close a tab that another app opened, which the navigation guard never hears of and phones don't warn about.
 */
export function useAskBeforeBackLeavesSite(active: boolean, ask: () => void) {
  useBackToClose(active && !canGoBack(), ask, true);
}

// Registered before any useLocation listener, so a declined Back is undone before pages see it.
window.addEventListener('popstate', (event) => {
  const state = readState();
  if (rewinding && afterTraverse) {
    event.stopImmediatePropagation();
    finishTraverse();
    return;
  }
  if (state?.id === current.id) {
    // between the page and what's open over it: the page itself hasn't changed
    event.stopImmediatePropagation();
    current.overlays = state.overlays;
    if (location.href !== current.href) history.replaceState(state, '', current.href);
    if (afterTraverse) finishTraverse();
    else if (state.overlays > overlays.length) matchOverlays(); // Forward to something that was closed
    else for (const overlay of overlays.splice(state.overlays).reverse()) overlay.close();
    return;
  }
  afterTraverse = null;
  const allowed =
    leavingPast ||
    guardAllows(() =>
      atPage(() => {
        leavingPast = true;
        history.back();
      }),
    );
  leavingPast = false;
  if (!allowed) {
    current.overlays = 0;
    history.pushState(entryState(), '', current.href);
    queueMicrotask(matchOverlays);
    return;
  }
  keepEntry();
  overlays.length = 0;
  const { depth } = current;
  current = { ...(state ?? { id: newId(), overlays: 0, depth: current.depth + 1, section: current.section }), href: location.href };
  sections.returned({ id: current.id, url: shownUrl() }, current.section);
  if (!state) {
    // a #hash typed in the address bar, which the browser scrolls to
    history.replaceState(entryState(), '', location.href);
    shownId = current.id;
    return;
  }
  traversed = true;
  restoreScroll(store.scrollOf(current.id) ?? 0);
  // iOS's edge swipe, for one, already showed the page sliding in
  if (animatesPages() && !event.hasUAVisualTransition) {
    // pages hear of it once the old one's picture is taken
    event.stopImmediatePropagation();
    changePage(current.depth < depth ? 'back' : 'forward', () => window.dispatchEvent(new Event('locationchange')));
  }
  matchOverlays(); // reached the entry of something that was open over the page when it was left
});

/** Whether the current page was reached with Back or Forward, rather than a link. */
export const cameBack = () => traversed;

/** Saves what components keep with the entry on screen (`useEntryState`) */
const keepers = new Set<(id: string) => void>();

/** Remembers the page on screen, before leaving it. */
function keepEntry() {
  // going back twice at once leaves an entry whose page was never shown
  if (shownId !== current.id) return;
  store.setScroll(current.id, restoring ?? window.scrollY);
  keepers.forEach((keep) => keep(current.id));
}

/**
 * `useState` whose value is kept with the history entry, so coming back to the page shows it at once. Opening the page
 * anew starts from `initial`. `key` tells the page's values apart and mustn't change while the component is mounted.
 */
export function useEntryState<T>(key: string, initial: T | (() => T)): [T, Dispatch<StateUpdater<T>>] {
  const [value, setValue] = useState<T>(() => {
    const kept = store.dataOf(current.id, key) as T | undefined;
    if (kept !== undefined) return kept;
    return typeof initial === 'function' ? (initial as () => T)() : initial;
  });
  const latest = useRef(value);
  latest.current = value;
  useLayoutEffect(() => {
    const keep = (id: string) => store.setData(id, key, latest.current);
    keepers.add(keep);
    return () => void keepers.delete(keep);
  }, [key]);
  return [value, setValue];
}

/** Where the page is being scrolled back to, in CSS px, until it has loaded enough to get there; null otherwise */
let restoring: number | null = null;
let restoreUntil = 0;
let restoreFrame = 0;

function restoreScroll(y: number) {
  stopRestoring();
  restoring = y;
  restoreUntil = performance.now() + RESTORE_SCROLL_MS;
}

function stopRestoring() {
  restoring = null;
  cancelAnimationFrame(restoreFrame);
}

function stepRestore() {
  if (restoring === null) return;
  window.scrollTo({ top: restoring, behavior: 'instant' });
  if (Math.abs(window.scrollY - restoring) <= 1 || performance.now() > restoreUntil) stopRestoring();
  else restoreFrame = requestAnimationFrame(stepRestore);
}

// scrolling or tapping while the page still loads says where they want to be
for (const type of ['wheel', 'touchstart', 'pointerdown', 'keydown']) window.addEventListener(type, stopRestoring, { passive: true });

/** Called by the app once the page for the current URL has rendered: scrolls it back to where it was. */
function pageShown() {
  shownId = current.id;
  cancelAnimationFrame(restoreFrame);
  stepRestore();
  pageRendered();
}

/** Re-renders when the URL changes. For the app's root, which this scrolls to where the page was left on Back. */
export function useShownLocation(): URL {
  const url = useLocation();
  useLayoutEffect(pageShown, [url]);
  return url;
}

// after a reload
if (!location.hash) restoreScroll(store.scrollOf(current.id) ?? 0);
matchOverlays();

/** Re-renders when the URL changes. */
export function useLocation(): URL {
  const [url, setUrl] = useState(() => new URL(location.href));
  useEffect(() => {
    const update = () => setUrl(new URL(location.href));
    window.addEventListener('popstate', update);
    window.addEventListener('locationchange', update);
    return () => {
      window.removeEventListener('popstate', update);
      window.removeEventListener('locationchange', update);
    };
  }, []);
  return url;
}

/** Scrolls to the element a `#hash` names, by `id` or (as in the privacy policy) `<a name>`. */
export function scrollToAnchor(hash: string) {
  const name = decodeURIComponent(hash.replace(/^#/, ''));
  if (!name) return;
  (document.getElementById(name) ?? document.getElementsByName(name)[0])?.scrollIntoView();
}

/** Turns plain clicks on same-origin links into in-app navigation; one with `data-replace` replaces the current page. */
export function interceptLinks() {
  document.addEventListener('click', (event) => {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    const link = (event.target as Element | null)?.closest?.('a');
    if (!link || link.target || link.hasAttribute('download') || link.origin !== location.origin) return;
    event.preventDefault();
    // in-page anchors scroll without re-rendering or jumping to the top
    if (link.hash && link.pathname === location.pathname && link.search === location.search) {
      const { hash } = link;
      atPage(() => {
        keepEntry();
        current = { id: newId(), overlays: 0, depth: current.depth + 1, section: current.section, href: link.href };
        sections.opened({ id: current.id, url: link.pathname + link.search + hash }, false);
        shownId = current.id;
        history.pushState(entryState(), '', hash);
        scrollToAnchor(hash);
      });
      return;
    }
    if (link.href === location.href) return;
    const url = link.pathname + link.search + link.hash;
    if (link.dataset.replace === undefined) navigate(url, false, moveOf(link));
    else replacePage(url, moveOf(link));
  });
}
