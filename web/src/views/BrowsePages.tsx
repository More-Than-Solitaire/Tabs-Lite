import { useEffect, useState } from 'preact/hooks';
import { useEntryState } from '../router';
import { reportError } from '../sentry';
import { artistsByLetterPager, fetchPopularArtists, popularSongsPager, songsByLetterPager, type ArtistItem, type Pager } from '../data/browse';
import { LETTERS, type ArtistSummary } from '../model/browse';
import { SongList } from './components/SongList';
import { LoadProblem } from './components/LoadProblem';
import { Loading, SongListPlaceholder } from './components/Placeholders';
import { useTitle } from './components/useTitle';

/** `/songs` (most voted first) and `/songs?letter=A`. Keyed on the letter, so another letter starts a new list. */
export function BrowseSongsPage({ letter }: { letter?: string }) {
  useTitle(letter ? `Songs: ${letter}` : 'Popular songs');
  const list = usePager(() => (letter ? songsByLetterPager(letter) : popularSongsPager()));
  return (
    <section>
      <h1>Browse songs</h1>
      <LetterBar base="/songs" current={letter} />
      <PagedList list={list} empty="No songs here yet." loading={<SongListPlaceholder />} render={(songs) => <SongList songs={songs} />} />
    </section>
  );
}

/** `/artists` (artists of the most voted songs) and `/artists?letter=A`. Keyed on the letter, like the songs. */
export function BrowseArtistsPage({ letter }: { letter?: string }) {
  useTitle(letter ? `Artists: ${letter}` : 'Popular artists');
  return (
    <section>
      <h1>Browse artists</h1>
      <LetterBar base="/artists" current={letter} />
      {letter ? <ArtistsByLetter key={letter} letter={letter} /> : <PopularArtists />}
    </section>
  );
}

function ArtistsByLetter({ letter }: { letter: string }) {
  const list = usePager(() => artistsByLetterPager(letter));
  return <PagedList list={list} empty="No artists here yet." loading={<SongListPlaceholder artists={false} />} render={(artists) => <ArtistList artists={artists} />} />;
}

function PopularArtists() {
  const [artists, setArtists] = useEntryState<ArtistSummary[] | 'error' | null>('popularArtists', null);
  const load = () => {
    setArtists(null);
    fetchPopularArtists().then(setArtists, (e) => {
      reportError(e, 'browse.popular_artists');
      setArtists('error');
    });
  };
  useEffect(() => {
    if (!Array.isArray(artists)) load();
  }, []);
  if (artists === null)
    return (
      <Loading>
        <SongListPlaceholder artists={false} />
      </Loading>
    );
  if (artists === 'error') return <LoadProblem onRetry={load}>Couldn't load artists. Check your connection and try again.</LoadProblem>;
  return <ArtistList artists={artists} />;
}

function ArtistList({ artists }: { artists: (ArtistItem | ArtistSummary)[] }) {
  return (
    <ul class="song-list">
      {artists.map((a) => (
        <li key={a.artistId}>
          <a href={`/artist/${encodeURIComponent(a.artistId)}`}>
            <span class="song-name">{a.artistName || 'Unknown artist'}</span>
          </a>
        </li>
      ))}
    </ul>
  );
}

function LetterBar({ base, current }: { base: string; current?: string }) {
  return (
    <nav class="letter-bar" aria-label="Browse by letter">
      <a href={base} aria-current={!current ? 'page' : undefined}>
        Popular
      </a>
      {LETTERS.map((l) => (
        <a key={l} href={`${base}?letter=${encodeURIComponent(l)}`} aria-current={current === l ? 'page' : undefined}>
          {l}
        </a>
      ))}
    </nav>
  );
}

interface PagedState<T> {
  items: T[];
  loading: boolean;
  error: boolean;
  done: boolean;
  more: () => void;
}

/** A list's pager and what it has loaded, which outlive the page while the user is in one of the list's items */
interface PagedItems<T> {
  pager: Pager<T>;
  items: T[];
  /** The page being loaded, or null */
  loading: Promise<void> | null;
}

/**
 * Loads the first page of the pager `create` makes, and more on request. The pager is made once: a
 * component that shows another list is keyed, so it starts over. Coming back to the page shows what it had loaded.
 */
function usePager<T>(create: () => Pager<T>): PagedState<T> {
  const [list] = useEntryState<PagedItems<T>>('pages', () => ({ pager: create(), items: [], loading: null }));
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
        reportError(e, 'browse.page');
        setState((s) => ({ ...s, loading: false, error: true }));
      },
    );
  };

  useEffect(() => {
    if (state.loading) load();
  }, []);

  return { ...state, more: () => !state.loading && load() };
}

function PagedList<T>({
  list,
  empty,
  loading,
  render,
}: {
  list: PagedState<T>;
  /** What to say when there's nothing to list */
  empty: string;
  /** Stands for the first page while it loads */
  loading: preact.ComponentChildren;
  render: (items: T[]) => preact.ComponentChildren;
}) {
  return (
    <>
      {list.items.length > 0 && render(list.items)}
      {list.loading && (list.items.length > 0 ? <p class="status">Loading…</p> : <Loading>{loading}</Loading>)}
      {list.error && <p class="status error">Couldn't load more. Check your connection and try again.</p>}
      {!list.loading && !list.error && list.items.length === 0 && <p class="status">{empty}</p>}
      {!list.loading && !list.done && (list.items.length > 0 || list.error) && (
        <p class="load-more">
          <button type="button" onClick={list.more}>
            {list.error ? 'Try again' : 'Show more'}
          </button>
        </p>
      )}
    </>
  );
}
