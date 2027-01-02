import type { ChordSequence } from '../../model/chordSequence';
import { easeMove, hiddenPlaces, lastChordAbove, MANUAL_SCROLL_SETTLE_MS, MIN_MOVE_PX, moveMs, readingChord, readingLine, type ChordPlace } from '../../model/followScroll';
import { NOT_THE_TAB } from './useAutoscroll';

/** How long after the wheel, a key or a click the page can still start to scroll because of it, in ms */
const INPUT_SCROLLS_MS = 1000;
/** How long the page has to stay the same before its chords are looked for again, in ms */
const LAYOUT_SETTLE_MS = 200;

/** What the scroller is told and tells */
interface FollowScrollerOptions {
  /** The tab page's element */
  article: HTMLElement;
  /** What sticks to the top of the screen, with the pinned chords if they're there */
  sticky: () => HTMLElement | null;
  /** The chords shown */
  sequence: () => ChordSequence;
  /** The user scrolled by hand, which left the chord at this index on the reading line */
  onPosition: (eventIndex: number) => void;
  /** The last chord wholly on the screen is now this one, or null if none is */
  onLastVisible: (eventIndex: number | null) => void;
}

/** The chords in `column` of the song, from top to bottom */
function placesIn(column: Element, sequence: ChordSequence): ChordPlace[] {
  const chords = [...column.querySelectorAll<HTMLElement>('[data-event]')];
  if (chords.length === 0) return hiddenPlaces(sequence, [...column.querySelectorAll('.tab-content > .block')].map((block) => block.getBoundingClientRect()));
  return chords.map((chord) => {
    const { top, bottom } = chord.getBoundingClientRect();
    return { index: Number(chord.dataset.event), top, bottom };
  });
}

/**
 * Scrolls the page to keep the chord being played on a reading line near the top, in the first column where the song has several,
 * until `stop`. It's all that scrolls while following, and waits while the user does by hand.
 */
export class FollowScroller {
  /** The chord to keep on the reading line, or null for none yet */
  private target: number | null = null;
  /** The move under way, or 0 */
  private frame = 0;
  /** Where the page was last seen or scrolled to, in px: anywhere else, something else scrolled it */
  private scrolledTo = window.scrollY;
  /** Fingers on the song */
  private fingers = 0;
  /** Whether the user is scrolling, or did a moment ago */
  private byHand = false;
  /** The line of the tab on the reading line before the user's scroll, or null if none was */
  private lineBefore: number | null = null;
  /** When the user last did something that can scroll the page */
  private lastInput = -Infinity;
  private settling: ReturnType<typeof setTimeout> | undefined;
  private layoutSettling: ReturnType<typeof setTimeout> | undefined;
  private lastVisibleTimer: ReturnType<typeof setTimeout> | undefined;
  /** Takes the listeners off */
  private readonly listening = new AbortController();
  private readonly observer = new ResizeObserver(() => this.onLayout());

  constructor(private readonly options: FollowScrollerOptions) {
    const { signal } = this.listening;
    const passive = { passive: true, signal };
    options.article.addEventListener('touchstart', this.onTouchStart, passive);
    for (const type of ['wheel', 'keydown', 'mousedown']) window.addEventListener(type, this.onInput, passive);
    window.addEventListener('scroll', this.onScroll, passive);
    window.addEventListener('resize', () => this.onLayout(), passive);
    const song = options.article.querySelector('.song-columns');
    if (song) this.observer.observe(song);
    this.reportLastVisible();
  }

  /** The chord on the reading line, or null if the song has none */
  readingChord(): number | null {
    return readingChord(this.places(), this.line());
  }

  /** Brings the chord at `eventIndex` to the reading line, once the user isn't scrolling */
  show(eventIndex: number): void {
    this.target = eventIndex;
    this.move();
  }

  /** Leaves the page to be scrolled by something else */
  stop(): void {
    this.listening.abort();
    this.observer.disconnect();
    cancelAnimationFrame(this.frame);
    for (const timer of [this.settling, this.layoutSettling, this.lastVisibleTimer]) clearTimeout(timer);
  }

  /** The chords in the first column, which is the one that's in the page where it's drawn */
  private places(): ChordPlace[] {
    const column = this.options.article.querySelector('.song-column:not(.copy)');
    return column ? placesIn(column, this.options.sequence()) : [];
  }

