import type { RefObject } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { dragCloses } from '../../model/sheetDrag';
import type { PhoneLayout } from '../../model/tabLayout';

/** How far a finger moves, in px, before it's clear which way it's going */
const SLOP = 8;
/** How long a sheet takes to leave the screen, in ms */
const LEAVE_MS = 150;

/** Closes the sheet `dialog` when it's swiped off the screen: down upright, to the right on a phone's side. Nothing while `layout` is null. */
export function useSheetDrag(dialog: RefObject<HTMLDialogElement | null>, layout: PhoneLayout | null) {
  const layoutRef = useRef(layout);
  layoutRef.current = layout;
  useEffect(() => {
    const el = dialog.current;
    if (!el) return;
    /** Whether the finger is on the page behind the sheet, which mustn't scroll */
    let outside = false;
    let start: { x: number; y: number } | null = null;
    let dragging = false;
    let distance = 0;
    let speed = 0;
    let movedAt = 0;

    const onStart = (event: TouchEvent) => {
      const target = event.target as Element;
      outside = target === el;
      // sliders, text and open menus are dragged for their own sake, and a tap on the backdrop closes it
      const own = target === el || target.closest('input[type="range"], textarea, select');
      start = layoutRef.current && event.touches.length === 1 && !own ? { x: event.touches[0].clientX, y: event.touches[0].clientY } : null;
      dragging = false;
      distance = speed = 0;
    };
    const onMove = (event: TouchEvent) => {
      if (outside && event.touches.length === 1 && event.cancelable) event.preventDefault();
      if (!start) return;
      const dx = event.touches[0].clientX - start.x;
      const dy = event.touches[0].clientY - start.y;
      const down = layoutRef.current === 'bar';
      const [along, across] = down ? [dy, dx] : [dx, dy];
      if (!dragging) {
        if (Math.max(Math.abs(dx), Math.abs(dy)) < SLOP) return;
        // chord shapes are swiped sideways themselves, even when they're at the first one
        const swipesShapes = !down && (event.target as Element).closest('.shape-pages');
        if (swipesShapes || along <= Math.abs(across) || !event.cancelable || canScrollBack(event.target as Element, el, down)) {
          start = null;
          return;
        }
        dragging = true;
        movedAt = event.timeStamp;
      }
      event.preventDefault(); // or the page scrolls behind it
      const next = Math.max(0, along);
      speed = (next - distance) / Math.max(1, event.timeStamp - movedAt);
      distance = next;
      movedAt = event.timeStamp;
      el.style.transition = 'none';
      el.style.transform = down ? `translateY(${distance}px)` : `translateX(${distance}px)`;
    };
    const onEnd = (event: TouchEvent) => {
      if (!dragging) return;
      start = null;
      dragging = false;
      const down = layoutRef.current === 'bar';
      // a finger that rested before letting go didn't flick it
      if (event.timeStamp - movedAt > 100) speed = 0;
      const closes = event.type === 'touchend' && dragCloses(distance, speed, down ? el.offsetHeight : el.offsetWidth);
      el.style.transition = `transform ${LEAVE_MS}ms ease-out`;
      el.style.transform = closes ? (down ? 'translateY(100%)' : 'translateX(100%)') : '';
      if (closes) setTimeout(() => el.close(), LEAVE_MS);
    };
    el.addEventListener('touchstart', onStart, { passive: true });
    el.addEventListener('touchmove', onMove, { passive: false });
    el.addEventListener('touchend', onEnd);
    el.addEventListener('touchcancel', onEnd);
    return () => {
      el.removeEventListener('touchstart', onStart);
      el.removeEventListener('touchmove', onMove);
      el.removeEventListener('touchend', onEnd);
      el.removeEventListener('touchcancel', onEnd);
    };
  }, []);
}

/** Whether anything from `target` up to `sheet` is scrolled, so the drag scrolls it back first. */
function canScrollBack(target: Element, sheet: Element, down: boolean): boolean {
  for (let el: Element | null = target; el; el = el === sheet ? null : el.parentElement) {
    if ((down ? el.scrollTop : el.scrollLeft) > 0) return true;
  }
  return false;
}
