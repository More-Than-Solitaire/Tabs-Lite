import { useEffect, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, reportError } from '../sentry';
import { fetchSearchPage } from '../data/search';
import { isExpected, OfflineError } from '../model/errors';
import { searchSaved } from '../model/savedSearch';
import { withoutSyntax } from '../model/searchText';
import type { Tab } from '../model/tab';
import { appendPage, SEARCH_KINDS, toggleKind, type SearchKind, type SearchSong } from '../model/songSearch';
import { definitionOf, describeSearch, isEmptySearch, isLocal, sameSearch, searchName, updateSearch, withFilters, withKnownTags, type SearchDefinition } from '../model/searchDefinition';
import { RECENTS } from '../model/playHistory';
import { byName } from '../model/tags';
import { useAccount } from '../account/account';
import { navigate, useEntryState } from '../router';
import { findSavedTabs } from '../store/offline';
import { useOnline } from '../store/online';
import { usePlayHistory } from '../store/playHistory';
import { updateSavedSearches, useSavedSearches } from '../store/savedSearches';
import { useTags } from '../store/tags';
import { ListFilter } from './components/ListFilter';
import { LoadMore } from './components/LoadMore';
import { LoadProblem } from './components/LoadProblem';
import { Loading, SongResultsPlaceholder } from './components/Placeholders';
import { SearchBox } from './components/SearchBox';
import { SavedTabRow } from './components/SongList';
import { tagStyle } from './components/TagChips';
import { TaggedSongs } from './components/TaggedSongs';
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
export function SearchPage({ definition: asked }: { definition: SearchDefinition }) {
  const tags = useTags();
  const { isPlus } = useAccount();
  const definition = withKnownTags(asked, tags);
  const title = describeSearch({ ...definition, kinds: [] }, tags) || 'Search';
  useTitle(title);
  const [naming, setNaming] = useState(false);
  // without any filter it's an ordinary search, which only Pro has
  const onChange = (d: SearchDefinition) => navigate(isPlus || isLocal(d) ? searchUrl(d) : '/favorites', true);
  return (
    <section class="search-page">
      {isPlus ? <h1 class="visually-hidden">{title}</h1> : <h1>{definition.tags.length ? 'Tagged songs' : 'Recent songs'}</h1>}
      <SearchControls definition={definition} onChange={onChange} />
      {!isEmptySearch(definition) && (
        <div class="actions">
          <button type="button" onClick={() => setNaming(true)}>
            Save search
          </button>
        </div>
      )}
      <Results definition={definition} onChange={onChange} />
      {naming && <SaveSearchDialog definition={definition} onClose={() => setNaming(false)} />}
    </section>
  );
}

/** A search the user saved. `changed` is what they changed it to look for since, or null; that's in the URL until they save it. */
export function SavedSearchPage({ id, changed }: { id: string; changed: SearchDefinition | null }) {
  const saved = useSavedSearches().find((s) => s.id === id);
  const tags = useTags();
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
  const own = withKnownTags(definitionOf(saved), tags);
  const definition = withKnownTags(changed ?? own, tags);
  const isEmpty = isEmptySearch(definition);
  const tagMissing = own.tags.length < saved.tags.length;
  const isChanged = !sameSearch(own, definition);
  const onChange = (d: SearchDefinition) => navigate(savedSearchUrl(id, sameSearch(own, d) ? undefined : d), true);
  return (
    <section class="search-page">
      <SavedSearchHeader saved={saved} recent={definition.recent} />
      <SearchControls definition={definition} onChange={onChange} onSearch={onChange} />
      {tagMissing && (
        <p class="status">
          {isEmpty ? 'The tag this search looked for was deleted. Search for something else, or delete this saved search.' : 'A tag this search used was deleted, so it finds songs without it.'}
        </p>
      )}
      {isChanged && !isEmpty && (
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
      {!(isEmpty && tagMissing) && <Results definition={definition} onChange={onChange} isSaved />}
      {naming && <SaveSearchDialog definition={definition} onClose={() => setNaming(false)} />}
    </section>
  );
}

/** The search field, and the filters of the search on the page. Without Pro, which searching Tabs Lite needs, the field only finds the user's own songs. */
function SearchControls({
  definition,
  onChange,
  onSearch,
}: {
  definition: SearchDefinition;
  onChange: (definition: SearchDefinition) => void;
  /** Shows what's searched for in the field here, in place of opening the search page */
  onSearch?: (definition: SearchDefinition) => void;
}) {
  const { query, kinds, recent, tags: tagIds } = definition;
  const { isPlus } = useAccount();
  const hasHistory = usePlayHistory().length > 0;
  const tags = byName(useTags()).filter((t) => tagIds.includes(t.id));
  return (
    <>
      {isPlus && <SearchBox initial={query} kinds={kinds} recent={recent} tagIds={tagIds} onSearch={onSearch} />}
      {!isPlus && isLocal(definition) && <OwnSongsFilter query={query} onChange={(q) => onChange({ ...definition, query: q })} />}
      {tags.length > 0 && (
        <div class="filter-picked">
          {tags.map((tag) => (
            <button key={tag.id} type="button" class="filter-chip tag-colors" style={tagStyle(tag.color)} aria-label={`Remove filter: ${tag.name}`} onClick={() => onChange(withFilters(definition, { tags: tagIds.filter((id) => id !== tag.id) }))}>
              {tag.name} <span aria-hidden="true">✕</span>
            </button>
          ))}
        </div>
      )}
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
            <button key={r} type="button" aria-pressed={recent === r} onClick={() => onChange(withFilters(definition, { recent: recent === r ? null : r }))}>
              {RECENT_LABELS[r]}
            </button>
          ))}
        </div>
      )}
    </>
  );
}

/** How long after typing the songs are filtered, in ms: browsers limit how often the address can change */
const FILTER_DELAY_MS = 300;

/** A field that finds songs among the user's own as it's typed in */
function OwnSongsFilter({ query, onChange }: { query: string; onChange: (query: string) => void }) {
  const [text, setText] = useState(query);
  // other filters may change before the text is used
  const latest = useRef(onChange);
  latest.current = onChange;
  useEffect(() => {
    if (text.trim() === query.trim()) return;
    const timer = setTimeout(() => latest.current(text), FILTER_DELAY_MS);
    return () => clearTimeout(timer);
  }, [text]);
  return <ListFilter label="Find in these songs" value={text} onChange={setText} />;
}

/** What `definition` finds. `isSaved` is for a saved search, whose page anyone can open. */
function Results({ definition, onChange, isSaved = false }: { definition: SearchDefinition; onChange: (definition: SearchDefinition) => void; isSaved?: boolean }) {
  const { query, kinds, recent } = definition;
  if (recent) return <HistoryResults key={recent} definition={definition} />;
  if (isLocal(definition)) {
    return (
      <>
        {!isSaved && <p class="status">Only your tagged songs</p>}
        <TaggedSongs definition={definition} />
      </>
    );
  }
  const results = <SongsFound key={`${kinds.join(',')}:${query}`} query={query} kinds={[...kinds]} isSaved={isSaved} onAllKinds={() => onChange({ ...definition, kinds: SEARCH_KINDS })} />;
  // a page for the user's own songs is open to everyone, and its last tag may just have been deleted
  return <ProOnly placeholder={<SongResultsPlaceholder />}>{results}</ProOnly>;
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
