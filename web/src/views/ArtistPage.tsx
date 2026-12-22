import { useEffect, useState } from 'preact/hooks';
import { useEntryState } from '../router';
import { reportError } from '../sentry';
import { fetchArtistSongs, type Song } from '../data/songs';
import { SongList } from './components/SongList';
import { LoadProblem } from './components/LoadProblem';
import { NotFound } from './components/NotFound';
import { ListPagePlaceholder } from './components/Placeholders';
import { useTitle } from './components/useTitle';

type State = { kind: 'loading' } | { kind: 'error' } | { kind: 'loaded'; artistName: string; songs: Song[] };

/** An artist's songs, like the app's artist song list. */
export function ArtistPage({ artistId }: { artistId: string }) {
  const [state, setState] = useEntryState<State>('artist', { kind: 'loading' });
  /** Goes up to load the artist again after it failed */
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (state.kind === 'loaded') return; // came back to it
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
  }, [artistId, attempt]);
  useTitle((state.kind === 'loaded' && state.artistName) || null);

  if (state.kind === 'loading') return <ListPagePlaceholder />;
  if (state.kind === 'error') return <LoadProblem onRetry={() => setAttempt((n) => n + 1)}>Couldn't load this artist. Check your connection and try again.</LoadProblem>;
  if (state.songs.length === 0) return <NotFound title="No songs were found for this artist" />;
  return (
    <section>
      <h1>{state.artistName}</h1>
      <p class="hint">{state.songs.length === 1 ? '1 song' : `${state.songs.length} songs`}</p>
      <SongList songs={state.songs} />
    </section>
  );
}
