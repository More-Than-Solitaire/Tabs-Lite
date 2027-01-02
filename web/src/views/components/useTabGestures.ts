import type { RefObject } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { dragCloses } from '../../model/sheetDrag';
import { canSwipeFrom, chordTapped, swipeOffset, touchIntent } from '../../model/tabGestures';

/** What a tap on them does is their own */
const CONTROLS = 'button, a, input, textarea, select, label, summary, dialog, .chord-strip, .tappable, [data-bar]';
/** How long the tab takes to go back after a swipe that went nowhere, in ms */
const RETURN_MS = 200;
/** When a tab still there after a swipe moved on goes back in place, in ms: the playlist has the same tab twice in a row */
const SAME_TAB_MS = 500;
/** How long a finger can rest and still be tapping a chord beside it, in ms: after that it was holding the song still, or selecting */
const TAP_MS = 500;
/** How much the page has to be zoomed for the browser to keep its own gestures, to zoom out and look around */
const ZOOMED = 1.01;

interface TabGestures {
  /** A tap on the tab that isn't on or just beside a chord, or on a link or a control */
  onTap: (event: MouseEvent) => void;
  /** Two fingers went down, `y` px from the top of the screen between them, on `target` */
  onPinchStart: (target: Element, y: number) => void;
  /** They're now `ratio` times as far apart as when they went down */
  onPinch: (ratio: number) => void;
  onPinchEnd: () => void;
  /** Whether there's a song to swipe to on each side, or null outside a playlist */
  songs: { next: boolean; previous: boolean } | null;
  onSwipe: (to: 'next' | 'previous') => void;
}

/**
 * Taps, pinches and swipes on the tab in `article`; a finger's tap just beside a chord opens it. The stylesheet's `touch-action` on `.tab-content` is what keeps the
 * browser from scrolling or zooming with them, so scrolling never waits for this. `layout` changes with the element.
 */
export function useTabGestures(article: RefObject<HTMLElement | null>, layout: unknown, gestures: TabGestures) {
  const latest = useRef(gestures);
  latest.current = gestures;
  const swipes = gestures.songs !== null;
  useEffect(() => {
    if (article.current) article.current.dataset.gestures = swipes ? 'swipe' : 'pinch';
  }, [layout, swipes]);

  useEffect(() => {
    const el = article.current;
    if (!el) return;
    let pinchFrom = 0; // px between the fingers as they went down; 0 while not pinching
    let swipe: { x: number; y: number; content: HTMLElement; started: boolean } | null = null;
    let distance = 0;
    let speed = 0;
    let movedAt = 0;
    /** Whether the tap under way began by clearing a selection */
    let ignoreTap = false;
    /** When a finger, which is less exact than a mouse, went down for it; null for a mouse */
    let fingerDownAt: number | null = null;

    const contentOf = (touch: Touch) => (touch.target as Element).closest?.<HTMLElement>('.song-columns') ?? null;
    const apart = ([a, b]: TouchList) => Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY);
    const zoomed = () => (window.visualViewport?.scale ?? 1) > ZOOMED;
    const selecting = () => getSelection()?.isCollapsed === false;
    const songTo = (dx: number) => (dx < 0 ? 'next' : 'previous');

    const putBack = () => {
      const content = swipe?.started ? swipe.content : null;
      swipe = null;
      if (!content) return;
      content.style.transition = `translate ${RETURN_MS}ms ease-out`;
      content.style.translate = '';
      setTimeout(() => (content.style.transition = ''), RETURN_MS);
    };

    const onStart = (event: TouchEvent) => {
      const { touches } = event;
      const content = contentOf(touches[0]);
      putBack();
      pinchFrom = 0;
      if (!content || zoomed()) return;
      if (touches.length === 2 && contentOf(touches[1])) {
        pinchFrom = Math.max(1, apart(touches));
        latest.current.onPinchStart(touches[0].target as Element, (touches[0].clientY + touches[1].clientY) / 2);
      } else if (touches.length === 1 && latest.current.songs && !selecting() && canSwipeFrom(touches[0].clientX, window.innerWidth)) {
        swipe = { x: touches[0].clientX, y: touches[0].clientY, content, started: false };
        distance = speed = 0;
      }
    };
    const onMove = (event: TouchEvent) => {
      if (pinchFrom && event.touches.length === 2) {
        latest.current.onPinch(apart(event.touches) / pinchFrom);
        return;
      }
      const songs = latest.current.songs;
      if (!swipe || !songs) return;
      const dx = event.touches[0].clientX - swipe.x;
      if (!swipe.started) {
        const intent = touchIntent(dx, event.touches[0].clientY - swipe.y);
        // a long press selects text, which the finger then drags over
        if (intent === 'scroll' || selecting()) swipe = null;
        if (intent !== 'swipe' || !swipe) return;
        swipe.started = true;
        movedAt = event.timeStamp;
      }
      speed = (dx - distance) / Math.max(1, event.timeStamp - movedAt);
      distance = dx;
      movedAt = event.timeStamp;
      swipe.content.style.translate = `${swipeOffset(dx, songs[songTo(dx)])}px`;
    };
    const onEnd = (event: TouchEvent) => {
      if (pinchFrom) latest.current.onPinchEnd();
      pinchFrom = 0;
      if (!swipe?.started) {
        swipe = null;
        return;
      }
      // a finger that rested before letting go didn't flick it
      if (event.timeStamp - movedAt > 100) speed = 0;
      const to = songTo(distance);
      const goes = event.type === 'touchend' && latest.current.songs?.[to] && dragCloses(Math.abs(distance), speed * Math.sign(distance), window.innerWidth);
      if (!goes) {
        putBack();
        return;
      }
      // it stays where it was let go, for the page transition to carry on from
      const { content } = swipe;
      swipe = null;
      setTimeout(() => (content.style.translate = ''), SAME_TAB_MS);
      latest.current.onSwipe(to);
    };

    const onPointerDown = (event: PointerEvent) => {
      ignoreTap = selecting();
      fingerDownAt = event.pointerType === 'touch' ? event.timeStamp : null;
    };
    const onClick = (event: MouseEvent) => {
      if (ignoreTap || (event.target as Element).closest(CONTROLS)) return;
      // found here rather than with bigger buttons, which would cover the words around them: those can be held to select them
      const chords = fingerDownAt !== null && event.timeStamp - fingerDownAt < TAP_MS ? [...el.querySelectorAll<HTMLElement>('.tab-content .chord')] : [];
      const chord = chords[chordTapped(event.clientX, event.clientY, chords.map((c) => c.getBoundingClientRect()))];
      if (chord) chord.click();
      else latest.current.onTap(event);
    };
    // zoomed in, the browser's own gestures come back
    const onZoom = () => el.toggleAttribute('data-zoomed', zoomed());

    onZoom();
    el.addEventListener('touchstart', onStart, { passive: true });
    el.addEventListener('touchmove', onMove, { passive: true });
    el.addEventListener('touchend', onEnd);
    el.addEventListener('touchcancel', onEnd);
    el.addEventListener('pointerdown', onPointerDown);
    el.addEventListener('click', onClick);
    window.visualViewport?.addEventListener('resize', onZoom);
    return () => {
      el.removeEventListener('touchstart', onStart);
      el.removeEventListener('touchmove', onMove);
      el.removeEventListener('touchend', onEnd);
      el.removeEventListener('touchcancel', onEnd);
      el.removeEventListener('pointerdown', onPointerDown);
      el.removeEventListener('click', onClick);
      window.visualViewport?.removeEventListener('resize', onZoom);
    };
  }, [layout]);
}
