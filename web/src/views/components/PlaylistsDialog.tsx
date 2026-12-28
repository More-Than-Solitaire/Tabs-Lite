import { useEffect, useRef, useState } from 'preact/hooks';
import { useShareLinks } from '../../account/sharing';
import { changePlaylists, MAX_PLAYLIST_TITLE_LENGTH, sortPlaylists, type Playlist } from '../../model/playlists';
import { updateLibrary, useLibrary } from '../../store/library';
import { songCount } from '../text';
import { Modal } from './Modal';
import { showSnackbar } from './Snackbar';

/** What a playlist is called in a message */
const titleOf = (playlist: Playlist) => playlist.title || 'Untitled playlist';

/** A tab to put in playlists */
export interface SongToAdd {
  tabId: string;
  /** How many semitones it's transposed by */
  transpose: number;
  /** Private tabs can't go in a playlist shared with a link, which anyone can open */
  isPrivate: boolean;
}

/** A row of a checklist: a checkbox, dashed while only `some` of the songs have it */
function CheckRow({ label, detail, checked, some, disabled, onChange }: { label: string; detail: string; checked: boolean; some: boolean; disabled: boolean; onChange: (checked: boolean) => void }) {
  const box = useRef<HTMLInputElement>(null);
  // there's no attribute for it
  useEffect(() => void (box.current && (box.current.indeterminate = some)), [some]);
  return (
    <label class="check-row">
      <input ref={box} type="checkbox" checked={checked} disabled={disabled} onChange={(e) => onChange(e.currentTarget.checked)} />
      <span>
        {label}
        <small>{detail}</small>
      </span>
    </label>
  );
}

/**
 * A checklist of the user's playlists showing which have the `songs`, to put them in and take them out of. Nothing changes until
 * Done, after which `onChanged` is called. A dash left alone stays as it is.
 */
export function PlaylistsDialog({ songs, onChanged, onClose }: { songs: SongToAdd[]; onChanged?: () => void; onClose: () => void }) {
  const library = useLibrary();
  const playlists = sortPlaylists(library.playlists, 'dateModified');
  const linkShared = useShareLinks();
  /** What the user ticked and unticked, by the playlist's ID */
  const [changes, setChanges] = useState<ReadonlyMap<string, boolean>>(new Map());
  const [newTitle, setNewTitle] = useState('');
  const newField = useRef<HTMLInputElement>(null);
  // a dialog that's still opening moves focus itself, so it waits for that
  useEffect(() => void (!library.playlists.length && setTimeout(() => newField.current?.focus())), []);

  /** The songs that can go in `playlist` */
  const allowedIn = (playlist: Playlist) => (linkShared.has(playlist.id) ? songs.filter((s) => !s.isPrivate) : songs);
  /** How many of the songs are in `playlist` */
  const countIn = (playlist: Playlist) => songs.filter((s) => playlist.entries.some((e) => e.tabId === s.tabId)).length;

  const done = () => {
    const add = playlists.filter((p) => changes.get(p.id) === true && countIn(p) < songs.length);
    const remove = playlists.filter((p) => changes.get(p.id) === false && countIn(p) > 0);
    const title = newTitle.trim();
    onClose();
    if (!add.length && !remove.length && !title) return;
    let undo: ReturnType<typeof changePlaylists>['undo'] | undefined;
    updateLibrary((lib) => {
      const changed = changePlaylists(lib, songs, { add: add.map((p) => ({ id: p.id, songs: allowedIn(p) })), remove: remove.map((p) => p.id), newTitle: title });
      undo = changed.undo;
      return changed.library;
    });
    onChanged?.();
    const added = [...add.map(titleOf), ...(title ? [title] : [])];
    const message =
      added.length === 1 && !remove.length ? `Added to ${added[0]}` : remove.length === 1 && !added.length ? `Removed from ${titleOf(remove[0])}` : 'Playlists updated';
    const leftOut = add.some((p) => allowedIn(p).length < songs.length);
    showSnackbar(leftOut ? `${message}, except private tabs: anyone with its link could see them` : message, {
      label: 'Undo',
      run: () => undo && updateLibrary(undo),
    });
  };

  return (
    <Modal title="Playlists" onClose={onClose}>
      <form
        class="checklist"
        onSubmit={(e) => {
          e.preventDefault();
          done();
        }}
      >
        <input
          ref={newField}
          type="text"
          aria-label="New playlist name"
          placeholder="New playlist name"
          value={newTitle}
          maxLength={MAX_PLAYLIST_TITLE_LENGTH}
          onInput={(e) => setNewTitle(e.currentTarget.value)}
        />
        {playlists.length > 0 && (
          <div class="check-list">
            {playlists.map((p) => {
              const count = countIn(p);
              const change = changes.get(p.id);
              const blocked = count === 0 && !allowedIn(p).length;
              return (
                <CheckRow
                  key={p.id}
                  label={titleOf(p)}
                  detail={blocked ? "Shared with a link that anyone can open, so private tabs can't be added. Invite people to it instead." : songCount(p.entries.length)}
                  checked={change ?? count === songs.length}
                  some={change === undefined && count > 0 && count < songs.length}
                  disabled={blocked}
                  onChange={(checked) => setChanges(new Map(changes).set(p.id, checked))}
                />
              );
            })}
          </div>
        )}
        <div class="actions checklist-actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary">
            Done
          </button>
        </div>
      </form>
    </Modal>
  );
}
