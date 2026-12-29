import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { fetchMyNote, saveMyNote } from '../../data/notes';
import { MAX_NOTE_LENGTH, normalizeNote, noteOffer, type NoteLoad } from '../../model/note';
import { useBackToClose } from '../../router';
import { useTagsByTab } from '../../store/tags';
import { Icon } from './Icon';
import { SignInLink } from './SignInLink';
import { showSnackbar } from './Snackbar';
import { tagStyle } from './TagChips';
import { useKeyboardInset } from './useKeyboardInset';

/** How long browsers can take to scroll to a field themselves after the keyboard opens, in ms */
const KEYBOARD_SETTLED_MS = 300;
/** The space kept between the note's box and the keyboard, in px */
const KEYBOARD_GAP = 8;

/**
 * The signed in user's private note on the tab, and its editor's text. Like ratings, any signed in user can write one
 * (not just Pro); the app shows the same note.
 */
export function useTabNote(tabId: string) {
  const { ready, user } = useAccount();
  const uid = user?.uid ?? null;
  const [load, setLoad] = useState<NoteLoad>({ state: 'loading' });
  const [draft, setDraft] = useState<string | null>(null); // the editor's text while it's open
  const [error, setError] = useState('');
  // Loading again after it failed
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    setLoad({ state: 'loading' });
    setDraft(null);
    setError('');
    if (!uid) return;
    let cancelled = false;
    fetchMyNote(uid, tabId).then(
      (note) => !cancelled && setLoad({ state: 'loaded', note }),
      (e: unknown) => {
        console.warn("Couldn't load your note", e);
        // not "no note": one may be there, which a new note would replace
        if (!cancelled) setLoad({ state: 'failed' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [uid, tabId, attempt]);

  const note = load.state === 'loaded' ? load.note : null;

  const save = async (text: string) => {
    // only once the note has loaded, so it isn't replaced unseen
    if (!uid || load.state !== 'loaded') return;
    const previous = load.note;
    setLoad({ state: 'loaded', note: normalizeNote(text) });
    setDraft(null);
    setError('');
    try {
      const saved = await saveMyNote(uid, tabId, text);
      setLoad({ state: 'loaded', note: saved });
    } catch (e) {
      console.warn("Couldn't save the note", e);
      setLoad({ state: 'loaded', note: previous });
      // back to the editor with what was written, unless it was being deleted or they're already writing again
      if (normalizeNote(text) !== null) setDraft((current) => current ?? text);
      setError("Couldn't save your note. Please try again.");
    }
  };

  return {
    ready,
    signedIn: uid !== null,
    note,
    offer: noteOffer(load),
    /** The editor's text, or null while it's closed */
    draft: load.state === 'loaded' ? draft : null,
    setDraft,
    /** Closes the editor without saving, which can be undone if something was written */
    cancel: () => {
      setDraft(null);
      setError('');
      if (draft !== null && normalizeNote(draft) !== note) showSnackbar("Your note wasn't saved", { label: 'Undo', run: () => setDraft(draft) });
    },
    save: (text: string) => void save(text),
    /** Loads the note again after that failed */
    retry: () => setAttempt((n) => n + 1),
    error,
  };
}

/** The user's note on the tab and what can be done with it (`useTabNote`) */
export type TabNoteState = ReturnType<typeof useTabNote>;

/** The user's tags on the tab with chips to add a tag and a note, and under them the note, which opens to change it in the same place. */
export function TagsAndNote({ tabId, note: state, onTagsClick }: { tabId: string; note: TabNoteState; onTagsClick: () => void }) {
  const { ready, signedIn, note, offer, draft, setDraft, cancel, save, retry, error } = state;
  const tags = useTagsByTab().get(tabId) ?? [];
  const area = useRef<HTMLDivElement>(null);
  const writing = draft !== null;
  const wasWriting = useRef(false);
  // the editor takes the focus with it when it closes
  useLayoutEffect(() => {
    if (wasWriting.current && !writing && document.activeElement === document.body) {
      area.current?.querySelector<HTMLElement>('[data-opens-note]')?.focus({ preventScroll: true });
    }
    wasWriting.current = writing;
  }, [writing]);

  return (
    <div class="tags-and-note" ref={area}>
      <div class="tab-chips">
        {tags.map((tag) => (
          <button key={tag.id} type="button" class="tab-chip" aria-haspopup="dialog" title="Change tags" onClick={onTagsClick}>
            <span class="visually-hidden">Tag: </span>
            <span class="tag-label tag-colors" style={tagStyle(tag.color)} dir="auto">
              {tag.name}
            </span>
          </button>
        ))}
        {/* one item of the row, so the note chip never wraps to a line of its own */}
        <span class="add-chips">
          <button type="button" class="tab-chip" aria-label="Add tag" aria-haspopup="dialog" onClick={onTagsClick}>
            <span class="tag-label">
              <Icon name="add" />
              Tag
            </span>
          </button>
          {ready && !signedIn && (
            <SignInLink class="tab-chip">
              <span class="tag-label">
                <Icon name="note" />
                Note
              </span>
              <span class="visually-hidden"> (sign in to add one)</span>
            </SignInLink>
          )}
          {signedIn && offer === 'add' && !writing && (
            <button type="button" class="tab-chip" aria-label="Add note" data-opens-note onClick={() => setDraft('')}>
              <span class="tag-label">
                <Icon name="note" />
                Note
              </span>
            </button>
          )}
        </span>
      </div>
      {draft !== null ? (
        <NoteEditor draft={draft} hasNote={note !== null} error={error} onInput={setDraft} onSave={save} onCancel={cancel} />
      ) : (
        <>
          {note !== null && (
            <button type="button" class="tab-note-card" title="Change your note" data-opens-note onClick={() => setDraft(note)}>
              <Icon name="note" />
              <span class="visually-hidden">Your note: </span>
              <span class="text">{note}</span>
            </button>
          )}
          {signedIn && offer === 'retry' && (
            <div class="tab-note">
              <span class="status error">Couldn't load your note.</span>
              <button type="button" onClick={retry}>
                Try again
              </button>
            </div>
          )}
          {error && <p class="tab-note status error">{error}</p>}
        </>
      )}
    </div>
  );
}

/** The box the user writes their note on the tab in. `draft` is what's written so far, and `hasNote` whether there's one saved to delete. */
function NoteEditor({
  draft,
  hasNote,
  error,
  onInput,
  onSave,
  onCancel,
}: {
  draft: string;
  hasNote: boolean;
  /** Why it couldn't be saved, or '' */
  error: string;
  onInput: (text: string) => void;
  /** Called with '' to delete the note */
  onSave: (text: string) => void;
  onCancel: () => void;
}) {
  const form = useRef<HTMLFormElement>(null);
  const field = useRef<HTMLTextAreaElement>(null);
  /** The tab's page, which gets the keyboard's height to leave room to scroll the box above it */
  const page = useRef<HTMLElement | null>(null);
  useBackToClose(true, onCancel);
  // a layout effect, as iOS only opens the keyboard for a focus that comes with the tap
  useLayoutEffect(() => {
    page.current = form.current?.closest('article') ?? null;
    field.current?.focus();
    field.current?.setSelectionRange(draft.length, draft.length);
  }, []);

  /** Scrolls the box and its buttons above the on-screen keyboard; browsers only do so for the line being written */
  const keepInSight = () => {
    const viewport = window.visualViewport;
    if (!form.current || !viewport) return;
    const hidden = form.current.getBoundingClientRect().bottom + KEYBOARD_GAP - viewport.offsetTop - viewport.height;
    if (hidden > 0) window.scrollBy({ top: hidden, behavior: 'instant' });
  };
  /** The height the keyboard left when the box was last kept in sight for it, and what does so again once the screen is still */
  const keyboard = useRef<{ left: number; settling?: number }>({ left: 0 });
  useKeyboardInset(page, () => {
    const left = window.visualViewport?.height ?? 0;
    const { current } = keyboard;
    if (left === current.left) return; // the user is scrolling, maybe away from the box
    current.left = left;
    keepInSight();
    window.clearTimeout(current.settling);
    current.settling = window.setTimeout(keepInSight, KEYBOARD_SETTLED_MS);
  });
  useEffect(() => () => window.clearTimeout(keyboard.current.settling), []);
  // it grows with what's written, or with why it wasn't saved
  useEffect(keepInSight, [draft, error]);

  return (
    <form
      ref={form}
      class="tab-note note-editor"
      onSubmit={(e) => {
        e.preventDefault();
        onSave(draft);
      }}
      onKeyDown={(e) => {
        if (e.key !== 'Escape' || e.isComposing) return;
        e.preventDefault();
        onCancel();
      }}
    >
      <textarea
        ref={field}
        id="tab-note-text"
        aria-label="Your note"
        rows={3}
        maxLength={MAX_NOTE_LENGTH}
        placeholder="Only you can see this note"
        value={draft}
        onInput={(e) => onInput(e.currentTarget.value)}
      />
      {error && <p class="status error">{error}</p>}
      <div class="actions">
        {hasNote && (
          <button type="button" onClick={() => onSave('')}>
            Delete
          </button>
        )}
        <button type="button" onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" class="primary">
          Save
        </button>
      </div>
    </form>
  );
}
