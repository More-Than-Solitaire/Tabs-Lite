/** Private per-tab notes. The app (TabRepository.normalizeNote) and the backend's rules use the same limit. */

/** The longest note the server accepts. */
export const MAX_NOTE_LENGTH = 2000;

/** `text` trimmed and cut to `MAX_NOTE_LENGTH` characters, or null if it's blank (which deletes the note). */
export function normalizeNote(text: string): string | null {
  const note = text.trim().slice(0, MAX_NOTE_LENGTH).trimEnd();
  return note === '' ? null : note;
}

/**
 * The user's note on a tab as far as it's known: still loading, couldn't be loaded, or loaded
 * (`note` null if they haven't written one). Until it's loaded, no note and a note that didn't load
 * look the same, so nothing offers writing one: saving would replace a note the user can't see.
 */
export type NoteLoad = { state: 'loading' } | { state: 'failed' } | { state: 'loaded'; note: string | null };

/** What the note area offers: wait for it, try loading it again, or add or edit the note. */
export function noteOffer(load: NoteLoad): 'wait' | 'retry' | 'add' | 'edit' {
  switch (load.state) {
    case 'loading':
      return 'wait';
    case 'failed':
      return 'retry';
    case 'loaded':
      return load.note === null ? 'add' : 'edit';
  }
}
