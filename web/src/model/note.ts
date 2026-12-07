/** Private per-tab notes. The app (TabRepository.normalizeNote) and the backend's rules use the same limit. */

/** The longest note the server accepts. */
export const MAX_NOTE_LENGTH = 2000;

/** `text` trimmed and cut to `MAX_NOTE_LENGTH` characters, or null if it's blank (which deletes the note). */
export function normalizeNote(text: string): string | null {
  const note = text.trim().slice(0, MAX_NOTE_LENGTH).trimEnd();
  return note === '' ? null : note;
}
