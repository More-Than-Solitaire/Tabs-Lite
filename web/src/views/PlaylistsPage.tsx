import { useEffect, useRef, useState } from 'preact/hooks';
import { useSharedSyncIds } from '../account/sharing';
import { createPlaylist, importPlaylistFile, parsePlaylistFile, toPlaylistFile, type Playlist } from '../model/playlists';
import { navigate } from '../router';
import { getLibrary, updateLibrary, useLibrary } from '../store/library';
import { Modal } from './components/Modal';

export function PlaylistsPage() {
  const library = useLibrary();
  const shared = useSharedSyncIds();
  const [creating, setCreating] = useState(false);
  const [message, setMessage] = useState<{ text: string; error?: boolean } | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);

  useEffect(() => {
    document.title = 'Playlists · Tabs Lite';
  }, []);

  const importFile = async (file: File) => {
    try {
      const parsed = parsePlaylistFile(await file.text());
      const before = getCounts();
      updateLibrary((lib) => importPlaylistFile(lib, parsed));
      const after = getCounts();
      setMessage({
        text: `Imported ${after.playlists - before.playlists} playlists and ${after.favorites - before.favorites} new favorites.`,
      });
    } catch (e) {
      setMessage({ text: e instanceof Error ? e.message : String(e), error: true });
    }
  };

  const getCounts = () => {
    const lib = getLibrary();
    return { playlists: lib.playlists.length, favorites: lib.favorites.entries.length };
  };

  return (
    <section>
      <div class="page-title">
        <h1>Playlists</h1>
        <div class="actions">
          <button type="button" class="primary" onClick={() => setCreating(true)}>
            New playlist
          </button>
          <button type="button" onClick={() => fileInput.current?.click()}>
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
      <p class="hint">
        Playlists are saved in this browser. Export and import use the same file as the Android app's Import/Export, so you
        can move them between your phone and the web.
      </p>
      {message && <p class={message.error ? 'status error' : 'status'}>{message.text}</p>}

      <ul class="song-list">
        <PlaylistRow playlist={library.favorites} title="Favorites" />
        {[...library.playlists]
          .sort((a, b) => a.title.localeCompare(b.title))
          .map((p) => (
            <PlaylistRow key={p.id} playlist={p} shared={shared.has(p.id)} />
          ))}
      </ul>
      {library.playlists.length === 0 && <p class="status">No playlists yet. Create one, or add a tab to a playlist from the tab page.</p>}

      {creating && (
        <CreatePlaylistDialog
          onClose={() => setCreating(false)}
          onCreate={(title, description) => {
            let id = '';
            updateLibrary((lib) => {
              const [next, playlist] = createPlaylist(lib, title, description);
              id = playlist.id;
              return next;
            });
            navigate(`/playlist/${id}`);
          }}
        />
      )}
    </section>
  );
}

function PlaylistRow({ playlist, title, shared }: { playlist: Playlist; title?: string; shared?: boolean }) {
  const count = playlist.entries.length;
  return (
    <li>
      <a href={`/playlist/${encodeURIComponent(playlist.id)}`}>
        <span class="song-name">{title ?? (playlist.title || 'Untitled playlist')}</span>
        {playlist.description && <span class="song-artist">{playlist.description}</span>}
      </a>
      <span class="song-meta">
        {shared && (
          <span class="shared-badge" title="Shared with a link">
            🔗 Shared
          </span>
        )}
        {count === 1 ? '1 tab' : `${count} tabs`}
      </span>
    </li>
  );
}

export function CreatePlaylistDialog({
  onClose,
  onCreate,
  initial,
  heading = 'New playlist',
}: {
  onClose: () => void;
  onCreate: (title: string, description: string) => void;
  initial?: { title: string; description: string };
  heading?: string;
}) {
  const [title, setTitle] = useState(initial?.title ?? '');
  const [description, setDescription] = useState(initial?.description ?? '');
  return (
    <Modal title={heading} onClose={onClose}>
      <form
        class="stack"
        onSubmit={(e) => {
          e.preventDefault();
          onCreate(title, description);
          onClose();
        }}
      >
        <label>
          Name
          <input type="text" value={title} required maxLength={200} autoFocus onInput={(e) => setTitle(e.currentTarget.value)} />
        </label>
        <label>
          Description
          <textarea value={description} rows={3} maxLength={2000} onInput={(e) => setDescription(e.currentTarget.value)} />
        </label>
        <div class="actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary">
            Save
          </button>
        </div>
      </form>
    </Modal>
  );
}

/** Downloads every playlist, including Favorites, in the app's file format. */
export function exportLibrary() {
  const file = toPlaylistFile(getLibrary());
  const blob = new Blob([JSON.stringify(file, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `tabslite-playlists-${new Date().toISOString().slice(0, 10)}.json`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
