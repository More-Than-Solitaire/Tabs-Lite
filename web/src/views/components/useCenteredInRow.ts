import type { RefObject } from 'preact';
import { useLayoutEffect } from 'preact/hooks';

/** Scrolls the row that `item` is in sideways to show it, when it's out of view, each time `inputs` change. */
export function useCenteredInRow(item: RefObject<HTMLElement | null>, inputs: readonly unknown[]) {
  useLayoutEffect(() => {
    const shown = item.current;
    const row = shown?.parentElement;
    // not scrollIntoView, which would also scroll the page, back up from where the user left it
    if (!shown || !row) return;
    const left = shown.offsetLeft - row.offsetLeft;
    if (left < row.scrollLeft || left + shown.offsetWidth > row.scrollLeft + row.clientWidth) {
      row.scrollLeft = left - (row.clientWidth - shown.offsetWidth) / 2;
    }
  }, inputs);
}
