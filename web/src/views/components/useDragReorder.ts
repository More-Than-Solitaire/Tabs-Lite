import type { RefObject } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { dropIndex, shiftFor } from '../../model/reorder';

/** Where the page scrolls by itself while an item is dragged near the top or bottom of the window. */
const EDGE = 64;

interface Session {
  from: number;
  to: number;
  /** The pointer's page Y when the drag started, and its latest window Y. */
  startPageY: number;
  clientY: number;
  middles: number[];
  height: number;
  frame: number;
}

export interface DragState {
  from: number;
  to: number;
  offset: number;
  height: number;
}

/**
 * Drag-and-drop reordering for the direct children of `listRef`, started from a handle in each item.
 * Pointer events cover mouse, touch and pen; the handle's up and down arrow keys move an item one
 * slot. `onMove(from, to)` is called once, when the item is dropped.
 */
export function useDragReorder(listRef: RefObject<HTMLElement | null>, count: number, onMove: (from: number, to: number) => void) {
  const [drag, setDrag] = useState<DragState | null>(null);
  const [announcement, setAnnouncement] = useState('');
  const session = useRef<Session | null>(null);
  const focusAfterMove = useRef<number | null>(null);

  const update = () => {
    const s = session.current;
    if (!s) return;
    const offset = s.clientY + window.scrollY - s.startPageY;
    s.to = dropIndex(s.middles, s.from, s.middles[s.from] + offset);
    setDrag({ from: s.from, to: s.to, offset, height: s.height });
  };

  const autoScroll = () => {
    const s = session.current;
    if (!s) return;
    const y = s.clientY;
    const speed = y < EDGE ? -(EDGE - y) / 4 : y > window.innerHeight - EDGE ? (y - window.innerHeight + EDGE) / 4 : 0;
    if (speed) {
      window.scrollBy(0, Math.round(speed));
      update();
    }
    s.frame = requestAnimationFrame(autoScroll);
  };

  const finish = (commit: boolean) => {
    const s = session.current;
    if (!s) return;
    session.current = null;
    cancelAnimationFrame(s.frame);
    setDrag(null);
    if (commit && s.to !== s.from) {
      onMove(s.from, s.to);
      setAnnouncement(`Moved to position ${s.to + 1} of ${count}`);
    }
  };

  useEffect(() => () => finish(false), []);

  // After a keyboard move the item's DOM node moves too, which can drop focus; put it back.
  useLayoutEffect(() => {
    const index = focusAfterMove.current;
    if (index === null) return;
    focusAfterMove.current = null;
    listRef.current?.children[index]?.querySelector<HTMLElement>('[data-drag-handle]')?.focus();
  });

  const handleProps = (index: number) => ({
    'data-drag-handle': '',
    onPointerDown(e: PointerEvent) {
      if (e.button !== 0 || session.current || !listRef.current) return;
      e.preventDefault();
      const items = Array.from(listRef.current.children);
      const rects = items.map((el) => el.getBoundingClientRect());
      try {
        (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
      } catch {
        // The pointer is already gone; the drag ends at the next pointerup or pointercancel.
      }
      session.current = {
        from: index,
        to: index,
        startPageY: e.clientY + window.scrollY,
        clientY: e.clientY,
        middles: rects.map((r) => r.top + window.scrollY + r.height / 2),
        height: rects[index].height,
        frame: requestAnimationFrame(autoScroll),
      };
      setDrag({ from: index, to: index, offset: 0, height: rects[index].height });
    },
    onPointerMove(e: PointerEvent) {
      if (!session.current) return;
      session.current.clientY = e.clientY;
      update();
    },
    onPointerUp: () => finish(true),
    onPointerCancel: () => finish(false),
    onLostPointerCapture: () => finish(false),
    onKeyDown(e: KeyboardEvent) {
      const to = e.key === 'ArrowUp' ? index - 1 : e.key === 'ArrowDown' ? index + 1 : e.key === 'Home' ? 0 : e.key === 'End' ? count - 1 : null;
      if (to === null || session.current) return;
      e.preventDefault();
      if (to < 0 || to >= count || to === index) return;
      focusAfterMove.current = to;
      onMove(index, to);
      setAnnouncement(`Moved to position ${to + 1} of ${count}`);
    },
  });

  /** Inline style for item `i`: the dragged item follows the pointer and the others make room. */
  const itemStyle = (i: number) => {
    if (!drag) return undefined;
    const y = i === drag.from ? drag.offset : shiftFor(i, drag.from, drag.to) * drag.height;
    return y ? { transform: `translateY(${y}px)` } : undefined;
  };

  return { drag, handleProps, itemStyle, announcement };
}
