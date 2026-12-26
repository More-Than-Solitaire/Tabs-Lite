import type { RefObject } from 'preact';
import { useEffect, useRef, useState } from 'preact/hooks';
import { cameBack } from '../../router';

/** What pages add to their title, which would only be noise when it's read out */
export const TITLE_SUFFIX = / · Tabs Lite$/;

/**
 * Tells keyboard and screen reader users about in-app navigation, as loading a page would: moves focus to `main` when
 * `path` changes, and returns the new page's title to announce (empty until the first navigation).
 */
export function usePageChange(path: string, main: RefObject<HTMLElement | null>): string {
  const [announcement, setAnnouncement] = useState('');
  const navigated = useRef(false);
  const shownPath = useRef(path);

  useEffect(() => {
    if (shownPath.current === path) return;
    shownPath.current = path;
    navigated.current = true;
    const focused = document.activeElement;
    // the page may have focused a field of its own, such as search
    if (focused && focused !== main.current && (main.current?.contains(focused) || focused.closest('dialog'))) return;
    // coming back is to see what was there, not to type; otherwise, browsers only follow `autofocus` while nothing has focus yet, so after a click on a link it's done here
    const field = cameBack() ? null : main.current?.querySelector<HTMLElement>('[autofocus]');
    (field ?? main.current)?.focus({ preventScroll: true });
  }, [path]);

  useEffect(() => {
    // pages set their title once they've loaded, which can be well after the path changes
    const observer = new MutationObserver(() => {
      if (navigated.current) setAnnouncement(document.title.replace(TITLE_SUFFIX, ''));
    });
    observer.observe(document.head, { childList: true, subtree: true, characterData: true });
    return () => observer.disconnect();
  }, []);

  return announcement;
}
