import { useEffect, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, reportError } from '../sentry';
import { fetchSearchPage } from '../data/search';
import { isExpected, OfflineError } from '../model/errors';
import { searchSaved } from '../model/savedSearch';
import { withoutSyntax } from '../model/searchText';
import type { Tab } from '../model/tab';
import { appendPage, SEARCH_KINDS, toggleKind, type SearchKind, type SearchSong } from '../model/songSearch';
import { definitionOf, describeSearch, isEmptySearch, sameSearch, searchName, updateSearch, withRecent, type SearchDefinition } from '../model/searchDefinition';
import { RECENTS } from '../model/playHistory';
import { useAccount } from '../account/account';
import { navigate, useEntryState } from '../router';
import { findSavedTabs } from '../store/offline';
import { useOnline } from '../store/online';
import { usePlayHistory } from '../store/playHistory';
import { updateSavedSearches, useSavedSearches } from '../store/savedSearches';
import { LoadMore } from './components/LoadMore';
import { LoadProblem } from './components/LoadProblem';
import { Loading, SongResultsPlaceholder } from './components/Placeholders';
import { SearchBox } from './components/SearchBox';
import { SavedTabRow } from './components/SongList';
import { SongResults } from './components/SongResults';
import { useTitle } from './components/useTitle';
import { ProOnly } from './components/ProOnly';
import { HistoryResults, SavedSearchHeader, SaveSearchDialog } from './components/SavedSearch';
import { createUrl, savedSearchUrl, searchUrl } from './routes';
import { inThisPlace, RECENT_LABELS } from './text';

/** What the page shows: the pages loaded so far, and whether the next one is loading or failed */
type State =
  | { kind: 'loading' }
  | { kind: 'error'; offline: boolean }
  | { kind: 'loaded'; songs: SearchSong[]; page: number; hasMore: boolean; fuzzy: boolean; more: 'idle' | 'loading' | 'error' };

/** Search results: from Tabs Lite's search, grouped by song, or from the play history. */
export function SearchPage({ definition }: { definition: SearchDefinition }) {
  const title = describeSearch({ ...definition, kinds: [] }) || 'Search';
  useTitle(title);
  const [naming, setNaming] = useState(false);
  return (
    <section class="search-page">
      <h1 class="visually-hidden">{title}</h1>
      <SearchControls definition={definition} onChange={(d) => navigate(searchUrl(d), true)} />
      {!isEmptySearch(definition) && (
        <div class="actions">
          <button type="button" onClick={() => setNaming(true)}>
            Save search
          </button>
        </div>
      )}
      <Results definition={definition} onChange={(d) => navigate(searchUrl(d), true)} />
      {naming && <SaveSearchDialog definition={definition} onClose={() => setNaming(false)} />}
    </section>
  );
}

/** A search the user saved. `changed` is what they changed it to look for since, or null; that's in the URL until they save it. */
export function SavedSearchPage({ id, changed }: { id: string; changed: SearchDefinition | null }) {
  const saved = useSavedSearches().find((s) => s.id === id);
  const { isPlus } = useAccount();
  const [naming, setNaming] = useState(false);
  useTitle(saved ? searchName(saved) : 'Saved search');
  if (!saved) {
    return (
      <section>
        <p class="status">This saved search isn't {inThisPlace()}.</p>
        <a href="/playlists">All playlists</a>
      </section>
    );
  }
  const own = definitionOf(saved);
  const definition = changed ?? own;
  const isChanged = !sameSearch(own, definition);
  const onChange = (d: SearchDefinition) => navigate(savedSearchUrl(id, sameSearch(own, d) ? undefined : d), true);
  return (
    <section class="search-page">
      <SavedSearchHeader saved={saved} recent={definition.recent} />
      {/* only Pro accounts can search for songs on the website */}
      <SearchControls definition={definition} onChange={onChange} withBox={isPlus} onSearch={onChange} />
      {isChanged && !isEmptySearch(definition) && (
        <div class="actions">
          <button
            type="button"
            class="primary"
            onClick={() => {
              updateSavedSearches((all) => updateSearch(all, id, definition));
              navigate(savedSearchUrl(id), true);
            }}
          >
            Update
          </button>
          <button type="button" onClick={() => setNaming(true)}>
            Save as new
          </button>
        </div>
      )}
      <Results definition={definition} onChange={onChange} isSaved />
      {naming && <SaveSearchDialog definition={definition} onClose={() => setNaming(false)} />}
    </section>
  );
}

/** The search field, and the filters of the search on the page */
function SearchControls({
  definition,
  onChange,
  withBox = true,
  onSearch,
}: {
  definition: SearchDefinition;
  onChange: (definition: SearchDefinition) => void;
  withBox?: boolean;
  /** Shows what's searched for in the field here, in place of opening the search page */
  onSearch?: (definition: SearchDefinition) => void;
}) {
  const { query, kinds, recent } = definition;
  const hasHistory = usePlayHistory().length > 0;
  return (
    <>
      {withBox && <SearchBox initial={query} kinds={[...kinds]} recent={recent} onSearch={onSearch} />}
      <div class="type-pills" role="group" aria-label="Kinds of tab">
        {SEARCH_KINDS.map((k) => (
          <button key={k} type="button" aria-pressed={kinds.includes(k)} onClick={() => onChange({ ...definition, kinds: toggleKind(kinds, k) })}>
            {k}
          </button>
        ))}
      </div>
      {(hasHistory || recent) && (
        <div class="type-pills" role="group" aria-label="Recent songs">
          {RECENTS.map((r) => (
            <button key={r} type="button" aria-pressed={recent === r} onClick={() => onChange(withRecent(definition, recent === r ? null : r))}>
              {RECENT_LABELS[r]}
            </button>
          ))}
        </div>
      )}
    </>
  );
}

/** What `definition` finds. `isSaved` is for a saved search, whose page anyone can open. */
function Results({ definition, onChange, isSaved = false }: { definition: SearchDefinition; onChange: (definition: SearchDefinition) => void; isSaved?: boolean }) {
  const { query, kinds, recent } = definition;
  const key = `${kinds.join(',')}:${query}`;
  if (recent) return <HistoryResults key={`${recent}:${key}`} definition={definition} />;
  const results = <SongsFound key={key} query={query} kinds={[...kinds]} isSaved={isSaved} onAllKinds={() => onChange({ ...definition, kinds: SEARCH_KINDS })} />;
  return isSaved ? <ProOnly placeholder={<SongResultsPlaceholder />}>{results}</ProOnly> : results;
}

/** The songs found for one search. Keyed on the search, so another one starts over. */
function SongsFound({ query, kinds, isSaved, onAllKinds }: { query: string; kinds: SearchKind[]; isSaved: boolean; onAllKinds: () => void }) {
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
    countMetric('search.performed', { kind: isSaved ? 'saved' : kindKey });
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
            <button type="button" onClick={onAllKinds}>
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
