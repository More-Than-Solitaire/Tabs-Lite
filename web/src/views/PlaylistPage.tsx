import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { useAccount } from '../account/account';
import { sharePlaylist, ShareError, stopSharing, useShareLink } from '../account/sharing';
import { fetchTabs, type Tab } from '../data/tabs';
import { deletePlaylist, FAVORITES_ID, getPlaylist, moveEntry, removeEntry, updatePlaylist, type PlaylistEntry } from '../model/playlists';
import { navigate } from '../router';
import { updateLibrary, useLibrary } from '../store/library';
import { loadPreferences, updatePreferences, type SortBy } from '../store/settings';
import { CreatePlaylistDialog } from './PlaylistsPage';
import { occurrenceKeys } from '../model/reorder';
import { Modal } from './components/Modal';
import { useDragReorder } from './components/useDragReorder';

/** Favorites (`/favorites`) or one playlist (`/playlist/:id`). */
export function PlaylistPage({ playlistId }: { playlistId: string }) {
  const library = useLibrary();
  const playlist = getPlaylist(library, playlistId);
  const isFavorites = playlistId === FAVORITES_ID;
  const [tabs, setTabs] = useState<Map<string, Tab> | null>(null);
  const [error, setError] = useState(false);
  const [editing, setEditing] = useState(false);
  const [sortBy, setSortBy] = useState<SortBy>(() => loadPreferences().favoritesSort);

  const ids = useMemo(() => playlist?.entries.map((e) => e.tabId) ?? [], [playlist]);
  const idKey = ids.join(',');
  const listRef = useRef<HTMLOListElement>(null);
  const reorder = useDragReorder(listRef, ids.length, (from, to) =>
    updateLibrary((lib) => updatePlaylist(lib, playlistId, (p) => moveEntry(p, from, to))),
  );

  useEffect(() => {
    document.title = `${isFavorites ? 'Favorites' : playlist?.title || 'Playlist'} · Tabs Lite`;
  }, [isFavorites, playlist?.title]);

  useEffect(() => {
    let cancelled = false;
    setError(false);
    fetchTabs(ids).then(
      (result) => !cancelled && setTabs(result),
      (e) => {
        console.error(e);
        if (!cancelled) setError(true);
      },
    );
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [idKey]);

  if (!playlist) {
    return (
      <section>
        <p class="status">This playlist doesn't exist on this browser.</p>
        <a href="/playlists">All playlists</a>
      </section>
    );
  }

  // Favorites can be sorted like the app's Favorites tab; playlists keep their own order.
  const keys = occurrenceKeys(ids);
  const rows = playlist.entries.map((entry, index) => ({ entry, index, key: keys[index], tab: tabs?.get(entry.tabId) }));
  if (isFavorites) {
    const name = (r: (typeof rows)[number]) => (sortBy === 'artistName' ? r.tab?.artistName : r.tab?.songName) ?? '';
    rows.sort((a, b) => (sortBy === 'dateAdded' ? b.entry.dateAdded - a.entry.dateAdded : name(a).localeCompare(name(b))));
  }

  const edit = (change: Parameters<typeof updatePlaylist>[2]) => updateLibrary((lib) => updatePlaylist(lib, playlistId, change));
  const query = (index: number) => `?playlist=${encodeURIComponent(playlistId)}&i=${index}`;

  return (
    <section>
      <div class="page-title">
        <h1>{isFavorites ? 'Favorites' : playlist.title || 'Untitled playlist'}</h1>
        <div class="actions">
          {rows.length > 0 && (
            <a class="button primary" href={`/tab/${encodeURIComponent(rows[0].entry.tabId)}${query(rows[0].index)}`}>
              ▶ Play
            </a>
          )}
          {isFavorites ? (
            <label class="inline">
              Sort{' '}
              <select
                value={sortBy}
                onChange={(e) => {
                  const value = e.currentTarget.value as SortBy;
                  setSortBy(value);
                  updatePreferences({ favoritesSort: value });
                }}
              >
                <option value="dateAdded">Date added</option>
                <option value="songName">Song name</option>
                <option value="artistName">Artist</option>
              </select>
            </label>
          ) : (
            <>
              <ShareButton playlistId={playlistId} title={playlist.title} />
              <button type="button" onClick={() => setEditing(true)}>
                Edit
              </button>
              <button
                type="button"
                onClick={() => {
                  if (confirm(`Delete the playlist "${playlist.title}"? This can't be undone.`)) {
                    updateLibrary((lib) => deletePlaylist(lib, playlistId));
                    navigate('/playlists', true);
                  }
                }}
              >
                Delete
              </button>
            </>
          )}
        </div>
      </div>
      {playlist.description && <p class="description">{playlist.description}</p>}
      {error && <p class="status error">Couldn't load some tab details. Check your connection.</p>}
      {rows.length === 0 && (
        <p class="status">
          {isFavorites ? 'No favorites yet. Tap ☆ on a tab to add it here.' : 'This playlist is empty. Add tabs from the tab page.'}
        </p>
      )}

      <ol ref={listRef} class={`song-list entry-list${reorder.drag ? ' reordering' : ''}`}>
        {rows.map(({ entry, index, key, tab }) => (
          <EntryRow
            key={key}
            entry={entry}
            tab={tab}
            loading={!tabs}
            href={`/tab/${encodeURIComponent(entry.tabId)}${query(index)}`}
            onRemove={() => edit((p) => removeEntry(p, index))}
            dragging={reorder.drag?.from === index}
            style={reorder.itemStyle(index)}
            handle={isFavorites || rows.length < 2 ? undefined : reorder.handleProps(index)}
          />
        ))}
      </ol>
      <p class="visually-hidden" aria-live="polite">
        {reorder.announcement}
      </p>

      {editing && (
        <CreatePlaylistDialog
          heading="Edit playlist"
          initial={{ title: playlist.title, description: playlist.description }}
          onClose={() => setEditing(false)}
          onCreate={(title, description) => edit((p) => ({ ...p, title: title.trim(), description: description.trim(), dateModified: Date.now() }))}
        />
      )}
    </section>
  );
}

function EntryRow({
  entry,
  tab,
  loading,
  href,
  onRemove,
  dragging,
  style,
  handle,
}: {
  entry: PlaylistEntry;
  tab?: Tab;
  loading: boolean;
  href: string;
  onRemove: () => void;
  dragging: boolean;
  style?: { transform: string };
  /** Props for the drag handle; without them the row can't be moved (Favorites are sorted instead). */
  handle?: ReturnType<ReturnType<typeof useDragReorder>['handleProps']>;
}) {
  const transpose = entry.transpose ? ` · ${entry.transpose > 0 ? '+' : ''}${entry.transpose}` : '';
  const name = tab?.songName ?? (loading ? 'Loading…' : entry.tabId);
  return (
    <li class={dragging ? 'dragging' : undefined} style={style}>
      {handle && (
        <button type="button" class="icon-button drag-handle" aria-label={`Reorder ${name}`} title="Drag to reorder, or use the arrow keys" {...handle}>
          <svg viewBox="160 280 640 400" width="20" height="20" aria-hidden="true">
            <path fill="currentColor" d="M160 600v-80h640v80H160Zm0-160v-80h640v80H160Z" />
          </svg>
        </button>
      )}
      <a href={href}>
        <span class="song-name">{name}</span>
        {tab && <span class="song-artist">{tab.artistName}</span>}
        {tab && (
          <span class="song-meta">
            {tab.type}
            {tab.version > 1 ? ` · ver ${tab.version}` : ''}
            {transpose}
          </span>
        )}
      </a>
      <span class="row-actions">
        <button
          type="button"
          class="icon-button"
          aria-label="Remove"
          onClick={() => confirm(`Remove ${tab?.songName ?? 'this tab'}?`) && onRemove()}
        >
          ✕
        </button>
      </span>
    </li>
  );
}

/** Shares a playlist with a link, like the app: Pro only, and the link follows later edits. */
function ShareButton({ playlistId, title }: { playlistId: string; title: string }) {
  const account = useAccount();
  const link = useShareLink(playlistId);
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const run = async (action: () => Promise<unknown>): Promise<boolean> => {
    setBusy(true);
    setError(null);
    try {
      await action();
      return true;
    } catch (e) {
      setError(e instanceof ShareError ? e.message : "Something went wrong. Try again.");
      return false;
    } finally {
      setBusy(false);
    }
  };

  const onClick = () => {
    setCopied(false);
    setError(null);
    if (!account.user || !account.isPlus) return navigate('/account');
    setOpen(true);
    if (!link) void run(() => sharePlaylist(playlistId));
  };

  const copy = async () => {
    if (!link) return;
    try {
      await navigator.clipboard.writeText(link);
      setCopied(true);
    } catch {
      setError("Couldn't copy the link. Select it and copy it instead.");
    }
  };

  return (
    <>
      <button
        type="button"
        onClick={onClick}
        title={link ? 'Shared with a link' : account.isPlus ? undefined : 'Sharing playlists is part of Tabs Lite Pro'}
      >
        {link ? '🔗 Shared' : 'Share'}
      </button>
      {open && (
        <Modal title="Shared playlist" onClose={() => setOpen(false)}>
          {link ? (
            <>
              <p>Anyone with this link can view this playlist and save a copy. The link shows your latest changes.</p>
              <p>
                <input class="share-link" type="text" readOnly value={link} onFocus={(e) => e.currentTarget.select()} aria-label="Link" />
              </p>
            </>
          ) : (
            <p class="status">{busy ? 'Sharing…' : ''}</p>
          )}
          {error && <p class="status error">{error}</p>}
          <div class="actions">
            {link && (
              <>
                <button type="button" class="primary" onClick={copy} disabled={busy}>
                  {copied ? 'Copied' : 'Copy link'}
                </button>
                {typeof navigator.share === 'function' && (
                  <button type="button" disabled={busy} onClick={() => navigator.share({ title, url: link }).catch(() => undefined)}>
                    Send link
                  </button>
                )}
                <button
                  type="button"
                  class="danger"
                  disabled={busy}
                  onClick={() => void run(() => stopSharing(playlistId)).then((ok) => ok && setOpen(false))}
                >
                  Stop sharing
                </button>
              </>
            )}
            {!link && !busy && error && (
              <button type="button" class="primary" onClick={() => void run(() => sharePlaylist(playlistId))}>
                Try again
              </button>
            )}
          </div>
        </Modal>
      )}
    </>
  );
}
