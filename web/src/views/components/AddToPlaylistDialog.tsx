import { useState } from 'preact/hooks';
import { useShareLinks } from '../../account/sharing';
import { appendEntries, createPlaylist, deletePlaylist, MAX_PLAYLIST_TITLE_LENGTH, removeAdded, updatePlaylist, type Playlist } from '../../model/playlists';
import { updateLibrary, useLibrary } from '../../store/library';
import { ActionRow } from './ActionRow';
import { Modal } from './Modal';
import { showSnackbar } from './Snackbar';
import { songCount } from '../text';

/** What a playlist is called in a message */
const titleOf = (playlist: Playlist) => playlist.title || 'Untitled playlist';

/** A tab to add to a playlist */
export interface SongToAdd {
  tabId: string;
  /** How many semitones it's transposed by */
  transpose: number;
  /** Private tabs can't go in a playlist shared with a link, which anyone can open */
  isPrivate: boolean;
}

/** Adds the tabs to `playlist` and offers to undo it, which also deletes the playlist if it was made for this (`isNew`). `leftOut` is whether some couldn't be added. */
function addSongs(playlist: Playlist, songs: SongToAdd[], isNew: boolean, leftOut = false) {
  const now = Date.now();
  const tabIds = songs.map((s) => s.tabId);
  updateLibrary((lib) => updatePlaylist(lib, playlist.id, (p) => appendEntries(p, songs, false, now)));
  const message = `Added to ${titleOf(playlist)}`;
  showSnackbar(leftOut ? `${message}, except private tabs: anyone with its link could see them` : message, {
    label: 'Undo',
    run: () => updateLibrary((lib) => (isNew ? deletePlaylist(lib, playlist.id) : updatePlaylist(lib, playlist.id, (p) => removeAdded(p, tabIds, now)))),
  });
}

/**
 * Adds tabs to the playlist tapped, or to a new one named here. `excludedId` is a playlist not to offer, and `onPicked`
 * is called once a playlist was chosen.
 */
export function AddToPlaylistDialog({
  songs,
  excludedId,
  onPicked,
  onClose,
}: {
  songs: SongToAdd[];
  excludedId?: string;
  onPicked?: () => void;
  onClose: () => void;
}) {
  const library = useLibrary();
  const playlists = library.playlists.filter((p) => p.id !== excludedId);
  const linkShared = useShareLinks();
  const [naming, setNaming] = useState(playlists.length === 0);
  const [newTitle, setNewTitle] = useState('');

  /** The songs that can go in `playlist` */
  const allowedIn = (playlist: Playlist) => (linkShared.has(playlist.id) ? songs.filter((s) => !s.isPrivate) : songs);
  /** Whether every song is in `playlist` already */
  const allIn = (playlist: Playlist) => songs.every((s) => playlist.entries.some((e) => e.tabId === s.tabId));

  const pick = (playlist: Playlist) => {
    const allowed = allowedIn(playlist);
    const add = () => addSongs(playlist, allowed, false, allowed.length < songs.length);
    onClose();
    onPicked?.();
    if (allIn(playlist)) showSnackbar(`Already in ${titleOf(playlist)}`, { label: 'Add again', run: add });
    else add();
  };
  const create = () => {
    let created: Playlist | undefined;
    updateLibrary((lib) => {
      const [library, playlist] = createPlaylist(lib, newTitle);
      created = playlist;
      return library;
    });
    onClose();
    onPicked?.();
    if (created) addSongs(created, songs, true);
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
            const here = allIn(p);
            const blocked = allowedIn(p).length === 0;
            return (
              <ActionRow
                key={p.id}
                icon={here ? 'check' : 'playlist'}
                disabled={blocked}
                detail={blocked ? "Shared with a link that anyone can open, so private tabs can't be added. Invite people to it instead." : here ? `${songs.length > 1 ? 'All already in it' : 'Already in it'} · ${count}` : count}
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
