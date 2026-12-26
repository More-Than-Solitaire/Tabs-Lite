import type { RefObject } from 'preact';
import { useEffect, useRef } from 'preact/hooks';

/**
 * Keeps `--keyboard` on `element` at how much of the screen's bottom the on-screen keyboard covers, for what's there to
 * clear it: iOS doesn't resize the page. `onChange` is called after each change of it.
 */
export function useKeyboardInset(element: RefObject<HTMLElement | null>, onChange?: () => void) {
  const latest = useRef(onChange);
  latest.current = onChange;
  useEffect(() => {
    const viewport = window.visualViewport;
    if (!viewport) return;
    let shown = '';
    const update = () => {
      // zoomed in, the visible part is smaller without a keyboard
      const covered = viewport.scale > 1.01 ? 0 : Math.max(0, window.innerHeight - viewport.height - viewport.offsetTop);
      const inset = `${Math.round(covered)}px`;
      if (inset === shown) return;
      shown = inset;
      element.current?.style.setProperty('--keyboard', inset);
      latest.current?.();
    };
    update();
    viewport.addEventListener('resize', update);
    viewport.addEventListener('scroll', update);
    return () => {
      viewport.removeEventListener('resize', update);
      viewport.removeEventListener('scroll', update);
    };
  }, []);
}
