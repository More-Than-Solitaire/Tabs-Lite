import { useRef, useState } from 'preact/hooks';
import { ShareButton } from './components/ShareButton';
import { createPlaylist, importPlaylistFile, parsePlaylistFile, type Playlist } from '../model/playlists';
import { navigate } from '../router';
import { getLibrary, updateLibrary, useLibrary } from '../store/library';
import { exportLibrary } from './components/exportLibrary';
import { LibraryBanner, useLocalOnlyGuard } from './components/LocalOnly';
import { PlaylistDialog } from './components/PlaylistDialog';
import { useTitle } from './components/useTitle';
import { playlistUrl } from './routes';

export function PlaylistsPage() {
  const library = useLibrary();
  const [creating, setCreating] = useState(false);
  const [message, setMessage] = useState<{ text: string; error?: boolean } | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const localOnly = useLocalOnlyGuard();

  useTitle('Playlists');

  const importFile = async (file: File) => {
    try {
      const parsed = parsePlaylistFile(await file.text());
      const before = getLibrary();
      const after = updateLibrary((lib) => importPlaylistFile(lib, parsed));
      const playlists = after.playlists.length - before.playlists.length;
      const favorites = after.favorites.entries.length - before.favorites.entries.length;
      setMessage({ text: `Imported ${playlists} playlists and ${favorites} new favorites.` });
    } catch (e) {
      setMessage({ text: e instanceof Error ? e.message : String(e), error: true });
    }
  };

  return (
    <section>
      <div class="page-title">
        <h1>Playlists</h1>
        <div class="actions">
          <button type="button" class="primary" onClick={() => localOnly.guard(() => setCreating(true))}>
            New playlist
          </button>
          <button type="button" onClick={() => localOnly.guard(() => fileInput.current?.click())}>
            Import
          </button>
          <button type="button" onClick={() => exportLibrary()}>
            Export
          </button>
          <input
            ref={fileInput}
            type="file"
            accept="application/json,.json"
            hidden
            onChange={(e) => {
              const file = e.currentTarget.files?.[0];
              if (file) importFile(file);
              e.currentTarget.value = '';
            }}
          />
        </div>
      </div>
      <LibraryBanner />
      <p class="hint">Export and import use the same file as the Android app's Import/Export, so you can move playlists between your phone and the web.</p>
      {message && <p class={message.error ? 'status error' : 'status'}>{message.text}</p>}

      <ul class="song-list">
        {[...library.playlists]
          .sort((a, b) => a.title.localeCompare(b.title))
          .map((p) => (
            <PlaylistRow key={p.id} playlist={p} />
          ))}
      </ul>
      {library.playlists.length === 0 && <p class="status">No playlists yet. Create one, or add a tab to a playlist from the tab page.</p>}

      {creating && (
        <PlaylistDialog
          heading="New playlist"
          onClose={() => setCreating(false)}
          onSave={(title, description) => {
            const [withPlaylist, playlist] = createPlaylist(getLibrary(), title, description);
            updateLibrary(() => withPlaylist);
            navigate(playlistUrl(playlist.id));
          }}
        />
      )}
      {localOnly.dialog}
    </section>
  );
}

function PlaylistRow({ playlist }: { playlist: Playlist }) {
  const count = playlist.entries.length;
  return (
    <li>
      <a href={playlistUrl(playlist.id)}>
        <span class="song-name">{playlist.title || 'Untitled playlist'}</span>
        {playlist.description && <span class="song-artist">{playlist.description}</span>}
      </a>
      <span class="song-meta">{count === 1 ? '1 tab' : `${count} tabs`}</span>
      <ShareButton playlistId={playlist.id} title={playlist.title} compact />
    </li>
  );
}
