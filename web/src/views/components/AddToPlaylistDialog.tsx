import { useState } from 'preact/hooks';
import { useShareLinks } from '../../account/sharing';
import { appendEntry, createPlaylist, deletePlaylist, MAX_PLAYLIST_TITLE_LENGTH, updatePlaylist, type Playlist } from '../../model/playlists';
import { updateLibrary, useLibrary } from '../../store/library';
import { ActionRow } from './ActionRow';
import { Modal } from './Modal';
import { showSnackbar } from './Snackbar';
import { songCount } from '../text';

/** What a playlist is called in a message */
const titleOf = (playlist: Playlist) => playlist.title || 'Untitled playlist';

/** Adds the tab to `playlist` and offers to undo it, which also deletes the playlist if it was made for this (`isNew`). */
function addTab(playlist: Playlist, tabId: string, transpose: number, isNew: boolean) {
  const now = Date.now();
  updateLibrary((lib) => updatePlaylist(lib, playlist.id, (p) => appendEntry(p, tabId, transpose, now)));
  showSnackbar(`Added to ${titleOf(playlist)}`, {
    label: 'Undo',
    run: () =>
      updateLibrary((lib) =>
        isNew
          ? deletePlaylist(lib, playlist.id)
          : updatePlaylist(lib, playlist.id, (p) => ({
              ...p,
              entries: p.entries.filter((e) => e.tabId !== tabId || e.dateAdded !== now),
              dateModified: Date.now(),
            })),
      ),
  });
}

/**
 * Adds a tab to the playlist tapped, or to a new one named here. A private tab can't go in a playlist shared with a
 * link, which anyone can open.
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
  const { playlists } = useLibrary();
  const linkShared = useShareLinks();
  const [naming, setNaming] = useState(playlists.length === 0);
  const [newTitle, setNewTitle] = useState('');

  const pick = (playlist: Playlist) => {
    onClose();
    if (playlist.entries.some((e) => e.tabId === tabId)) {
      showSnackbar(`Already in ${titleOf(playlist)}`, { label: 'Add again', run: () => addTab(playlist, tabId, transpose, false) });
    } else addTab(playlist, tabId, transpose, false);
  };
  const create = () => {
    let created: Playlist | undefined;
    updateLibrary((lib) => {
      const [library, playlist] = createPlaylist(lib, newTitle);
      created = playlist;
      return library;
    });
    onClose();
    if (created) addTab(created, tabId, transpose, true);
  };

  return (
    <Modal title="Add to playlist" onClose={onClose}>
      {naming ? (
        <form
          class="name-row"
          onSubmit={(e) => {
            e.preventDefault();
            create();
          }}
        >
          <input
            type="text"
            aria-label="New playlist name"
            placeholder="New playlist name"
            value={newTitle}
            required
            maxLength={MAX_PLAYLIST_TITLE_LENGTH}
            // focused as it's put on the page, whether that's as the dialog opens or later
            ref={focusOnce}
            onInput={(e) => setNewTitle(e.currentTarget.value)}
          />
          <button type="submit" class="primary">
            Create
          </button>
        </form>
      ) : (
        <div class="action-list">
          <ActionRow icon="add" onClick={() => setNaming(true)}>
            <strong>New playlist</strong>
          </ActionRow>
        </div>
      )}
      {playlists.length > 0 && (
        <div class="action-list ruled">
          {playlists.map((p) => {
            const count = songCount(p.entries.length);
            const here = p.entries.some((e) => e.tabId === tabId);
            const blocked = isPrivate && linkShared.has(p.id);
            return (
              <ActionRow
                key={p.id}
                icon={here ? 'check' : 'playlist'}
                disabled={blocked}
                detail={blocked ? "Shared with a link that anyone can open, so private tabs can't be added. Invite people to it instead." : here ? `Already in it · ${count}` : count}
                onClick={() => pick(p)}
              >
                {titleOf(p)}
              </ActionRow>
            );
          })}
        </div>
      )}
    </Modal>
  );
}

/** Focuses a field when it's put on the page. A dialog that's still opening moves focus itself, so it waits for that. */
const focusOnce = (field: HTMLInputElement | null) => void (field && setTimeout(() => field.focus()));
