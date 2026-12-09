import { useEffect, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { useAccount } from '../account/account';
import { searchSongs, type Song } from '../data/songs';
import { navigate } from '../router';
import { createSongUrl } from './CreateSongPage';
import { createTabUrl } from './CreateTabPage';
import { SignInToSubmit } from './components/SignInToSubmit';
import { SongList } from './components/SongList';

type State = { kind: 'idle' } | { kind: 'loading' } | { kind: 'loaded'; songs: Song[] } | { kind: 'error' };

/** `/create`: pick the song to write a tab for, or create a new one (the app's Create Tab screen). */
export function CreateStartPage({ query }: { query: string }) {
  const [text, setText] = useState(query);
  const [state, setState] = useState<State>({ kind: 'idle' });
  const account = useAccount(true);

  useEffect(() => setText(query), [query]);

  useEffect(() => {
    document.title = 'Create tab · Tabs Lite';
    if (!query.trim()) {
      setState({ kind: 'idle' });
      return;
    }
    let cancelled = false;
    setState({ kind: 'loading' });
    searchSongs(query).then(
      (songs) => !cancelled && setState({ kind: 'loaded', songs }),
      (e) => {
        reportError(e, 'create.search');
        if (!cancelled) setState({ kind: 'error' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [query]);

  return (
    <section class="create-start">
      <h1>Create tab</h1>
      {account.ready && !account.user && <SignInToSubmit />}
      <p class="hint">
        Step 1: pick the song. To start from an existing tab’s content, open that tab and choose <strong>New version</strong>.
      </p>
      <form
        class="search-box"
        role="search"
        onSubmit={(e) => {
          e.preventDefault();
          if (text.trim()) navigate(`/create?q=${encodeURIComponent(text.trim())}`);
        }}
      >
        <input
          type="search"
          value={text}
          placeholder="Song or artist"
          aria-label="Song or artist"
          autoComplete="off"
          autoFocus
          onInput={(e) => setText(e.currentTarget.value)}
        />
        <button type="submit">Search</button>
      </form>
      {state.kind === 'loading' && <p class="status">Searching…</p>}
      {state.kind === 'error' && <p class="status error">Search failed. Check your connection and try again.</p>}
      {state.kind === 'loaded' && state.songs.length === 0 && <p class="status">No songs found for “{query}”.</p>}
      {state.kind === 'loaded' && state.songs.length > 0 && <SongList songs={state.songs} href={(song) => createTabUrl(song.id)} />}
      <p class="create-song-link">
        Song doesn’t exist yet? <a href={createSongUrl(query)}>Create a new song</a>
      </p>
    </section>
  );
}
