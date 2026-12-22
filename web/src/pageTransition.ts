/** Animated page changes, with the View Transitions API where the browser has it (style.css: "Page transitions"). */

/**
 * How a page change moves: into a page or back out of it, sideways between the songs of a playlist, or only fading
 * between pages side by side in the navigation.
 */
const PAGE_MOVES = ['forward', 'back', 'next', 'previous', 'fade'] as const;
export type PageMove = (typeof PAGE_MOVES)[number];

/** The longest the old page stays up waiting for the new one to render, in ms */
const RENDER_TIMEOUT_MS = 300;

/** The longest it also waits for the next song of a playlist, in ms: most are saved on the device, and show almost at once */
const SONG_TIMEOUT_MS = 150;

let latest: ViewTransition | null = null;
/** Called once the new page has rendered */
let onRendered: (() => void) | null = null;

/** Whether page changes are animated: the browser can, and the user hasn't asked for less motion. */
export function animatesPages(): boolean {
  return typeof document.startViewTransition === 'function' && document.visibilityState === 'visible' && !matchMedia('(prefers-reduced-motion: reduce)').matches;
}

/**
 * Runs `update`, which changes the page, animated as `move` where possible. `update` runs a moment later then, once the
 * browser has a picture of the old page, and `pageRendered` has to be called when the new one is there.
 */
export function changePage(move: PageMove, update: () => void) {
  if (!animatesPages()) {
    update();
    return;
  }
  const { dataset } = document.documentElement;
  // before the old page's picture is taken, since the stylesheet uses it to keep the bars out of it
  dataset.pageMove = move;
  const transition = document.startViewTransition(async () => {
    const rendered = new Promise<void>((resolve) => {
      onRendered = resolve;
      setTimeout(resolve, RENDER_TIMEOUT_MS);
    });
    update();
    await rendered;
    // with only its placeholder, the bars would leave with the old song and come back a moment later
    if (move === 'next' || move === 'previous') await loaded(SONG_TIMEOUT_MS);
  });
  latest = transition;
  const done = () => {
    if (latest !== transition) return; // another page change is already under way
    latest = null;
    delete dataset.pageMove;
  };
  transition.finished.then(done, done);
  // one that another page change cuts short rejects this, though the page did change
  transition.ready.catch(() => {});
}

/** Waits until the page shows more than a placeholder (`Loading`), or `timeout` ms. */
async function loaded(timeout: number) {
  const until = performance.now() + timeout;
  while (document.querySelector('main .loading') && performance.now() < until) await new Promise((resolve) => setTimeout(resolve, 10));
}

/** Tells the transition under way, if any, that the new page is there. */
export function pageRendered() {
  onRendered?.();
  onRendered = null;
}

/** The move a link asks for, itself or for everything in its navigation: `data-move`, or its place in a playlist (`rel`). */
export function moveOf(link: HTMLAnchorElement): PageMove {
  if (link.rel === 'next') return 'next';
  if (link.rel === 'prev') return 'previous';
  const move = link.closest<HTMLElement>('[data-move]')?.dataset.move;
  return PAGE_MOVES.find((m) => m === move) ?? 'forward';
}
