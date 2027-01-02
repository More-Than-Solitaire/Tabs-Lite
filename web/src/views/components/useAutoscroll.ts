import type { RefObject } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { autoscrollStep, HandScroll, MAX_FRAME_MS } from '../../model/autoscroll';

/** What's touched without scrolling the tab, over or beside it */
export const NOT_THE_TAB = '[data-bar], .tab-top, .tab-controls, .chord-rail-wrapper, dialog';

/** Scrolls the window at `speed` (CSS px per second) while `active`, waiting while the user scrolls by hand and at the end of the page as the app does; the tab in `article` is drawn up to a pixel further along, to move smoothly. */
export function useAutoscroll(active: boolean, speed: number, article: RefObject<HTMLElement | null>) {
  const speedRef = useRef(speed);
  speedRef.current = speed;
  useEffect(() => {
    const page = article.current;
    const content = page?.querySelector<HTMLElement>('.song-columns');
    if (!active || !page || !content) return;
    let frame = 0;
    let last = performance.now();
    let carry = 0;
    // a layer of its own, so moving it doesn't redraw the text every frame
    content.style.willChange = 'transform';

    const hand = new HandScroll();
    const onTouchEnd = (event: TouchEvent) => hand.touched(event.touches.length, performance.now());
    const onTouchStart = (event: TouchEvent) => {
      const target = event.target as HTMLElement;
      if (target.closest(NOT_THE_TAB)) return;
      hand.touched(event.touches.length, performance.now());
      // on what was touched, as it may leave the page before the finger does (a pinch draws tablature again)
      target.addEventListener('touchend', onTouchEnd);
      target.addEventListener('touchcancel', onTouchEnd);
    };
    const onScroll = () => hand.scrolled(performance.now());
    page.addEventListener('touchstart', onTouchStart, { passive: true });
    window.addEventListener('scroll', onScroll, { passive: true });

    const step = (now: number) => {
      frame = requestAnimationFrame(step);
      if (hand.isActive(performance.now())) {
        last = now;
        return;
      }
      if (window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 1) {
        // the offset would keep nudging a tab that can't scroll further
        last = now;
        carry = 0;
        content.style.transform = '';
        return;
      }
      const move = autoscrollStep(carry, Math.min(MAX_FRAME_MS, now - last), speedRef.current, window.devicePixelRatio);
      last = now;
      carry = move.carry;
      if (move.scroll > 0) window.scrollBy(0, move.scroll);
      content.style.transform = `translateY(${-move.offset}px)`;
    };
    frame = requestAnimationFrame(step);

    return () => {
      cancelAnimationFrame(frame);
      page.removeEventListener('touchstart', onTouchStart);
      window.removeEventListener('scroll', onScroll);
      content.style.transform = '';
      content.style.willChange = '';
    };
  }, [active]);
}
