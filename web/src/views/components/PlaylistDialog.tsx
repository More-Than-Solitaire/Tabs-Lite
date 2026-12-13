import { useState } from 'preact/hooks';
import { MAX_PLAYLIST_DESCRIPTION_LENGTH, MAX_PLAYLIST_TITLE_LENGTH } from '../../model/playlists';
import { Modal } from './Modal';

/** The name and description of a new playlist, or of an existing one (`initial`) to edit. */
export function PlaylistDialog({
  heading,
  initial,
  onSave,
  onClose,
}: {
  heading: string;
  initial?: { title: string; description: string };
  onSave: (title: string, description: string) => void;
  onClose: () => void;
}) {
  const [title, setTitle] = useState(initial?.title ?? '');
  const [description, setDescription] = useState(initial?.description ?? '');
  return (
    <Modal title={heading} onClose={onClose}>
      <form
        class="stack"
        onSubmit={(e) => {
          e.preventDefault();
          onSave(title, description);
          onClose();
        }}
      >
        <label>
          Name
          <input
            type="text"
            value={title}
            required
            maxLength={MAX_PLAYLIST_TITLE_LENGTH}
            autoFocus
            onInput={(e) => setTitle(e.currentTarget.value)}
          />
        </label>
        <label>
          Description
          <textarea value={description} rows={3} maxLength={MAX_PLAYLIST_DESCRIPTION_LENGTH} onInput={(e) => setDescription(e.currentTarget.value)} />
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
