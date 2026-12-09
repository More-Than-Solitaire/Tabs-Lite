import { useEffect, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { useAccount } from '../account/account';
import { createArtist, createSong, fetchArtistId } from '../data/create';
import { SONG_GENRES } from '../model/newTab';
import { navigate } from '../router';
import { createTabUrl } from './CreateTabPage';
import { SignInToSubmit } from './components/SignInToSubmit';

/** `/create/song`, with the song name filled in from `name`. */
export function createSongUrl(songName = ''): string {
  return songName.trim() ? `/create/song?name=${encodeURIComponent(songName.trim())}` : '/create/song';
}

type ArtistState =
  | { kind: 'idle' }
  | { kind: 'checking' }
  | { kind: 'found'; id: string }
  | { kind: 'notFound' }
  | { kind: 'error'; message: string };

/** Create a song to add tabs to (the app's Create Song screen). */
export function CreateSongPage({ initialName }: { initialName: string }) {
  const [songName, setSongName] = useState(initialName);
  const [artistName, setArtistName] = useState('');
  const [checkedName, setCheckedName] = useState('');
  const [artist, setArtist] = useState<ArtistState>({ kind: 'idle' });
  const [genre, setGenre] = useState('');
  const [state, setState] = useState<{ kind: 'idle' } | { kind: 'creating' } | { kind: 'error'; message: string }>({ kind: 'idle' });
  const account = useAccount(true);
  const signedIn = !!account.user;

  useEffect(() => {
    document.title = 'Create song · Tabs Lite';
  }, []);

  /** Looks the artist up by exact name, like the app does when the artist field loses focus. */
  const checkArtist = async (name = artistName.trim()) => {
    if (name === checkedName && artist.kind !== 'idle' && artist.kind !== 'error') return;
    setCheckedName(name);
    if (!name) {
      setArtist({ kind: 'idle' });
      return;
    }
    setArtist({ kind: 'checking' });
    try {
      const id = await fetchArtistId(name);
      setArtist(id ? { kind: 'found', id } : { kind: 'notFound' });
    } catch (e) {
      reportError(e, 'create_song.find_artist');
      setArtist({ kind: 'error', message: (e as Error)?.message ?? String(e) });
    }
  };

  const newArtist = async () => {
    const name = artistName.trim();
    if (!name) return;
    setArtist({ kind: 'checking' });
    try {
      setArtist({ kind: 'found', id: await createArtist(name) });
    } catch (e) {
      reportError(e, 'create_song.create_artist');
      setArtist({ kind: 'error', message: `Couldn’t create that new artist: ${(e as Error)?.message ?? e}` });
    }
  };

  const ready = songName.trim() !== '' && artist.kind === 'found' && checkedName === artistName.trim() && genre !== '';

  const submit = async () => {
    if (!ready || artist.kind !== 'found' || state.kind === 'creating') return;
    setState({ kind: 'creating' });
    try {
      const songId = await createSong(songName.trim(), artist.id, artistName.trim(), genre);
      navigate(createTabUrl(songId), true);
    } catch (e) {
      reportError(e, 'create_song.submit');
      setState({ kind: 'error', message: (e as Error)?.message ?? String(e) });
    }
  };

  return (
    <section class="create-song">
      <h1>Create song</h1>
      <p class="hint">
        Add a song that isn’t in Tabs Lite yet, then write its first tab. New songs are reviewed before they appear in
        search.
      </p>
      {account.ready && !signedIn && <SignInToSubmit />}
      <form
        class="stack card"
        onSubmit={(e) => {
          e.preventDefault();
          if (artist.kind === 'idle' || checkedName !== artistName.trim()) checkArtist();
          else submit();
        }}
      >
        <label>
          Song name
          <input type="text" required value={songName} maxLength={300} onInput={(e) => setSongName(e.currentTarget.value)} />
        </label>
        <label>
          Artist name
          <input
            type="text"
            required
            value={artistName}
            maxLength={300}
            onInput={(e) => {
              setArtistName(e.currentTarget.value);
              if (artist.kind !== 'idle') setArtist({ kind: 'idle' });
            }}
            onBlur={() => checkArtist()}
          />
        </label>
        {artist.kind === 'checking' && <p class="status">Checking artist…</p>}
        {artist.kind === 'found' && <p class="status">✓ Artist found</p>}
        {artist.kind === 'error' && <p class="status error">{artist.message}</p>}
        {artist.kind === 'notFound' && (
          <div class="notice">
            <p>Are you sure about that? We couldn’t find a matching artist. This field is case sensitive!</p>
            <button type="button" onClick={newArtist} disabled={!signedIn}>
              Create a brand new artist
            </button>
          </div>
        )}
        <label>
          Genre
          <select required value={genre} onChange={(e) => setGenre(e.currentTarget.value)}>
            <option value="" disabled>
              Choose…
            </option>
            {SONG_GENRES.map((g) => (
              <option key={g.value} value={g.value}>
                {g.label}
              </option>
            ))}
          </select>
        </label>
        {state.kind === 'error' && <p class="status error">Couldn’t create song. {state.message}</p>}
        <div class="actions">
          <button type="submit" class="primary" disabled={!ready || !signedIn || state.kind === 'creating'}>
            {state.kind === 'creating' ? 'Creating…' : 'Create song and continue'}
          </button>
        </div>
      </form>
    </section>
  );
}
