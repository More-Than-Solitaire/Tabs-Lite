import { useEffect, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, reportError } from '../sentry';
import { fetchSearchPage } from '../data/search';
import { isExpected, OfflineError } from '../model/errors';
import { searchSaved } from '../model/savedSearch';
import { withoutSyntax } from '../model/searchText';
import type { Tab } from '../model/tab';
import { appendPage, SEARCH_KINDS, toggleKind, type SearchKind, type SearchSong } from '../model/songSearch';
import { navigate, useEntryState } from '../router';
import { findSavedTabs } from '../store/offline';
import { useOnline } from '../store/online';
import { useTags } from '../store/tags';
import { useAccount } from '../account/account';
import { byName } from '../model/tags';
import { ListFilter } from './components/ListFilter';
import { LoadMore } from './components/LoadMore';
import { LoadProblem } from './components/LoadProblem';
import { Loading, SongResultsPlaceholder } from './components/Placeholders';
import { SearchBox } from './components/SearchBox';
import { SavedTabRow } from './components/SongList';
import { SongResults } from './components/SongResults';
import { tagStyle } from './components/TagChips';
import { TaggedSongs } from './components/TaggedSongs';
import { useTitle } from './components/useTitle';
import { createUrl, searchUrl } from './routes';

/** What the page shows: the pages loaded so far, and whether the next one is loading or failed */
type State =
  | { kind: 'loading' }
  | { kind: 'error'; offline: boolean }
  | { kind: 'loaded'; songs: SearchSong[]; page: number; hasMore: boolean; fuzzy: boolean; more: 'idle' | 'loading' | 'error' };

/**
 * Search results for `query`, grouped by song, with filters for the kinds of tab and "More results". With `tagIds`, only the user's songs
 * with all those tags instead, which is all that's here without Pro.
 */
export function SearchPage({ query, kinds, tagIds = [] }: { query: string; kinds: SearchKind[]; tagIds?: readonly string[] }) {
  const tags = byName(useTags()).filter((t) => tagIds.includes(t.id));
  const { isPlus } = useAccount();
  /** What's typed to find a tagged song, without Pro's search box */
  const [filter, setFilter] = useEntryState('filter', '');
  useTitle(query || tags.map((t) => t.name).join(', ') || 'Search');

  if (tagIds.length) {
    /** Where removing a tag leads: without any it's an ordinary search, which only Pro has */
    const without = (id: string) => {
      const left = tags.filter((t) => t.id !== id).map((t) => t.id);
      return !left.length && !isPlus ? '/favorites' : searchUrl(query, kinds, left);
    };
    return (
      <section class="search-page">
        {isPlus ? <h1 class="visually-hidden">{query || 'Tagged songs'}</h1> : <h1>Tagged songs</h1>}
        {isPlus ? <SearchBox initial={query} kinds={kinds} tagIds={tags.map((t) => t.id)} /> : <ListFilter label="Find in your tagged songs" value={filter} onChange={setFilter} />}
        <div class="filter-picked">
          {tags.map((tag) => (
            <button key={tag.id} type="button" class="filter-chip tag-colors" style={tagStyle(tag.color)} aria-label={`Remove filter: ${tag.name}`} onClick={() => navigate(without(tag.id), true)}>
              {tag.name} <span aria-hidden="true">✕</span>
            </button>
          ))}
        </div>
        {isPlus && <p class="status">Only your tagged songs</p>}
        <TaggedSongs query={isPlus ? query : filter} tagIds={tags.map((t) => t.id)} />
      </section>
    );
  }

  return (
    <section class="search-page">
      <h1 class="visually-hidden">{query || 'Search'}</h1>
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

  const online = useOnline();
  // it was only waiting for the connection
  useEffect(() => {
    if (online && state.kind === 'error' && state.offline) setAttempt((n) => n + 1);
  }, [online]);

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
      {state.kind === 'error' && !state.offline && <LoadProblem onRetry={() => setAttempt((n) => n + 1)}>Search failed. Try again in a moment.</LoadProblem>}
      {state.kind === 'error' && state.offline && <SavedResults query={query} kinds={kinds} />}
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
          {state.hasMore && <LoadMore label="More results" loading={state.more === 'loading'} failed={state.more === 'error'} onMore={loadMore} />}
          {/* a song may only have tabs of a kind that's off, which search leaves out without saying so */}
          {!state.hasMore && kinds.length < SEARCH_KINDS.length && (
            <button type="button" onClick={() => navigate(searchUrl(query, SEARCH_KINDS), true)}>
              Search all kinds of tab
            </button>
          )}
          <p class="create-song-link">
            Can’t find the song? <a href={createUrl(withoutSyntax(query))}>Write a tab for “{withoutSyntax(query).trim()}”</a>
          </p>
        </>
      )}
    </>
  );
}

/** Without a connection: what `query` finds among the tabs saved on this device. */
function SavedResults({ query, kinds }: { query: string; kinds: SearchKind[] }) {
  const [tabs, setTabs] = useState<Tab[] | null>(null);
  useEffect(() => {
    let cancelled = false;
    void findSavedTabs(() => true).then((saved) => !cancelled && setTabs(searchSaved(saved, query, kinds)));
    return () => {
      cancelled = true;
    };
  }, []);
  if (!tabs) return null;
  return (
    <>
      <p class="status">
        You're offline. {tabs.length > 0 ? 'These are the tabs saved on this device.' : `No tab saved on this device matches “${query.trim()}”. Searching for more needs a connection.`}
      </p>
      {tabs.length > 0 && (
        <ul class="song-list entry-list">
          {tabs.map((tab) => (
            <SavedTabRow key={tab.id} tabId={tab.id} tab={tab} />
          ))}
        </ul>
      )}
    </>
  );
}
