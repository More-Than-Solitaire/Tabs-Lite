import type { RefObject } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { autoscrollStep, MAX_FRAME_MS } from '../../model/autoscroll';

/** Scrolls the window at `speed` (CSS px per second) while `active`, waiting at the end of the page as the app does; the tab in `article` is drawn up to a pixel further along, to move smoothly. */
export function useAutoscroll(active: boolean, speed: number, article: RefObject<HTMLElement | null>) {
  const speedRef = useRef(speed);
  speedRef.current = speed;
  useEffect(() => {
    const content = article.current?.querySelector<HTMLElement>('.tab-content');
    if (!active || !content) return;
    let frame = 0;
    let last = performance.now();
    let carry = 0;
    // a layer of its own, so moving it doesn't redraw the text every frame
    content.style.willChange = 'transform';

    const step = (now: number) => {
      frame = requestAnimationFrame(step);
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
      content.style.transform = '';
      content.style.willChange = '';
    };
  }, [active]);
}
