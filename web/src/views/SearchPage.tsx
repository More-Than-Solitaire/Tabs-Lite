import { useEffect, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, reportError } from '../sentry';
import { fetchSearchPage } from '../data/search';
import { isExpected, OfflineError } from '../model/errors';
import { appendPage, SEARCH_KINDS, toggleKind, type SearchKind, type SearchSong } from '../model/songSearch';
import { navigate, useEntryState } from '../router';
import { LoadProblem } from './components/LoadProblem';
import { Loading, SongResultsPlaceholder } from './components/Placeholders';
import { SearchBox } from './components/SearchBox';
import { SongResults } from './components/SongResults';
import { useTitle } from './components/useTitle';
import { createUrl, searchUrl } from './routes';

/** What the page shows: the pages loaded so far, and whether the next one is loading or failed */
type State =
  | { kind: 'loading' }
  | { kind: 'error'; offline: boolean }
  | { kind: 'loaded'; songs: SearchSong[]; page: number; hasMore: boolean; fuzzy: boolean; more: 'idle' | 'loading' | 'error' };

/** Search results for `query`, grouped by song, with filters for the kinds of tab and "More results". */
export function SearchPage({ query, kinds }: { query: string; kinds: SearchKind[] }) {
  useTitle(query || 'Search');

  return (
    <section class="search-page">
      <SearchBox initial={query} kinds={kinds} />
      <div class="type-pills" role="group" aria-label="Kinds of tab">
        {SEARCH_KINDS.map((k) => (
          <button
            key={k}
            type="button"
            aria-pressed={kinds.includes(k)}
            onClick={() => navigate(searchUrl(query, toggleKind(kinds, k)), true)}
          >
            {k}
          </button>
        ))}
      </div>
      <Results key={`${kinds.join(',')}:${query}`} query={query} kinds={kinds} />
    </section>
  );
}

/** The songs found for one search. Keyed on the search, so another one starts over. */
function Results({ query, kinds }: { query: string; kinds: SearchKind[] }) {
  const kindKey = kinds.join(',');
  const [state, setState] = useEntryState<State>(`search:${kindKey}:${query}`, { kind: 'loading' });
  /** Goes up to search again after it failed */
  const [attempt, setAttempt] = useState(0);
  // the search being shown, so a page that arrives after another was started is dropped
  const current = useRef(0);

  const load = (page: number, search: number) => {
    return fetchSearchPage(query, page, kinds).then(
      (result) => {
        countMetric('search.page.requested', { outcome: 'success', page });
        return result;
      },
      (e: unknown) => {
        countMetric('search.page.requested', { outcome: failureOutcome(e), page });
        if (!isExpected(e, navigator.onLine)) reportError(e, 'search.load');
        if (current.current === search) throw e;
        return null;
      },
    );
  };

  useEffect(() => {
    const search = ++current.current;
    if (state.kind === 'loaded') {
      // came back to it, maybe while more was loading
      if (state.more === 'loading') setState({ ...state, more: 'idle' });
      return () => void current.current++;
    }
    if (!query.trim()) {
      setState({ kind: 'loaded', songs: [], page: 1, hasMore: false, fuzzy: false, more: 'idle' });
      return;
    }
    setState({ kind: 'loading' });
    countMetric('search.performed', { kind: kindKey });
    load(1, search).then(
      (result) => {
        if (result && current.current === search) setState({ kind: 'loaded', songs: result.songs, page: 1, hasMore: result.hasMore, fuzzy: result.fuzzy, more: 'idle' });
      },
      (e: unknown) => {
        if (current.current === search) setState({ kind: 'error', offline: e instanceof OfflineError || !navigator.onLine });
      },
    );
    return () => void current.current++;
  }, [attempt]);

  const loadMore = () => {
    if (state.kind !== 'loaded' || state.more === 'loading') return;
    const search = current.current;
    const page = state.page + 1;
    setState({ ...state, more: 'loading' });
    load(page, search).then(
      (result) => {
        if (!result || current.current !== search) return;
        setState((s) =>
          s.kind === 'loaded' ? { ...s, songs: appendPage(s.songs, result.songs), page, hasMore: result.hasMore && result.songs.length > 0, more: 'idle' } : s,
        );
      },
      () => {
        if (current.current === search) setState((s) => (s.kind === 'loaded' ? { ...s, more: 'error' } : s));
      },
    );
  };

  return (
    <>
      {state.kind === 'loading' && (
        <Loading label="Searching…">
          <SongResultsPlaceholder />
        </Loading>
      )}
      {state.kind === 'error' && (
        <LoadProblem onRetry={() => setAttempt((n) => n + 1)}>
          {state.offline ? "You're offline. Search needs a connection." : 'Search failed. Try again in a moment.'}
        </LoadProblem>
      )}
      {state.kind === 'loaded' && query.trim() && (
        <>
          {state.fuzzy && state.songs.length > 0 && (
            <p class="status fuzzy-note">No exact matches for “<bdi>{query.trim()}</bdi>”. Showing the closest matches.</p>
          )}
          {state.songs.length === 0 && (
            <p class="status">
              No songs found for “<bdi>{query.trim()}</bdi>”{kinds.length < SEARCH_KINDS.length ? ' with these kinds of tab' : ''}.
            </p>
          )}
          {state.songs.length > 0 && <SongResults songs={state.songs} />}
          {state.hasMore && (
            <div class="load-more">
              <button type="button" onClick={loadMore} disabled={state.more === 'loading'}>
                {state.more === 'loading' ? 'Loading…' : 'More results'}
              </button>
              {state.more === 'error' && <p class="status error">Couldn't load more results.</p>}
            </div>
          )}
          <p class="create-song-link">
            Can’t find the song? <a href={createUrl(query)}>Write a tab for “{query.trim()}”</a>
          </p>
        </>
      )}
    </>
  );
}
