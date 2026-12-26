import type { RefObject } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { OPEN_PX, rowRelease } from '../../model/rowSwipe';
import { EDGE_PX, touchIntent } from '../../model/tabGestures';

/** How long a row takes to open or go back, in ms */
const SETTLE_MS = 200;

/**
 * Lets the rows of `list` be swiped to the left while `enabled`: a short swipe shows the row's `.swipe-remove` button, a
 * long one calls `onRemove` with the row's index. The stylesheet's `touch-action` leaves sideways swipes to this.
 */
export function useRowSwipe(list: RefObject<HTMLElement | null>, enabled: boolean, onRemove: (row: number) => void) {
  const latest = useRef(onRemove);
  latest.current = onRemove;
  useEffect(() => {
    const el = list.current;
    if (!el || !enabled) return;
    let open: HTMLElement | null = null;
    let swipe: { row: HTMLElement; x: number; y: number; from: number; started: boolean } | null = null;
    let distance = 0;
    let speed = 0;
    let movedAt = 0;
    /** Whether the touch under way only closed a row, so its tap doesn't also open a tab */
    let ignoreTap = false;

    const move = (row: HTMLElement, px: number, settle: boolean) => {
      row.classList.add('swiped');
      row.classList.toggle('settling', settle);
      row.style.setProperty('--swipe', `${px}px`);
    };
    const close = (row: HTMLElement) => {
      if (open === row) open = null;
      move(row, 0, true);
      setTimeout(() => {
        if (open !== row && swipe?.row !== row) row.classList.remove('swiped', 'settling');
      }, SETTLE_MS);
    };
    const rowOf = (target: EventTarget | null) => {
      const row = (target as Element | null)?.closest('li');
      return row?.parentElement === el ? row : null;
    };

    const onStart = (event: TouchEvent) => {
      const row = rowOf(event.target);
      const target = event.target as Element;
      ignoreTap = open !== null && !target.closest('.swipe-remove');
      if (open && open !== row) close(open);
      swipe = null;
      const { clientX: x, clientY: y } = event.touches[0];
      // the left edge is the system's Back gesture, and the handle moves the row up and down
      if (!row || event.touches.length > 1 || x < EDGE_PX || target.closest('.drag-handle')) return;
      swipe = { row, x, y, from: open === row ? OPEN_PX : 0, started: false };
      distance = swipe.from;
      speed = 0;
    };
    const onMove = (event: TouchEvent) => {
      if (!swipe) return;
      const dx = event.touches[0].clientX - swipe.x;
      if (!swipe.started) {
        const intent = touchIntent(dx, event.touches[0].clientY - swipe.y);
        if (intent === 'scroll' || (intent === 'swipe' && dx > 0 && !swipe.from)) {
          if (open) close(open);
          swipe = null;
        }
        if (intent !== 'swipe' || !swipe) return;
        swipe.started = true;
        movedAt = event.timeStamp;
      }
      const next = Math.max(0, swipe.from - dx);
      speed = (next - distance) / Math.max(1, event.timeStamp - movedAt);
      distance = next;
      movedAt = event.timeStamp;
      move(swipe.row, distance, false);
    };
    const onEnd = (event: TouchEvent) => {
      const ended = swipe;
      swipe = null;
      if (!ended) return;
      const { row } = ended;
      if (!ended.started) {
        if (ignoreTap && open) close(open);
        return;
      }
      // a finger that rested before letting go didn't flick it
      if (event.timeStamp - movedAt > 100) speed = 0;
      const release = event.type === 'touchend' ? rowRelease(distance, speed, row.offsetWidth) : 'close';
      if (release === 'open') {
        open = row;
        move(row, OPEN_PX, true);
        return;
      }
      // also when it's removed: it may first be asked about, and then stay
      close(row);
      if (release === 'remove') latest.current([...el.children].indexOf(row));
    };
    const onClick = (event: MouseEvent) => {
      if ((event.target as Element).closest('.swipe-remove')) {
        const row = rowOf(event.target)!;
        close(row);
        latest.current([...el.children].indexOf(row));
      } else if (ignoreTap) {
        event.preventDefault();
        event.stopPropagation();
      }
      ignoreTap = false;
    };
    el.addEventListener('touchstart', onStart, { passive: true });
    el.addEventListener('touchmove', onMove, { passive: true });
    el.addEventListener('touchend', onEnd);
    el.addEventListener('touchcancel', onEnd);
    el.addEventListener('click', onClick, true);
    return () => {
      if (open) close(open);
      el.removeEventListener('touchstart', onStart);
      el.removeEventListener('touchmove', onMove);
      el.removeEventListener('touchend', onEnd);
      el.removeEventListener('touchcancel', onEnd);
      el.removeEventListener('click', onClick, true);
    };
  }, [enabled]);
}
