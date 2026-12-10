import { useState } from 'preact/hooks';
import { useShareLinks } from '../../account/sharing';
import { appendEntry, createPlaylist, updatePlaylist } from '../../model/playlists';
import { updateLibrary, useLibrary } from '../../store/library';
import { Modal } from './Modal';

/**
 * Adds a tab to an existing or new playlist, like the app's Add to playlist dialog. A private tab
 * can't go in a playlist shared with a link, which anyone can open.
 */
export function AddToPlaylistDialog({
  tabId,
  transpose,
  isPrivate = false,
  onClose,
}: {
  tabId: string;
  transpose: number;
  isPrivate?: boolean;
  onClose: () => void;
}) {
  const library = useLibrary();
  const linkShared = useShareLinks();
  const [selected, setSelected] = useState(library.playlists[0]?.id ?? '');
  const [newTitle, setNewTitle] = useState('');
  const [added, setAdded] = useState<string | null>(null);
  const creating = library.playlists.length === 0 || selected === '__new';
  const blockedHere = isPrivate && !creating && linkShared.has(selected);

  const add = () => {
    let playlistId = selected;
    let title = '';
    updateLibrary((lib) => {
      if (creating) {
        const [next, playlist] = createPlaylist(lib, newTitle || 'New playlist');
        playlistId = playlist.id;
        title = playlist.title;
        lib = next;
      } else {
        title = lib.playlists.find((p) => p.id === playlistId)?.title ?? '';
      }
      return updatePlaylist(lib, playlistId, (p) => appendEntry(p, tabId, transpose));
    });
    setAdded(title);
  };

  return (
    <Modal title="Add to playlist" onClose={onClose}>
      {added !== null ? (
        <>
          <p>Added to {added || 'the playlist'}.</p>
          <div class="actions">
            <a class="button" href="/playlists">
              Open playlists
            </a>
            <button type="button" onClick={onClose}>
              Done
            </button>
          </div>
        </>
      ) : (
        <form
          class="stack"
          onSubmit={(e) => {
            e.preventDefault();
            add();
          }}
        >
          {library.playlists.length > 0 && (
            <label>
              Playlist
              <select value={selected} onChange={(e) => setSelected(e.currentTarget.value)}>
                {library.playlists.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.title || 'Untitled playlist'}
                  </option>
                ))}
                <option value="__new">New playlist…</option>
              </select>
            </label>
          )}
          {blockedHere && (
            <p class="status error">
              This playlist is shared with a link that anyone can open, so private tabs can't be added to it. Invite people to it instead.
            </p>
          )}
          {creating && (
            <label>
              New playlist name
              <input type="text" value={newTitle} required maxLength={200} autoFocus onInput={(e) => setNewTitle(e.currentTarget.value)} />
            </label>
          )}
          <div class="actions">
            <button type="button" onClick={onClose}>
              Cancel
            </button>
            <button type="submit" class="primary" disabled={blockedHere}>
              Add
            </button>
          </div>
        </form>
      )}
    </Modal>
  );
}
