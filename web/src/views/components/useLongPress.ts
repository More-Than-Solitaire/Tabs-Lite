import { useEffect, useRef } from 'preact/hooks';

/** How long something has to be pressed before it's held, in milliseconds */
export const HOLD_MS = 500;
/** How far a finger may wander while pressing something before it's scrolling rather than holding it, in pixels */
export const HOLD_SLOP_PX = 10;
/** How long the phone vibrates once something is held, in milliseconds */
export const HOLD_VIBRATION_MS = 20;
/** How long after a held press is let go a click or menu can still come from it, in milliseconds */
const LATE_CLICK_MS = 400;

/**
 * Ignores the click that letting go of a held press makes. Anywhere on the page, since it goes to what's under the finger by
 * then: a dialog the press opened would take it as a click outside it, and close.
 */
function ignoreReleaseClick() {
  const stop = () => {
    window.removeEventListener('click', onClick, true);
    window.removeEventListener('pointerdown', stop, true);
    window.removeEventListener('pointerup', onRelease, true);
    window.removeEventListener('pointercancel', onRelease, true);
  };
  const onClick = (e: MouseEvent) => {
    stop();
    e.preventDefault();
    e.stopImmediatePropagation();
  };
  const onRelease = () => void setTimeout(stop, LATE_CLICK_MS);
  window.addEventListener('click', onClick, true);
  window.addEventListener('pointerdown', stop, true);
  window.addEventListener('pointerup', onRelease, true);
  window.addEventListener('pointercancel', onRelease, true);
}

/** The press under way */
interface Press {
  /** Where it started, in window px */
  x: number;
  y: number;
  /** Whether it has been held long enough, and `hold` was called */
  held: boolean;
  /** Does what holding does */
  hold: () => void;
}

/**
 * Returns a function that makes the props for an element where a long press calls `action`, and the click that ends the
 * press does nothing. The keyboard's menu key calls it too; a mouse's right button keeps the browser's menu.
 */
export function useLongPress() {
  const press = useRef<Press | null>(null);
  /** Whether a finger or button is down, even once it has moved too far to hold */
  const down = useRef(false);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);

  const cancel = () => {
    clearTimeout(timer.current);
    press.current = null;
  };
  useEffect(() => cancel, []);

  return (action: () => void) => ({
    onPointerDown(e: PointerEvent) {
      cancel();
      down.current = e.button === 0;
      // a second finger pinches, and a drag handle has taken the press for itself
      if (e.button !== 0 || !e.isPrimary || e.defaultPrevented) return;
      const started: Press = {
        x: e.clientX,
        y: e.clientY,
        held: false,
        hold: () => {
          clearTimeout(timer.current);
          started.held = true;
          ignoreReleaseClick();
          navigator.vibrate?.(HOLD_VIBRATION_MS);
          action();
        },
      };
      press.current = started;
      timer.current = setTimeout(started.hold, HOLD_MS);
    },
    onPointerMove(e: PointerEvent) {
      const p = press.current;
      if (p && !p.held && Math.hypot(e.clientX - p.x, e.clientY - p.y) > HOLD_SLOP_PX) cancel();
    },
    onPointerUp() {
      down.current = false;
      if (!press.current?.held) cancel();
      // kept for a moment, for a menu that comes as the finger lets go
      else timer.current = setTimeout(cancel, LATE_CLICK_MS);
    },
    onPointerLeave() {
      // a mouse can leave with its button down, and then it isn't seen to move or let go
      if (press.current && !press.current.held) cancel();
    },
    onPointerCancel() {
      down.current = false;
      cancel();
    },
    onContextMenu(e: MouseEvent) {
      const p = press.current;
      if (p || down.current) {
        // Android's own long press, which can come before this one's; Windows sends it as the finger lets go
        e.preventDefault();
        if (p && !p.held) p.hold();
      } else if (e.button !== 2) {
        e.preventDefault();
        action();
      }
    },
  });
}
