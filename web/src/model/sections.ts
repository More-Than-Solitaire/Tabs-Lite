/**
 * What each section of the phone's navigation was left at, so switching between them, or opening the installed app
 * again, goes on from there. Kept free of the browser's history so it can be tested; router.ts applies it.
 */

/** The pages the phone's navigation links to, each the first page of its section */
const ROOTS = ['/', '/favorites', '/playlists', '/tuner'] as const;
export type Section = (typeof ROOTS)[number];

/** A page of a section: `id` is its history entry, which its scroll position and data are kept under */
export interface SectionPage {
  id: string;
  /** Path, query and hash */
  url: string;
}

/** The most pages remembered in a section: its first and the ones opened last. iOS limits how fast history entries are added. */
const MAX_PAGES = 8;

const pathOf = (url: string): string => url.replace(/[?#].*$/, '');

/** The section `path` belongs to wherever it was opened from, or null for one that stays in the section it was opened in (a tab, the settings). */
export function sectionOf(path: string): Section | null {
  if (path === '/' || /^\/(search|songs?|artists?)(\/|$)/.test(path)) return '/';
  if (/^\/favorites\/?$/.test(path)) return '/favorites';
  if (/^\/(playlists?|saved-search)(\/|$)/.test(path)) return '/playlists';
  return /^\/tuner\/?$/.test(path) ? '/tuner' : null;
}

/** `value` as a section, or null if it isn't one */
export const asSection = (value: unknown): Section | null => ROOTS.find((r) => r === value) ?? null;

const isRoot = (url: string, section: Section): boolean => pathOf(url).replace(/(.)\/$/, '$1') === section;

/** The pages open in each section, the one on screen (or last there) at the end. */
export class SectionStacks {
  private stacks = new Map<Section, SectionPage[]>();

  /** `section` is the one `page`, the first page shown, is in. */
  constructor(
    public current: Section,
    page: SectionPage,
  ) {
    this.stacks.set(current, [page]);
  }

  /** The section of a page about to open at `url`: its own, or else the current one */
  sectionFor(url: string): Section {
    return sectionOf(pathOf(url)) ?? this.current;
  }

  /** Notes that `page` opened, from a link or, with `replace`, in place of the page before it. */
  opened(page: SectionPage, replace: boolean) {
    const section = this.sectionFor(page.url);
    const stack = section === this.current && !isRoot(page.url, section) ? [...this.pages(section)] : [];
    if (replace) stack.pop();
    stack.push(page);
    if (stack.length > MAX_PAGES) stack.splice(1, stack.length - MAX_PAGES);
    this.stacks.set(section, stack);
    this.current = section;
  }

  /** Notes that Back or Forward reached `page`, of `section`. */
  returned(page: SectionPage, section: Section) {
    const stack = this.pages(section);
    const index = stack.findIndex((p) => p.id === page.id);
    this.stacks.set(section, index < 0 ? [page] : stack.slice(0, index + 1));
    this.current = section;
  }

  /** Notes that the page on screen now has another URL. */
  urlChanged(url: string) {
    const stack = this.pages(this.current);
    const last = stack[stack.length - 1];
    if (last) this.stacks.set(this.current, [...stack.slice(0, -1), { ...last, url }]);
  }

  /**
   * The pages to open for a tap on `section` in the navigation, the last one to be shown: what it was left at, or its first
   * page if it's the current section already. A page without an `id` hasn't been open.
   */
  pagesToOpen(section: Section): { id: string | null; url: string }[] {
    const stack = this.pages(section);
    // the pages before it may be missing, when it was opened from a link: Back should still go to the section's first page
    const pages = stack.length && isRoot(stack[0].url, section) ? stack : [{ id: null, url: section }, ...stack];
    return section === this.current ? pages.slice(0, 1) : pages;
  }

  /** Notes that `pages` were opened together as `section`. */
  switched(section: Section, pages: SectionPage[]) {
    this.stacks.set(section, pages);
    this.current = section;
  }

  /** The pages open in the current section */
  get open(): SectionPage[] {
    return this.pages(this.current);
  }

  private pages(section: Section): SectionPage[] {
    return this.stacks.get(section) ?? [];
  }
}

/** Where the installed app was when it was last on screen */
export interface LeftAt {
  /** Epoch ms */
  at: number;
  section: Section;
  /** The pages open in the section, by URL, the one on screen last */
  urls: string[];
  /** How far down it was scrolled, in CSS px */
  scroll: number;
}

/** How long after it was left the app opens where it was, in ms: a rehearsal, but not the day after */
export const REOPEN_FOR_MS = 4 * 60 * 60 * 1000;

/** The pages the app can open at again: not the editor, signing in or paying, which are in the middle of something */
const REOPENS = /^\/((favorites|playlists|tuner|search|songs|artists|settings)\/?|(tab|playlist|saved-search|song|artist)\/[^/]+\/?)?$/;
/** An invite works once, and its secret isn't to be kept */
const INVITE = /[?&]invite=/;

/** What to remember when the app is left with `pages` open in `section`: up to the last page it can open at, or null for none. */
export function leftAt(section: Section, pages: SectionPage[], scroll: number, at: number): LeftAt | null {
  const stop = pages.findIndex(({ url }) => !REOPENS.test(pathOf(url)) || INVITE.test(url));
  const kept = stop < 0 ? pages : pages.slice(0, stop);
  return kept.length ? { at, section, urls: kept.map((p) => p.url), scroll: stop < 0 ? scroll : 0 } : null;
}

/** Reads what `leftAt` stored (as JSON): null if it's too old at `now`, or isn't that. */
export function parseLeftAt(json: string | null, now: number): LeftAt | null {
  try {
    const { at, section, urls, scroll } = (JSON.parse(json ?? 'null') ?? {}) as Record<string, unknown>;
    const known = asSection(section);
    if (!known || typeof at !== 'number' || now - at > REOPEN_FOR_MS || now < at) return null;
    if (!Array.isArray(urls) || !urls.length || urls.length > MAX_PAGES) return null;
    if (!urls.every((u): u is string => typeof u === 'string' && REOPENS.test(pathOf(u)) && !INVITE.test(u))) return null;
    return { at, section: known, urls, scroll: typeof scroll === 'number' && scroll > 0 ? scroll : 0 };
  } catch {
    return null;
  }
}
