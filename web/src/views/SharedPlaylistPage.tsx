import { useEffect, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { doc, getDoc } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { isPlaylistId, parseShared, PLAYLISTS } from '../model/remotePlaylists';
import { copySharedPlaylist, type SharedPlaylist } from '../model/sharedPlaylist';
import { navigate } from '../router';
import { updateLibrary } from '../store/library';
import { useLocalOnlyGuard } from './components/LocalOnly';

type State = { kind: 'loading' } | { kind: 'missing' } | { kind: 'error' } | { kind: 'loaded'; playlist: SharedPlaylist };

/**
 * A playlist someone shared (/playlist/{shareId}). Anyone with the link can open it, signed in or
 * not; only sharing needs Pro.
 */
export function SharedPlaylistPage({ shareId }: { shareId: string }) {
  const [state, setState] = useState<State>({ kind: 'loading' });
  const localOnly = useLocalOnlyGuard();

  useEffect(() => {
    document.title = 'Shared playlist · Tabs Lite';
  }, []);

  useEffect(() => {
    let cancelled = false;
    if (!isPlaylistId(shareId)) {
      setState({ kind: 'missing' });
      return;
    }
    setState({ kind: 'loading' });
    getDoc(doc(db, PLAYLISTS, shareId)).then(
      (snap) => {
        if (cancelled) return;
        const playlist = snap.exists() ? parseShared(shareId, snap.data()) : null;
        if (!playlist) return setState({ kind: 'missing' });
        setState({ kind: 'loaded', playlist });
        document.title = `${playlist.title || 'Shared playlist'} · Tabs Lite`;
      },
      (e) => {
        // permission-denied: the playlist is private (no longer shared) or was deleted
        const missing = (e as { code?: string }).code === 'permission-denied';
        if (!missing) reportError(e, 'shared_playlist.load');
        if (!cancelled) setState({ kind: missing ? 'missing' : 'error' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [shareId]);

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
        <button type="button" class="primary" onClick={() => localOnly.guard(saveCopy)}>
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
      {localOnly.dialog}
    </section>
  );
}
