import { parseCopied, storableCopied, type CopiedText } from '../model/editorContent';

/** The chords of the text copied last in any tab editor on this browser, in localStorage so other browser tabs can paste them */
const KEY = 'tabslite:copied-text';

/** The same, for when storage is full or disabled */
let latest: CopiedText | null = null;

/** Keeps `copied` for every editor to paste; null when what was copied last had no chords */
export function rememberCopied(copied: CopiedText | null): void {
  latest = copied;
  try {
    if (copied) localStorage.setItem(KEY, JSON.stringify(storableCopied(copied)));
    else localStorage.removeItem(KEY);
  } catch {
    // only this page can paste the chords then
  }
}

/** The text copied last, or null if it had no chords */
export function copiedText(): CopiedText | null {
  try {
    return parseCopied(JSON.parse(localStorage.getItem(KEY) ?? 'null'));
  } catch {
    return latest;
  }
}
