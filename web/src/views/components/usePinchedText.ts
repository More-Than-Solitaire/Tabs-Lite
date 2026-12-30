import type { RefObject } from 'preact';
import { useLayoutEffect, useRef } from 'preact/hooks';
import { pinchedSize } from '../../model/tabGestures';
import { TV_ZOOM_STEP } from '../../model/tvView';
import { MAX_FONT_SIZE, MIN_FONT_SIZE } from '../../store/settings';

/**
 * What pinching the tab does (`useTabGestures`): `onSize` with the new text size in px, keeping the music under the
 * fingers where it is, or while `onTvStep` is set, `onTvStep` with 1 or -1 for each step the TV's text grows or shrinks.
 */
export function usePinchedText(article: RefObject<HTMLElement | null>, fontSize: number, onSize: (size: number) => void, onTvStep: ((step: number) => void) | null) {
  const start = useRef({ size: fontSize, tvSteps: 0 });
  /** The block of the tab between the fingers, how far down it they are (0 to 1), and where that is on the screen */
  const anchor = useRef<{ block: Element; part: number; y: number } | null>(null);
  useLayoutEffect(() => {
    if (!anchor.current?.block.isConnected) return;
    const { block, part, y } = anchor.current;
    const rect = block.getBoundingClientRect();
    window.scrollBy({ top: rect.top + part * rect.height - y, behavior: 'instant' });
  }, [fontSize]);
  return {
    onPinchStart: (target: Element, y: number) => {
      start.current = { size: fontSize, tvSteps: 0 };
      const blocks = [...(article.current?.querySelectorAll('.tab-content > .block') ?? [])];
      const block = target.closest('.block') ?? blocks.find((b) => b.getBoundingClientRect().bottom > y);
      const rect = block?.getBoundingClientRect();
      anchor.current = block && rect?.height ? { block, part: (y - rect.top) / rect.height, y } : null;
    },
    onPinch: (ratio: number) => {
      if (onTvStep) {
        const steps = Math.round(Math.log(ratio) / Math.log(TV_ZOOM_STEP));
        const step = Math.sign(steps - start.current.tvSteps);
        start.current.tvSteps += step;
        if (step) onTvStep(step);
        return;
      }
      const size = pinchedSize(start.current.size, ratio, MIN_FONT_SIZE, MAX_FONT_SIZE);
      if (size !== fontSize) onSize(size);
    },
    onPinchEnd: () => void (anchor.current = null),
  };
}
