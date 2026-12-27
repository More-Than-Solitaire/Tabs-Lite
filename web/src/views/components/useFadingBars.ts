import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';

/** How long the bars stay after a tap, scrolling by hand or the last use of them, in ms */
const SHOWN_MS = 3_000;

/** Whether the tab's bars are hidden, and what shows them for a moment */
export interface FadingBars {
  hidden: boolean;
  /** Shows them, or keeps them there for longer */
  reveal: () => void;
}

/** Hides the phone's bars while `fade` (it's autoscrolling), except for a moment at the start and after they're used, or while the keyboard is in them. */
export function useFadingBars(fade: boolean): FadingBars {
  const [revealed, setRevealed] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const reveal = () => {
    if (!fade) return;
    setRevealed(true);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => {
      if (document.querySelector('[data-bar] :focus-visible')) reveal();
      else setRevealed(false);
    }, SHOWN_MS);
  };
  // a layout effect, so they don't start to fade first
  useLayoutEffect(() => {
    reveal(); // the scroll speed is in them
    return () => {
      clearTimeout(timer.current);
      setRevealed(false);
    };
  }, [fade]);
  // scrolling by hand: autoscroll sends neither of these
  useEffect(() => {
    if (!fade) return;
    window.addEventListener('touchmove', reveal, { passive: true });
    window.addEventListener('wheel', reveal, { passive: true });
    return () => {
      window.removeEventListener('touchmove', reveal);
      window.removeEventListener('wheel', reveal);
    };
  }, [fade]);
  return { hidden: fade && !revealed, reveal };
}
