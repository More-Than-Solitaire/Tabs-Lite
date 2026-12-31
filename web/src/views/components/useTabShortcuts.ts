import { useEffect, useRef } from 'preact/hooks';
import { isApplePlatform, tabShortcut, TYPING_SELECTOR } from '../../model/shortcuts';
import { replacePage } from '../../router';
import { proFeatureInUse } from '../../account/proMetrics';

/** What each keyboard shortcut of the tab page does */
interface TabShortcutActions {
  textBigger: () => void;
  textSmaller: () => void;
  textReset: () => void;
  transposeUp: () => void;
  transposeDown: () => void;
  toggleAutoscroll: () => void;
  autoscrollFaster: () => void;
  autoscrollSlower: () => void;
  /** Where the next and previous songs of the playlist are, or null where the shortcut does nothing */
  nextSong: string | null;
  previousSong: string | null;
}

/** The tab page's keyboard shortcuts (see `tabShortcut`), except while typing or in a dialog. */
export function useTabShortcuts(actions: TabShortcutActions) {
  const actionsRef = useRef(actions);
  actionsRef.current = actions;
  useEffect(() => {
    const apple = isApplePlatform(navigator.platform);
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented) return;
      const target = event.target as HTMLElement | null;
      if (target?.closest(`${TYPING_SELECTOR}, dialog`)) return;
      const shortcut = tabShortcut(event, apple);
      if (!shortcut) return;
      const a = actionsRef.current;
      if (shortcut === 'nextSong' || shortcut === 'previousSong') {
        const url = shortcut === 'nextSong' ? a.nextSong : a.previousSong;
        if (!url) return; // left to the browser (⌘← is Back in some)
        event.preventDefault();
        proFeatureInUse('page_turner');
        replacePage(url, shortcut === 'nextSong' ? 'next' : 'previous');
        return;
      }
      event.preventDefault();
      // a held Ctrl+Enter repeats; toggling on every repeat would flicker autoscroll on and off
      if (shortcut === 'toggleAutoscroll' && event.repeat) return;
      a[shortcut]();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);
}
