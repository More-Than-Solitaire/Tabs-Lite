import { useEffect, useState, type Dispatch, type StateUpdater } from 'preact/hooks';
import { fetchTabs, type Tab } from '../../data/tabs';
import { reportError } from '../../sentry';

/** Tabs by ID, or null until the first of them are known */
export type KnownTabs = Map<string, Tab> | null;

/**
 * Loads the tabs `ids`, first the ones saved on this device, into the caller's `state`: `useState`, or `useEntryState` to
 * show them at once on coming back to the page. With no `ids` it leaves `state` alone. A failure is reported as `what`.
 */
export function useTabsById(ids: string[], what: string, [tabs, setTabs]: [KnownTabs, Dispatch<StateUpdater<KnownTabs>>]) {
  /** Whether tabs that aren't saved on this device are still being downloaded */
  const [loading, setLoading] = useState(true);
  /** Whether some couldn't be downloaded, other than for being offline */
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    const show = (result: Map<string, Tab>) => void (!cancelled && setTabs(result));
    setFailed(false);
    setLoading(ids.length > 0);
    if (!ids.length) return;
    fetchTabs(ids, show)
      .then(show, (e) => {
        reportError(e, what);
        if (!cancelled) setFailed(true);
      })
      .finally(() => !cancelled && setLoading(false));
    return () => {
      cancelled = true;
    };
  }, [ids.join()]);

  return { tabs, loading, failed };
}
