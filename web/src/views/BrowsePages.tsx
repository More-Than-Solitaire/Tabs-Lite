import { useEffect, useMemo, useState } from 'preact/hooks';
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
  const [artists, setArtists] = useState<ArtistSummary[] | 'error' | null>(null);
  const load = () => {
    setArtists(null);
    fetchPopularArtists().then(setArtists, (e) => {
      reportError(e, 'browse.popular_artists');
      setArtists('error');
    });
  };
  useEffect(load, []);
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

/**
 * Loads the first page of the pager `create` makes, and more on request. The pager is made once: a
 * component that shows another list is keyed, so it starts over.
 */
function usePager<T>(create: () => Pager<T>): PagedState<T> {
  const pager = useMemo(create, []);
  const [state, setState] = useState<Omit<PagedState<T>, 'more'>>({ items: [], loading: true, error: false, done: false });

  const load = () => {
    setState((s) => ({ ...s, loading: true, error: false }));
    pager.next().then(
      (next) => setState((s) => ({ items: [...s.items, ...next], loading: false, error: false, done: pager.done })),
      (e) => {
        reportError(e, 'browse.page');
        setState((s) => ({ ...s, loading: false, error: true }));
      },
    );
  };

  useEffect(load, []);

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
