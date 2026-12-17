import { useEffect, useState } from 'preact/hooks';

/** Client-side navigation with the History API; Hosting rewrites every path to index.html. */
export function navigate(url: string, replace = false) {
  if (!guardAllows(() => go(url, replace))) return;
  go(url, replace);
}

function go(url: string, replace: boolean) {
  if (replace) history.replaceState(null, '', url);
  else history.pushState(null, '', url);
  window.dispatchEvent(new Event('locationchange'));
  if (!replace) window.scrollTo(0, 0);
}

let guard: ((leave: () => void) => boolean) | null = null;
/** Set while leaving after the guard first declined, so going Back again isn't questioned */
let leavingPast = false;
/** The URL of the page the user is on, to go back to when they decline to leave it with Back */
let settledHref = location.href;

/** Whether the page may be left now: true unless a guard is set and the user declines */
function guardAllows(leave: () => void): boolean {
  return !guard || guard(leave);
}

/**
 * Asks `confirmLeave` before in-app navigation (links, `navigate`) and Back/Forward leave the
 * current page; it returns false to stay. It's given `leave`, which goes where the user was going
 * without asking again, for when it asks in a dialog of its own and the user then decides to leave.
 * Returns a function that removes the guard. (Reloading and closing the tab are for `beforeunload`.)
 */
export function guardNavigation(confirmLeave: (leave: () => void) => boolean): () => void {
  guard = confirmLeave;
  return () => {
    if (guard === confirmLeave) guard = null;
  };
}

// Registered before any useLocation listener, so a declined Back is undone before pages see it.
window.addEventListener('popstate', () => {
  if (location.href === settledHref) return;
  const allowed =
    leavingPast ||
    guardAllows(() => {
      leavingPast = true;
      history.back();
    });
  leavingPast = false;
  if (allowed) settledHref = location.href;
  else history.pushState(null, '', settledHref);
});
window.addEventListener('locationchange', () => {
  settledHref = location.href;
});

/** Re-renders when the URL changes. */
export function useLocation(): URL {
  const [url, setUrl] = useState(() => new URL(location.href));
  useEffect(() => {
    const update = () => setUrl(new URL(location.href));
    window.addEventListener('popstate', update);
    window.addEventListener('locationchange', update);
    return () => {
      window.removeEventListener('popstate', update);
      window.removeEventListener('locationchange', update);
    };
  }, []);
  return url;
}

/** Scrolls to the element a `#hash` names, by `id` or (as in the privacy policy) `<a name>`. */
export function scrollToAnchor(hash: string) {
  const name = decodeURIComponent(hash.replace(/^#/, ''));
  if (!name) return;
  (document.getElementById(name) ?? document.getElementsByName(name)[0])?.scrollIntoView();
}

/** Turns plain clicks on same-origin links into in-app navigation. */
export function interceptLinks() {
  document.addEventListener('click', (event) => {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    const link = (event.target as Element | null)?.closest?.('a');
    if (!link || link.target || link.hasAttribute('download') || link.origin !== location.origin) return;
    event.preventDefault();
    // in-page anchors scroll without re-rendering or jumping to the top
    if (link.hash && link.pathname === location.pathname && link.search === location.search) {
      history.pushState(null, '', link.hash);
      scrollToAnchor(link.hash);
      return;
    }
    if (link.href !== location.href) navigate(link.pathname + link.search + link.hash);
  });
}
