import { useEffect, useRef } from 'preact/hooks';
import { useEntryState } from '../router';
import { reportError } from '../sentry';
import { artistsByLetterPager, fetchPopularArtists, popularSongsPager, songsByLetterPager, type ArtistItem } from '../data/browse';
import { LETTERS, type ArtistSummary } from '../model/browse';
import { SongList } from './components/SongList';
import { LoadProblem } from './components/LoadProblem';
import { PagedList, usePager } from './components/PagedList';
import { Loading, SongListPlaceholder } from './components/Placeholders';
import { useCenteredInRow } from './components/useCenteredInRow';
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

/** Links to the popular ones and to each letter's, which on phones are one row that scrolls. */
function LetterBar({ base, current }: { base: string; current?: string }) {
  const currentLink = useRef<HTMLAnchorElement>(null);
  useCenteredInRow(currentLink, [current]);
  return (
    <nav class="letter-bar" aria-label="Browse by letter">
      <a href={base} aria-current={!current ? 'page' : undefined}>
        Popular
      </a>
      {LETTERS.map((l) => (
        <a key={l} ref={current === l ? currentLink : undefined} href={`${base}?letter=${encodeURIComponent(l)}`} aria-current={current === l ? 'page' : undefined}>
          {l}
        </a>
      ))}
    </nav>
  );
}
