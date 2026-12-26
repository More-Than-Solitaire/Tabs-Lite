import type { RefObject } from 'preact';
import { useEffect, useRef } from 'preact/hooks';

/**
 * Keeps `--keyboard` on `element` at how much of the screen's bottom the on-screen keyboard covers, for what's there to
 * clear it: iOS doesn't resize the page. `--keyboard-height` is the keyboard's whole height, wherever the screen has
 * moved to over the page. `onChange` is called after each change of them.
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
      const height = viewport.scale > 1.01 ? 0 : Math.max(0, window.innerHeight - viewport.height);
      const covered = Math.max(0, height - viewport.offsetTop);
      if (shown === `${height} ${covered}`) return;
      shown = `${height} ${covered}`;
      element.current?.style.setProperty('--keyboard-height', `${Math.round(height)}px`);
      element.current?.style.setProperty('--keyboard', `${Math.round(covered)}px`);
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