  /** The reading line, in px from the top of the screen */
  private line(): number {
    const sticky = this.options.sticky();
    // the bars alone come and go, and are well above the line
    const stuck = sticky?.closest<HTMLElement>('.tab-controls.pinned') ?? (sticky?.querySelector('.chord-strip') ? sticky : null);
    return readingLine(stuck ? stuck.offsetHeight + (parseFloat(getComputedStyle(stuck).top) || 0) : 0, window.innerHeight);
  }

  /** Scrolls to the target, unless it's near enough */
  private move(): void {
    cancelAnimationFrame(this.frame);
    if (this.target === null || this.fingers > 0 || this.byHand) return;
    const place = this.places().find(({ index }) => index === this.target);
    if (!place) return;
    const from = window.scrollY;
    const end = document.documentElement.scrollHeight - window.innerHeight;
    const distance = Math.min(end, Math.max(0, from + place.top - this.line())) - from;
    if (Math.abs(distance) <= MIN_MOVE_PX) return;
    const duration = moveMs(distance, window.innerHeight, place.top >= 0 && place.bottom <= window.innerHeight);
    let start: number | null = null;
    const step = (now: number) => {
      start ??= now;
      window.scrollTo({ top: from + distance * easeMove((now - start) / duration), behavior: 'instant' });
      // where it got to, which browsers round
      this.scrolledTo = window.scrollY;
      if (now - start < duration) this.frame = requestAnimationFrame(step);
    };
    this.frame = requestAnimationFrame(step);
  }

  /** The user is doing something that may scroll the page */
  private readonly onInput = (): void => {
    const now = performance.now();
    // not for every turn of the wheel
    if (!this.byHand && now - this.lastInput > INPUT_SCROLLS_MS) this.lineBefore = this.lineOf(this.readingChord());
    this.lastInput = now;
  };

  private readonly onTouchStart = (event: TouchEvent): void => {
    const touched = event.target as HTMLElement;
    if (touched.closest(NOT_THE_TAB)) return;
    if (!this.byHand) this.lineBefore = this.lineOf(this.readingChord());
    this.fingers = event.touches.length;
    cancelAnimationFrame(this.frame);
    // on what was touched, as it may leave the page before the finger does
    touched.addEventListener('touchend', this.onTouchEnd);
    touched.addEventListener('touchcancel', this.onTouchEnd);
  };

  private readonly onTouchEnd = (event: TouchEvent): void => {
    if (this.listening.signal.aborted) return;
    this.fingers = event.touches.length;
    if (this.fingers > 0) return;
    if (this.byHand) this.settle();
    else this.move();
  };

  private readonly onScroll = (): void => {
    this.lastVisibleTimer ??= setTimeout(() => {
      this.lastVisibleTimer = undefined;
      this.reportLastVisible();
    }, LAYOUT_SETTLE_MS);
    if (Math.abs(window.scrollY - this.scrolledTo) <= 1) return;
    this.scrolledTo = window.scrollY;
    if (this.fingers === 0 && !this.byHand && performance.now() - this.lastInput > INPUT_SCROLLS_MS) {
      // the browser moved it to fit a change of the page
      this.onLayout();
      return;
    }
    this.byHand = true;
    cancelAnimationFrame(this.frame);
    this.settle();
  };

  /** Follows again once the page has been still for a moment, from where the user left it if that's another line */
  private settle(): void {
    clearTimeout(this.settling);
    if (this.fingers > 0) return;
    this.settling = setTimeout(() => {
      this.byHand = false;
      const chord = this.readingChord();
      // also with the chord being played still in view, or the tab would scroll back to where they were
      if (chord !== null && this.lineOf(chord) !== this.lineBefore) {
        this.target = chord;
        this.options.onPosition(chord);
      }
      this.move();
    }, MANUAL_SCROLL_SETTLE_MS);
  }

  /** The song was laid out again (the text size, the screen turned), which moves its chords */
  private onLayout(): void {
    clearTimeout(this.layoutSettling);
    this.layoutSettling = setTimeout(() => {
      this.move();
      this.reportLastVisible();
    }, LAYOUT_SETTLE_MS);
  }

  /** The line of the tab the chord is on, or null for no chord */
  private lineOf(eventIndex: number | null): number | null {
    return eventIndex === null ? null : (this.options.sequence().events[eventIndex]?.line ?? null);
  }

  /** Tells which chord is the last on the screen, in whichever column it is */
  private reportLastVisible(): void {
    const columns = [...this.options.article.querySelectorAll('.song-column:not([hidden])')];
    this.options.onLastVisible(lastChordAbove(columns.flatMap((column) => placesIn(column, this.options.sequence())), window.innerHeight));
  }
}
