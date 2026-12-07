import { useEffect, useState } from 'preact/hooks';

/** Client-side navigation with the History API; Hosting rewrites every path to index.html. */
export function navigate(url: string, replace = false) {
  if (replace) history.replaceState(null, '', url);
  else history.pushState(null, '', url);
  window.dispatchEvent(new Event('locationchange'));
  if (!replace) window.scrollTo(0, 0);
}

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
