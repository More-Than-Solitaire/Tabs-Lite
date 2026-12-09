import { useEffect, useRef, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { artistsByLetterPager, fetchPopularArtists, popularSongsPager, songsByLetterPager, type ArtistItem, type Pager } from '../data/browse';
import { LETTERS, type ArtistSummary } from '../model/browse';
import { SongList } from './components/SongList';

/** `/songs` (most voted first) and `/songs?letter=A`. */
export function BrowseSongsPage({ letter }: { letter?: string }) {
  useEffect(() => {
    document.title = `${letter ? `Songs: ${letter}` : 'Popular songs'} · Tabs Lite`;
  }, [letter]);
  const list = usePager(() => (letter ? songsByLetterPager(letter) : popularSongsPager()), letter ?? '');
  return (
    <section class="browse">
      <h1>Browse songs</h1>
      <LetterBar base="/songs" current={letter} popularLabel="Popular" />
      <PagedList list={list} empty="No songs here yet." render={(songs) => <SongList songs={songs} />} />
    </section>
  );
}

/** `/artists` (artists of the most voted songs) and `/artists?letter=A`. */
export function BrowseArtistsPage({ letter }: { letter?: string }) {
  useEffect(() => {
    document.title = `${letter ? `Artists: ${letter}` : 'Popular artists'} · Tabs Lite`;
  }, [letter]);
  return (
    <section class="browse">
      <h1>Browse artists</h1>
      <LetterBar base="/artists" current={letter} popularLabel="Popular" />
      {letter ? <ArtistsByLetter key={letter} letter={letter} /> : <PopularArtists />}
    </section>
  );
}

function ArtistsByLetter({ letter }: { letter: string }) {
  const list = usePager(() => artistsByLetterPager(letter), letter);
  return <PagedList list={list} empty="No artists here yet." render={(artists) => <ArtistList artists={artists} />} />;
}

function PopularArtists() {
  const [artists, setArtists] = useState<ArtistSummary[] | 'error' | null>(null);
  useEffect(() => {
    fetchPopularArtists().then(setArtists, (e) => {
      reportError(e, 'browse.popular_artists');
      setArtists('error');
    });
  }, []);
  if (artists === null) return <p class="status">Loading…</p>;
  if (artists === 'error') return <p class="status error">Couldn't load artists. Check your connection.</p>;
  return <ArtistList artists={artists} />;
}

function ArtistList({ artists }: { artists: (ArtistItem | ArtistSummary)[] }) {
  return (
    <ul class="song-list artist-list">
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

function LetterBar({ base, current, popularLabel }: { base: string; current?: string; popularLabel: string }) {
  return (
    <nav class="letter-bar" aria-label="Browse by letter">
      <a href={base} aria-current={!current ? 'page' : undefined}>
        {popularLabel}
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

/** Loads the first page of a pager, and more on request. A new `key` starts over. */
function usePager<T>(create: () => Pager<T>, key: string): PagedState<T> {
  const pager = useRef<Pager<T> | null>(null);
  const [state, setState] = useState<Omit<PagedState<T>, 'more'>>({ items: [], loading: true, error: false, done: false });

  const load = (p: Pager<T>, reset: boolean) => {
    setState((s) => ({ ...s, items: reset ? [] : s.items, loading: true, error: false }));
    p.next().then(
      (next) => {
        if (pager.current !== p) return;
        setState((s) => ({ items: [...(reset ? [] : s.items), ...next], loading: false, error: false, done: p.done }));
      },
      (e) => {
        reportError(e, 'browse.page');
        if (pager.current === p) setState((s) => ({ ...s, loading: false, error: true }));
      },
    );
  };

  useEffect(() => {
    const p = create();
    pager.current = p;
    load(p, true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);

  return { ...state, more: () => pager.current && !state.loading && load(pager.current, false) };
}

function PagedList<T>({ list, empty, render }: { list: PagedState<T>; empty: string; render: (items: T[]) => preact.ComponentChildren }) {
  return (
    <>
      {list.items.length > 0 && render(list.items)}
      {list.loading && <p class="status">Loading…</p>}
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
