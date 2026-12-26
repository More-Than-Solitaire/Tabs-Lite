import { useEffect, useRef } from 'preact/hooks';
import { useAppLayout } from './usePhone';

/** How far below the screen the end of a list is when the next page starts to load, as a part of the screen's height */
const AHEAD = '75%';

/**
 * The end of a list with more to load. Where the site is like an app, it loads as the list is scrolled near its end; in
 * a browser on a bigger screen a button does, or the footer could never be reached. A page that `failed` always waits for the button.
 */
export function LoadMore({ label, loading, failed, onMore }: { label: string; loading: boolean; failed: boolean; onMore: () => void }) {
  const end = useRef<HTMLDivElement>(null);
  const byItself = useAppLayout() !== null && !failed;
  const latest = useRef(onMore);
  latest.current = onMore;
  useEffect(() => {
    if (!byItself || loading || !end.current || typeof IntersectionObserver === 'undefined') return;
    // made anew after each page, so one too short to fill the screen is followed by the next
    const observer = new IntersectionObserver(([entry]) => entry.isIntersecting && latest.current(), { rootMargin: `0px 0px ${AHEAD} 0px` });
    observer.observe(end.current);
    return () => observer.disconnect();
  }, [byItself, loading]);
  return (
    <div class="load-more" ref={end}>
      {failed && <p class="status error">Couldn't load more. Check your connection and try again.</p>}
      {loading && byItself ? (
        <p class="status">Loading…</p>
      ) : (
        <button type="button" onClick={onMore} disabled={loading}>
          {loading ? 'Loading…' : failed ? 'Try again' : label}
        </button>
      )}
    </div>
  );
}
