import { useEffect, useRef, useState } from 'preact/hooks';

/** How long the bars stay after a tap or the last use of them, in ms */
const SHOWN_MS = 3_000;

/** Whether the tab's bars are hidden, and what shows them for a moment */
export interface FadingBars {
  hidden: boolean;
  /** Shows them, or keeps them there for longer */
  reveal: () => void;
  /** Shows or hides them, for a tap on the tab */
  toggle: () => void;
}

/** Hides the phone's bars while `fade` (it's autoscrolling), except for a moment after they're asked for or while the keyboard is in them. */
export function useFadingBars(fade: boolean): FadingBars {
  const [revealed, setRevealed] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const hide = () => {
    clearTimeout(timer.current);
    setRevealed(false);
  };
  const reveal = () => {
    if (!fade) return;
    setRevealed(true);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => {
      if (document.querySelector('[data-bar] :focus-visible')) reveal();
      else setRevealed(false);
    }, SHOWN_MS);
  };
  useEffect(() => hide, [fade]);
  const hidden = fade && !revealed;
  return { hidden, reveal, toggle: hidden ? reveal : hide };
}
