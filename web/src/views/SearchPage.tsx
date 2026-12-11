import { useEffect, useState } from 'preact/hooks';
import { countMetric, reportError } from '../sentry';
import { searchSongs, type Song } from '../data/songs';
import { createUrl } from './CreateTabPage';
import { SearchBox } from './components/SearchBox';
import { SongList } from './components/SongList';

type State = { kind: 'loading' } | { kind: 'loaded'; songs: Song[] } | { kind: 'error' };

export function SearchPage({ query }: { query: string }) {
  const [state, setState] = useState<State>({ kind: 'loading' });

  useEffect(() => {
    document.title = query ? `${query} · Tabs Lite` : 'Search · Tabs Lite';
    if (!query.trim()) {
      setState({ kind: 'loaded', songs: [] });
      return;
    }
    let cancelled = false;
    setState({ kind: 'loading' });
    countMetric('search.performed', { kind: 'title' });
    searchSongs(query).then(
      (songs) => !cancelled && setState({ kind: 'loaded', songs }),
      (e) => {
        reportError(e, 'search.load');
        if (!cancelled) setState({ kind: 'error' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [query]);

  return (
    <section class="search">
      <SearchBox initial={query} />
      {state.kind === 'loading' && <p class="status">Searching…</p>}
      {state.kind === 'error' && <p class="status error">Search failed. Check your connection and try again.</p>}
      {state.kind === 'loaded' && query.trim() && state.songs.length === 0 && (
        <p class="status">
          No songs found for “{query}”. Search matches the start of a song or artist name, so try the first words of
          the title.
        </p>
      )}
      {state.kind === 'loaded' && state.songs.length > 0 && <SongList songs={state.songs} />}
      {state.kind === 'loaded' && query.trim() && (
        <p class="create-song-link">
          Can’t find the song? <a href={createUrl(query)}>Write a tab for “{query.trim()}”</a>
        </p>
      )}
    </section>
  );
}
