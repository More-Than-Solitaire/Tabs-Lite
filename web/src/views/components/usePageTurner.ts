import type { RefObject } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { pageTurnerAction } from '../../model/pageTurner';
import { TYPING_SELECTOR } from '../../model/shortcuts';
import { TAB_LINE_HEIGHT } from '../../model/tabLayout';
import type { Preferences } from '../../store/settings';
import { proFeatureInUse } from '../../account/proMetrics';

/** How much of the song shows in the columns after the first, in px, so that a page is what shows in all of them */
function laterColumnsHeight(article: HTMLElement | null): number {
  const columns = article?.querySelector<HTMLElement>('.song-columns');
  if (!columns) return 0;
  const style = getComputedStyle(columns);
  return (Number(style.getPropertyValue('--columns')) - 1) * (parseFloat(style.getPropertyValue('--stride')) || 0);
}

/** Keyboard and Bluetooth page-turner control, following the page turner setting. */
export function usePageTurner(mode: Preferences['pageTurnerMode'], fontSize: number, article: RefObject<HTMLElement | null>, toggleAutoscroll: () => void) {
  const toggleRef = useRef(toggleAutoscroll);
  toggleRef.current = toggleAutoscroll;
  /** Whether focus was last moved by a click or tap, which leaves it on a control nobody means to use with the keyboard */
  const focusByPointer = useRef(false);
  useEffect(() => {
    const onPointer = () => void (focusByPointer.current = true);
    const onTab = (event: KeyboardEvent) => {
      if (event.key === 'Tab') focusByPointer.current = false;
    };
    window.addEventListener('pointerdown', onPointer, true);
    window.addEventListener('keydown', onTab, true);
    return () => {
      window.removeEventListener('pointerdown', onPointer, true);
      window.removeEventListener('keydown', onTab, true);
    };
  }, []);
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey) return;
      const target = event.target as HTMLElement | null;
      if (target?.closest(`${TYPING_SELECTOR}, dialog`)) return;
      // the arrows, Space and Enter are a control's own when it was reached with the keyboard (or a screen reader)
      if (!focusByPointer.current && target?.closest('button, a, input')) return;
      // a line of lyrics with its chords above it
      const lineHeight = fontSize * TAB_LINE_HEIGHT * 2;
      // the bars and pinned chords cover part of the screen, so a page is what shows between them
      const covering = [...(article.current?.querySelectorAll<HTMLElement>('[data-covers]') ?? [])];
      const readable = window.innerHeight - covering.reduce((sum, bar) => sum + bar.offsetHeight, 0);
      const action = pageTurnerAction(event.key, event.repeat, mode, readable + laterColumnsHeight(article.current), lineHeight);
      if (!action) return;
      event.preventDefault();
      if (!event.repeat) proFeatureInUse('page_turner');
      if (action.kind === 'toggleAutoscroll') toggleRef.current();
      else if (action.by) window.scrollBy({ top: action.by, behavior: 'smooth' });
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [mode, fontSize]);
}
