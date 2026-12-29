import { useEffect, useRef, useState } from 'preact/hooks';
import { editorShortcut, isApplePlatform } from '../../model/shortcuts';
import { sameDraft, type DraftSong, type TabDraft, type UnansweredTab } from '../../model/tabDraft';
import { guardNavigation, navigate, useAskBeforeBackLeavesSite } from '../../router';
import { reportError } from '../../sentry';
import { deleteSavedDraft, keepWorkingDraft, saveAnotherDraft, saveDraft, updateDraftUnanswered, type WorkingDraft } from '../../store/tabDrafts';
import type { Submission } from './ReviewTabDialog';
import { showSnackbar } from './Snackbar';

/** What's being written on the create page, as [useDraft] keeps it */
interface DraftSource {
  /** What the page is open for (`draftKey`) */
  pageKey: string;
  /** Where what's being written is kept for a reload */
  workingKey: string;
  /** What the page opened with, or null if it started without a draft */
  restored: WorkingDraft | null;
  /** Whether there can be several drafts for `pageKey`, so a new one is saved beside the others */
  severalPerPage: boolean;
  /** What's written now, which must stay the same object until it changes */
  draft: TabDraft;
  /** Whether the user changed anything since the page was filled in */
  changed: boolean;
  /** The song to list a saved draft under, if the draft itself doesn't say */
  song: DraftSong | undefined;
  submission: Submission['kind'];
}

/**
 * Keeps what's written on the create page: across a reload by itself, and as a saved draft when the user asks (Ctrl/⌘ S,
 * or on leaving). While there are changes that aren't saved, leaving the page sets `leaving` instead, to ask about them.
 */
export function useDraft({ pageKey, workingKey, restored, severalPerPage, draft, changed, song, submission }: DraftSource) {
  /** The key of the saved draft the page is carrying on from, or null if there's none */
  const [savedAs, setSavedAs] = useState(restored?.savedAs ?? null);
  /** The fields as they are in the draft the user saved, which leaving doesn't lose */
  const [saved, setSaved] = useState<TabDraft | null>(restored?.savedAs ? restored.draft : null);
  /** Leaving with changes: goes where the user was going, once they say what to do with the changes */
  const [leaving, setLeaving] = useState<{ leave: () => void } | null>(null);
  const [error, setError] = useState('');

  /** Set as soon as the page may be left without asking (submitted, or the draft saved or discarded), before it re-renders */
  const mayLeave = useRef(false);
  const unsaved = changed && !(saved && sameDraft(draft, saved)) && submission !== 'done';
  const unsavedRef = useRef(unsaved);
  unsavedRef.current = unsaved;

  // Keep what's written in this browser tab as it changes, so a reload carries on from it.
  useEffect(() => {
    if (mayLeave.current) return;
    keepWorkingDraft(workingKey, changed ? { draft, savedAs } : null);
  }, [workingKey, draft, changed, savedAs]);

  // Ask before leaving the page (a link, Back) with changes, offering to save them as a draft; the
  // browser asks before reloading or closing it.
  useEffect(() => {
    const warn = (e: BeforeUnloadEvent) => {
      if (unsavedRef.current && !mayLeave.current) e.preventDefault();
    };
    window.addEventListener('beforeunload', warn);
    const removeGuard = guardNavigation((leave) => {
      if (mayLeave.current || !unsavedRef.current) return true;
      setLeaving({ leave });
      return false;
    });
    return () => {
      window.removeEventListener('beforeunload', warn);
      removeGuard();
    };
  }, []);

  // nothing of the site is behind the page, so leaving goes to its home page; from there, Back goes to where the user came from
  useAskBeforeBackLeavesSite(unsaved && !leaving, () => setLeaving({ leave: () => navigate('/', true) }));

  /** Saves what's written, in the draft the page carries on from or else beside the others, and returns its key. Throws if the browser won't. */
  const store = (): string => {
    if (severalPerPage && !savedAs) return saveAnotherDraft(pageKey, draft, song);
    saveDraft(savedAs ?? pageKey, draft, song);
    return savedAs ?? pageKey;
  };

  /** Saves what's written as a draft, staying on the page; returns whether it could */
  const save = (): boolean => {
    try {
      setSavedAs(store());
      setSaved(draft);
      unsavedRef.current = false; // in the installed app the page is left right away
      return true;
    } catch (e) {
      // the page still has it, and warns before it's closed
      reportError(e, 'create_tab.save_draft');
      return false;
    }
  };

  const onShortcut = useRef(() => {});
  onShortcut.current = () => {
    if (!changed || submission === 'submitting' || submission === 'done') return;
    if (save()) showSnackbar('Draft saved');
    else setError('Couldn’t save the draft.');
  };
  // Ctrl/⌘ S, anywhere on the page, so the browser never offers to save the page itself
  useEffect(() => {
    const apple = isApplePlatform(navigator.platform);
    const onKey = (event: KeyboardEvent) => {
      if (editorShortcut(event, apple) !== 'save') return;
      event.preventDefault();
      if (!event.repeat && !document.querySelector('dialog[open]')) onShortcut.current();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  const deleteSaved = () => {
    if (savedAs) deleteSavedDraft(savedAs);
  };

  /** Stops keeping what's written, and lets the page be left without asking */
  const stopKeeping = () => {
    mayLeave.current = true;
    keepWorkingDraft(workingKey, null);
  };

  return {
    savedAs,
    leaving,
    /** Why the draft couldn't be saved, or empty */
    error,
    /** Stay on the page rather than leaving it */
    stay: () => setLeaving(null),
    /** Saves what's written before the user goes to sign in, in case this page is closed meanwhile */
    saveForSignIn: () => {
      if (changed) save();
    },
    /** Saves what's written and calls `leave`, or stays and sets `error` if the browser won't save it */
    saveAndLeave: (leave: () => void) => {
      try {
        store();
      } catch (e) {
        reportError(e, 'create_tab.save_draft');
        setError(`Couldn’t save the draft. ${(e as Error)?.message ?? String(e)}`);
        setLeaving(null);
        return;
      }
      stopKeeping();
      leave();
    },
    /** Forgets what's written, with the draft it was saved in: it was submitted, or the user discarded it. The page can then be left without asking. */
    finish: () => {
      deleteSaved();
      stopKeeping();
    },
    /** Deletes the saved draft, and carries on without one */
    deleteSaved: () => {
      deleteSaved();
      setSaved(null);
      setSavedAs(null);
    },
    /** Remembers the tab being sent (or that there's none) in the saved draft too, which leaving without changes doesn't save again */
    noteUnanswered: (unanswered: UnansweredTab | undefined) => {
      if (!saved) return;
      setSaved({ ...saved, unanswered });
      try {
        if (savedAs) updateDraftUnanswered(savedAs, unanswered);
      } catch {
        // storage is full or disabled: it's still kept while the page is open
      }
    },
  };
}
