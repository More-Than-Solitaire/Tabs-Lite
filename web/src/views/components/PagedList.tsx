import type { ComponentChildren } from 'preact';
import { useEffect, useState } from 'preact/hooks';
import type { Pages } from '../../data/browse';
import { useEntryState } from '../../router';
import { reportError } from '../../sentry';
import { LoadMore } from './LoadMore';
import { Loading } from './Placeholders';

/** What a paged list has loaded, and how to load more of it */
interface PagedState<T> {
  items: T[];
  loading: boolean;
  /** Whether the last page asked for couldn't be loaded */
  error: boolean;
  /** Whether there are no more */
  done: boolean;
  more: () => void;
}

/** A list's pager and what it has loaded, which outlive the page while the user is in one of the list's items */
interface PagedItems<T> {
  pager: Pages<T>;
  items: T[];
  /** The page being loaded, or null */
  loading: Promise<void> | null;
}

/**
 * Loads the first page of the pager `create` makes, and more on request. The pager is made once: a
 * component that shows another list is keyed, so it starts over. Coming back to the page shows what it had loaded.
 * `what` is what a failure is reported as. `key` tells the lists a page can show apart.
 */
export function usePager<T>(create: () => Pages<T>, what = 'browse.page', key = 'pages'): PagedState<T> {
  const [list] = useEntryState<PagedItems<T>>(key, () => ({ pager: create(), items: [], loading: null }));
  const read = () => ({ items: list.items, loading: list.loading !== null, error: false, done: list.pager.done });
  const [state, setState] = useState<Omit<PagedState<T>, 'more'>>(() => ({ ...read(), loading: list.items.length === 0 || list.loading !== null }));

  const load = () => {
    setState((s) => ({ ...s, loading: true, error: false }));
    // one that was still loading when the page was left is waited for, not asked for twice
    list.loading ??= list.pager
      .next()
      .then((next) => void (list.items = [...list.items, ...next]))
      .finally(() => (list.loading = null));
    list.loading.then(
      () => setState(read()),
      (e) => {
        reportError(e, what);
        setState((s) => ({ ...s, loading: false, error: true }));
      },
    );
  };

  useEffect(() => {
    if (state.loading) load();
  }, []);

  return { ...state, more: () => !state.loading && load() };
}

/** A list that loads a page at a time (`LoadMore`) */
export function PagedList<T>({
  list,
  empty,
  loading,
  render,
  loadsAtEnd,
}: {
  list: PagedState<T>;
  /** What to say when there's nothing to list; left out by a page that shows that itself */
  empty?: string;
  /** Stands for the first page while it loads; left out by a page that shows that itself */
  loading?: ComponentChildren;
  render: (items: T[]) => ComponentChildren;
  /** Whether more may load as the list is scrolled near its end, which it can't if they don't go there */
  loadsAtEnd?: boolean;
}) {
  return (
    <>
      {list.items.length > 0 && render(list.items)}
      {list.loading && list.items.length === 0 && <Loading>{loading}</Loading>}
      {!list.loading && !list.error && list.items.length === 0 && <p class="status">{empty}</p>}
      {!list.done && (list.items.length > 0 || list.error) && <LoadMore label="Show more" loading={list.loading} failed={list.error} onMore={list.more} atEnd={loadsAtEnd} />}
    </>
  );
}
