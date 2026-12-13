import { useEffect, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { fetchArtistSongs, type Song } from '../data/songs';
import { SearchBox } from './components/SearchBox';
import { SongList } from './components/SongList';
import { useTitle } from './components/useTitle';

type State = { kind: 'loading' } | { kind: 'error' } | { kind: 'loaded'; artistName: string; songs: Song[] };

/** An artist's songs, like the app's artist song list. */
export function ArtistPage({ artistId }: { artistId: string }) {
  const [state, setState] = useState<State>({ kind: 'loading' });

  useEffect(() => {
    let cancelled = false;
    setState({ kind: 'loading' });
    fetchArtistSongs(artistId).then(
      ({ artistName, songs }) => {
        if (cancelled) return;
        setState({ kind: 'loaded', artistName, songs });
      },
      (e) => {
        reportError(e, 'artist.load', { artist_id: artistId });
        if (!cancelled) setState({ kind: 'error' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [artistId]);
  useTitle((state.kind === 'loaded' && state.artistName) || null);

  if (state.kind === 'loading') return <p class="status">Loading…</p>;
  if (state.kind === 'error') return <p class="status error">Couldn't load this artist. Check your connection and try again.</p>;
  if (state.songs.length === 0) {
    return (
      <section>
        <p class="status">No songs were found for this artist.</p>
        <SearchBox />
      </section>
    );
  }
  return (
    <section>
      <h1>{state.artistName}</h1>
      <p class="hint">{state.songs.length === 1 ? '1 song' : `${state.songs.length} songs`}</p>
      <SongList songs={state.songs} />
    </section>
  );
}
