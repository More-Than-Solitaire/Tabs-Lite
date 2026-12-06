import { useEffect, useState } from 'preact/hooks';
import { doc, getDoc } from 'firebase/firestore/lite';
import { useAccount } from '../account/account';
import { db } from '../firebase';
import { copySharedPlaylist, parseSharedPlaylist, type SharedPlaylist } from '../model/sharedPlaylist';
import { navigate } from '../router';
import { updateLibrary } from '../store/library';
import { PlusBenefits } from './AccountPage';

type State = { kind: 'loading' } | { kind: 'missing' } | { kind: 'error' } | { kind: 'loaded'; playlist: SharedPlaylist };

/**
 * A playlist someone shared from the app (/playlist/{shareId}). Like the app, viewing needs a
 * Plus account: the rules let any signed-in user read, and the client gates on Plus.
 */
export function SharedPlaylistPage({ shareId }: { shareId: string }) {
  const account = useAccount(true);
  const [state, setState] = useState<State>({ kind: 'loading' });
  const canView = account.ready && !!account.user && account.isPlus;

  useEffect(() => {
    document.title = 'Shared playlist · Tabs Lite';
  }, []);

  useEffect(() => {
    if (!canView) return;
    let cancelled = false;
    setState({ kind: 'loading' });
    getDoc(doc(db, 'sharedPlaylists', shareId)).then(
      (snap) => {
        if (cancelled) return;
        if (!snap.exists()) return setState({ kind: 'missing' });
        const playlist = parseSharedPlaylist(shareId, snap.data());
        setState({ kind: 'loaded', playlist });
        document.title = `${playlist.title || 'Shared playlist'} · Tabs Lite`;
      },
      (e) => {
        console.error(e);
        if (!cancelled) setState({ kind: (e as { code?: string }).code === 'permission-denied' ? 'missing' : 'error' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [shareId, canView]);

  if (!account.ready) return <p class="status">Loading…</p>;
  if (!account.user) {
    return (
      <section>
        <h1>Shared playlist</h1>
        <p>Sign in with a Tabs Lite Plus account to open playlists shared with you.</p>
        <a class="button primary" href="/account">
          Sign in
        </a>
      </section>
    );
  }
  if (!account.isPlus) {
    return (
      <section>
        <h1>Shared playlist</h1>
        <p>Opening shared playlists is a Tabs Lite Plus feature.</p>
        <PlusBenefits />
        <a class="button primary" href="/account">
          Get Tabs Lite Plus
        </a>
      </section>
    );
  }

  switch (state.kind) {
    case 'loading':
      return <p class="status">Loading…</p>;
    case 'missing':
      return <p class="status">This playlist is no longer shared.</p>;
    case 'error':
      return <p class="status error">Couldn't load this playlist. Check your connection and try again.</p>;
  }

  const { playlist } = state;
  const saveCopy = () => {
    let newId = '';
    updateLibrary((library) => {
      const [next, id] = copySharedPlaylist(library, playlist);
      newId = id;
      return next;
    });
    navigate(`/playlist/${encodeURIComponent(newId)}`);
  };

  return (
    <section class="playlist-page">
      <h1>{playlist.title || 'Shared playlist'}</h1>
      {playlist.description && <p>{playlist.description}</p>}
      <p class="hint">Shared playlist · {playlist.entries.length === 1 ? '1 song' : `${playlist.entries.length} songs`}</p>
      <div class="actions">
        <button type="button" class="primary" onClick={saveCopy}>
          Save a copy
        </button>
      </div>
      <ol class="song-list">
        {playlist.entries.map((entry, i) => (
          <li key={`${entry.tabId}-${i}`}>
            <a href={`/tab/${encodeURIComponent(entry.tabId)}`}>
              <span class="song-name">{entry.songName || entry.tabId}</span>
              <span class="song-artist">{entry.artistName}</span>
            </a>
            {entry.transpose !== 0 && <span class="song-meta">{entry.transpose > 0 ? `+${entry.transpose}` : entry.transpose} semitones</span>}
          </li>
        ))}
      </ol>
    </section>
  );
}
