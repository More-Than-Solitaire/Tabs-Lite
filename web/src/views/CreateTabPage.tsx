import type { ComponentChildren } from 'preact';
import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { useAccount } from '../account/account';
import { createTab, fetchSongInfo, newTabId, songWriter, submitTabFix, updateOwnTab, wasRefused } from '../data/create';
import { fetchTab, refreshTab, type Tab } from '../data/tabs';
import { OfflineError } from '../model/errors';
import { hasNotesOutside } from '../model/editorContent';
import { FIX_REMINDER_TEXT, fixLimitOf } from '../model/fixLimit';
import { isBigChange } from '../model/fixSize';
import { canEditDirectly } from '../model/sharing';
import { APPROVED, PENDING, PRIVATE, REJECTED } from '../model/tab';
import { fetchMyTabFix } from '../data/ownFixes';
import { discardFixResponse, getReviewResponses } from '../data/reviewResponses';
import {
  DEFAULT_TAB_KIND,
  hasTunings,
  DIFFICULTIES,
  DIFFICULTY_TEXT,
  MAX_CAPO,
  MAX_DESCRIPTION_LENGTH,
  MAX_SUMMARY_LENGTH,
  isTabsKind,
  kindLabel,
  kindOfType,
  kindType,
  NEW_TAB_KINDS,
  NO_TUNING,
  PROBLEM_TEXT,
  staffStrings,
  submitProblems,
  tuningFits,
  tuningFromString,
  tuningLabel,
  tuningsForType,
  type Difficulty,
  type NewTabFields,
  type NewTabKind,
  type SongInfo,
  type SubmitProblem,
} from '../model/newTab';
import { addedStaff, changeStaffStrings, closeFretPad, deletedStaff, deleteStaff, documentEditorState, instrumentAfter, insertTablature, redo, replaceContent, restoreStaff, startEditing, undo, type DocumentEditorState } from '../model/documentEditor';
import { isTouchScreen } from './links';
import { afterTyping, isKeyboardTyping, type FretPadDisplay } from '../model/fretPadDisplay';
import { importedSongMatch, NO_SONG, pickedSongNames, songIdToSubmit, type PickedSong } from '../model/songPicker';
import { isFavorite, toggleFavorite } from '../model/playlists';
import { changedSinceDraft, draftKey, isDraftFor, sameDraft, tabToSend, type TabDraft, type UnansweredTab } from '../model/tabDraft';
import {
  MAX_TAB_FILE_BYTES,
  readTabFile,
  songOfTabFile,
  TAB_FILE_ACCEPT,
  tabFileProblem,
  type ImportedTab,
  type TabFileSong,
} from '../model/tabFile';
import { fullTypeOf } from '../model/versions';
import { goBack, guardNavigation, navigate, useAskBeforeBackLeavesSite, useBackToClose } from '../router';
import { updateLibrary } from '../store/library';
import { deleteSavedDraft, keepWorkingDraft, saveAnotherDraft, savedDraft, saveDraft, updateDraftUnanswered, useDrafts, workingDraft } from '../store/tabDrafts';
import { askToConfirm } from './components/ConfirmDialog';
import { DocumentEditor } from './components/DocumentEditor';
import { FeedbackButton } from './components/Feedback';
import { Icon } from './components/Icon';
import { InstrumentTuningPicker } from './components/InstrumentTuningPicker';
import { Modal } from './components/Modal';
import { SignInLink } from './components/SignInLink';
import { inThisPlace } from './text';
import { SignInToSubmit } from './components/SignInToSubmit';
import { TermsNotice } from './components/TermsNotice';
import { showSnackbar } from './components/Snackbar';
import { editorShortcut, isApplePlatform, TYPING_SELECTOR } from '../model/shortcuts';
import { TabGuideCard } from './components/TabGuideCard';
import { TabPreview } from './components/TabPreview';
import { useTitle } from './components/useTitle';
import { createTabUrl, DRAFTS_PATH, songUrl, tabUrl } from './routes';
import { SongPicker } from './SongPicker';
import { capitalize } from './text';

/**
 * What the page is for: a tab of a song picked in the editor (`new`), another version of a song,
 * which can start from an existing tab's content (`version`), a fix to someone's tab (`fix`), or
 * changes to your own private or pending tab (`edit`). A fix and an edit start from the tab as it is.
 */
type Mode = 'new' | 'version' | 'fix' | 'edit';

const MODE_TEXT: Record<Mode, { title: string; failed: string }> = {
  new: { title: 'Create tab', failed: 'Couldn’t create tab.' },
  version: { title: 'New version', failed: 'Couldn’t create tab.' },
  fix: { title: 'Suggest a fix', failed: 'Couldn’t submit your fix.' },
  edit: { title: 'Edit tab', failed: 'Couldn’t save your changes.' },
};

/** Shown when submitting a fix replaces another the user suggested */
const REPLACES_EARLIER_FIX = 'You already suggested another fix to this tab. Submitting this one replaces it.';

/** A detail of the tab that opens in a dialog of its own, from its chip above the editor (the app's `TabDetail`) */
type Detail = 'song' | 'summary' | 'type' | 'difficulty' | 'tuning' | 'capo' | 'description';

/** Where to go to fix a problem: a detail's dialog, or the editor itself (null) */
const PROBLEM_DETAIL: Record<SubmitProblem, Detail | null> = {
  noSong: 'song',
  songNotLoaded: null,
  noGenre: 'song',
  tabNotLoaded: null,
  noContent: null,
  noDifficulty: 'difficulty',
  noTuning: 'tuning',
  tuningDoesNotFitType: 'tuning',
  capoOutOfRange: 'capo',
  noDescription: 'description',
  descriptionTooLong: 'description',
  summaryTooLong: 'summary',
  nothingChanged: null,
};

type SongState = { kind: 'none' } | { kind: 'loading' } | { kind: 'notFound' } | { kind: 'error' } | { kind: 'loaded'; song: SongInfo };

/** A tab file read, and the song it names (a ChordPro title and artist) */
interface FileImport {
  imported: ImportedTab;
  song: TabFileSong | null;
}

/** The song an imported file names, for the song picker; `revision` goes up with each import */
interface ImportedSong {
  song: TabFileSong;
  revision: number;
}

type Submission = { kind: 'idle' } | { kind: 'submitting' } | { kind: 'error'; message: string } | { kind: 'done'; tabId: string; published: boolean };

/** Everything about a tab but its content, which the editor holds */
type Details = Omit<NewTabFields, 'content'>;

const toDifficulty = (value: string): Difficulty | '' => ((DIFFICULTIES as readonly string[]).includes(value) ? (value as Difficulty) : '');

const toCapo = (capo: number) => Math.min(MAX_CAPO, Math.max(0, Math.trunc(capo)));

const capoText = (capo: number) => (capo === 0 ? 'none' : String(capo));

/**
 * Write a new tab, for `songId` or a song picked in the editor (the song picker starts with
 * `songQuery`, describing a new song by that name if `newSong`), or a new version of `songId`
 * starting from `fromTabId`; suggest a fix to `fixTabId`; or edit your own private or pending tab
 * `editTabId` (the app's Create Tab Content screen). The tab's details are chips above the editor,
 * and a review lists anything still missing before submitting. Leaving with changes offers to save
 * them as a draft on this browser, listed with the others on the drafts page. A new tab or version starts
 * empty unless it's opened with one (`draftToOpen`); a fix or an edit goes on from the tab's draft, if it has one.
 */
export function CreateTabPage({
  songId,
  songQuery = '',
  newSong = false,
  fromTabId,
  fixTabId,
  editTabId,
  startInReview = false,
  draftToOpen,
}: {
  songId?: string;
  songQuery?: string;
  newSong?: boolean;
  fromTabId?: string;
  fixTabId?: string;
  editTabId?: string;
  /** Start on the review, going on from the one of a fix that became this new version */
  startInReview?: boolean;
  /** The key of the saved draft to go on with */
  draftToOpen?: string;
}) {
  const mode: Mode = fixTabId ? 'fix' : editTabId ? 'edit' : fromTabId ? 'version' : 'new';
  /** The tab a fix or an edit is of */
  const baseTabId = mode === 'fix' ? fixTabId : mode === 'edit' ? editTabId : undefined;
  const creating = mode === 'new' || mode === 'version';
  const canChangeSong = mode === 'new';
  const text = MODE_TEXT[mode];
  const account = useAccount(true);
  const uid = account.user?.uid;
  const key = draftKey({ songId, fromTabId, fixTabId, editTabId });

  /** The saved draft the page opens with: the one asked for, or the tab's own for a fix or an edit, which has only one */
  const opened = creating ? (draftToOpen && isDraftFor(draftToOpen, key) ? draftToOpen : null) : key;
  /** Where what's being written is kept, apart for each draft, so opening one doesn't show what was written in another */
  const workingKey = creating && opened ? `draft:${opened}` : key;

  /** What this browser has kept for the page: what was being written before a reload, or else the draft the user saved */
  const [restored] = useState(() => {
    const working = workingDraft(workingKey);
    if (working) return working;
    const saved = opened && savedDraft(opened);
    return saved ? { draft: saved, savedAs: opened } : null;
  });
  const start = restored?.draft;
  /** The key of the saved draft the page is carrying on from, or null if there's none */
  const [savedAs, setSavedAs] = useState(restored?.savedAs ?? null);
  const forgetSavedDraft = () => {
    if (savedAs) deleteSavedDraft(savedAs);
  };
  const drafts = useDrafts();

  const [songState, setSongState] = useState<SongState>(songId ? { kind: 'loading' } : { kind: 'none' });
  /** A new tab's song, picked in the editor */
  const [picked, setPickedState] = useState<PickedSong>(start?.picked ?? NO_SONG);
  /** The picked song as it is now, for submitting, which updates it as the new song is added */
  const pickedRef = useRef<PickedSong>(picked);
  const setPicked = (song: PickedSong) => {
    pickedRef.current = song;
    setPickedState(song);
  };
  /** The content's markup, which the editor's document writes back to on every edit */
  const [markup, setMarkupState] = useState(start?.fields.content ?? '');
  const [doc, setDocState] = useState<DocumentEditorState>(() => documentEditorState(start?.fields.content ?? ''));
  const docRef = useRef(doc);
  /** Whether the fret pad shows, or is hidden for a keyboard, on this visit to the editor */
  const [fretPadDisplay, setFretPadDisplay] = useState<FretPadDisplay>('shown');
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const inTextField = !!(event.target as HTMLElement | null)?.closest(TYPING_SELECTOR);
      if (isKeyboardTyping(event.key, inTextField, isTouchScreen())) setFretPadDisplay(afterTyping);
    };
    // before the staff, which handles the keys it writes
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, []);
  const [details, setDetails] = useState<Details>(() => {
    const { content: _, ...fields } = start?.fields ?? { content: '', versionDescription: '', difficulty: '', tuning: '', capo: 0 };
    return fields;
  });
  /** What a new tab is; a fix or an edit keeps the tab's type, so it isn't shown for them */
  const [tabKind, setTabKind] = useState<NewTabKind>(start?.kind ?? DEFAULT_TAB_KIND);
  /** The type of the tab a fix or an edit is of, which it keeps */
  const [baseTabType, setBaseTabType] = useState<string>('Chords');
  /** The type whose instrument the tuning is for */
  const type = creating ? kindType(tabKind) : baseTabType;
  /** When fixing a tab: what was changed, for the moderators */
  const [summary, setSummary] = useState(start?.summary ?? '');
  /** New tabs start private; their author can submit them for review later */
  const [keepPrivate, setKeepPrivate] = useState(start?.keepPrivate ?? true);
  /** A new tab that was sent, though maybe without arriving, for sending it again */
  const [unanswered, setUnansweredState] = useState(start?.unanswered);
  const [prefillError, setPrefillError] = useState('');
  const [submission, setSubmission] = useState<Submission>({ kind: 'idle' });
  /** When fixing or editing a tab: the tab as it is, to tell whether anything was changed */
  const [original, setOriginal] = useState<NewTabFields | null>(null);
  /** When fixing or editing a tab: the tab as it was when what's written here was started from it, maybe in an earlier draft */
  const [writtenFrom, setWrittenFrom] = useState(start?.original);
  /** The tab has changed since the draft was written, so submitting it would undo that */
  const [tabChanged, setTabChanged] = useState(false);
  /** When fixing a tab: the user's earlier fix is still waiting for review, and was filled in instead */
  const [hasPendingFix, setHasPendingFix] = useState(false);
  /** When fixing a tab: the user has an earlier fix, waiting for review or declined, that isn't filled in here, so submitting replaces it */
  const [replacesEarlierFix, setReplacesEarlierFix] = useState(false);
  /** The account whose earlier fix is known to be filled in, shown to be replaced, or not to exist */
  const earlierFixCheckedFor = useRef('');
  /** Why moderators declined the user's tab or fix being changed here (empty if they gave no reason), or null if it wasn't declined */
  const [declinedReason, setDeclinedReason] = useState<string | null>(null);
  /** When fixing a tab: the tab as it is, for how much people rely on it */
  const [fixedTab, setFixedTab] = useState<Tab | null>(null);
  /** When editing your own tab: the tab as it is */
  const [ownTab, setOwnTab] = useState<Tab | null>(null);
  /** Whether submitting publishes at once, without waiting for review: an admin's does, unless the tab is private */
  const publishes = account.isAdmin && (mode === 'edit' ? !!ownTab && ownTab.status !== PRIVATE : mode === 'fix' || !keepPrivate);
  /** The fields as the page filled them in, before the user changed anything (the app's baseline) */
  const [baseline, setBaseline] = useState<TabDraft | null>(null);
  /** The fields as they are in the draft the user saved, which leaving doesn't lose */
  const [saved, setSaved] = useState<TabDraft | null>(restored?.savedAs ? restored.draft : null);
  /** The content and capo the page was filled in with (from the tab, or the last file imported), to tell whether the user changed them */
  const startedWith = useRef({ content: start?.fields.content ?? '', capo: start?.fields.capo ?? 0 });
  const fileInput = useRef<HTMLInputElement>(null);
  const [importError, setImportError] = useState('');
  /** A file read while the editor has the user's changes, waiting for them to say it may replace them */
  const [importedSong, setImportedSong] = useState<ImportedSong | null>(null);
  const [showPreview, setShowPreview] = useState(false);
  // opened from a search for a song to write a tab of: pick it first
  const [openDetail, setOpenDetail] = useState<Detail | null>(canChangeSong && !songId && !start && (songQuery !== '' || newSong) ? 'song' : null);
  /** Why the tuning dialog opened without the user asking: to add tablature once there's a tuning, or tablature was typed */
  const [tuningRequest, setTuningRequest] = useState<'insertTablature' | 'tablature' | null>(null);
  /** The section of the staff whose instrument or tuning is being changed, or null */
  const [tuningStaff, setTuningStaff] = useState<number | null>(null);
  const [showReview, setShowReview] = useState(startInReview);
  /** Whether the user has tried to submit, from when the details still missing are marked */
  const [reviewed, setReviewed] = useState(false);
  /** Leaving with changes: goes where the user was going, once they say what to do with the changes */
  const [leaving, setLeaving] = useState<{ leave: () => void } | null>(null);
  const [draftError, setDraftError] = useState('');
  const [songPickerQuery, setSongPickerQuery] = useState(songQuery);

  useTitle(text.title);

  const fieldsNow = (): TabDraft => ({ fields: { content: markup, ...details }, kind: tabKind, summary, picked, keepPrivate, original: writtenFrom, unanswered });
  const snapshot = fieldsNow();

  const setDoc = (next: DocumentEditorState) => {
    docRef.current = next;
    setDocState(next);
  };

  /** Fill in the content, with nothing to undo */
  const setContent = (content: string) => {
    setMarkupState(content);
    setDoc(startEditing(docRef.current, content));
  };

  /** Show the editor as `update` makes it, such as before the last edit, whatever staves of tablature that brings */
  const showDoc = (update: (state: DocumentEditorState) => DocumentEditorState) => {
    const next = update(docRef.current);
    setDoc(next);
    setMarkupState(next.markup);
  };

  /** Takes away the message about the staff deleted last, whose Undo would put it back a second time or in another tab */
  const forgetDeletedStaff = useRef(() => {});
  useEffect(() => () => forgetDeletedStaff.current(), []);

  /** Delete the staff at `sectionIndex`, offering to put it back */
  const removeStaff = (sectionIndex: number) => {
    const before = docRef.current;
    showDoc((s) => deleteStaff(s, sectionIndex));
    const deleted = deletedStaff(before, docRef.current, sectionIndex);
    if (deleted) forgetDeletedStaff.current = showSnackbar('Tablature deleted', { label: 'Undo', run: () => showDoc((s) => restoreStaff(s, deleted)) });
  };

  /** Undo or redo the last edit, with the tab's instrument and tuning if it changed those too */
  const goThroughHistory = (step: 'undo' | 'redo') => {
    forgetDeletedStaff.current();
    const instrument = instrumentAfter(docRef.current, step);
    showDoc((s) => (step === 'undo' ? undo : redo)(s, { kind: tabKind, tuning: details.tuning }));
    if (!instrument) return;
    setTabKind(instrument.kind);
    setDetails((d) => ({ ...d, tuning: instrument.tuning }));
  };

  /** Change the instrument and tuning of the staff at `sectionIndex`, or of the whole tab */
  const changeStaffTuning = (sectionIndex: number, kind: NewTabKind, tuning: string, wholeTab: boolean) => {
    // a chords tab with a staff in it is for guitar already
    const newKind = kind === 'guitarTabs' && tabKind === 'chords' ? tabKind : kind;
    const newType = creating ? kindType(newKind) : type;
    const was = wholeTab ? { kind: tabKind, tuning: details.tuning } : undefined;
    changeDoc((s) => changeStaffStrings(s, wholeTab ? null : sectionIndex, staffStrings(type, details.tuning), staffStrings(newType, tuning), was), tuning);
    setTuningStaff(null);
    if (!wholeTab) return;
    if (creating) setTabKind(newKind);
    setDetails((d) => ({ ...d, tuning }));
  };

  /** A change made in the editor, with the tuning as it is now (just chosen, if `tuning` is given) */
  const changeDoc = (update: (state: DocumentEditorState) => DocumentEditorState, tuning = details.tuning) => {
    const before = docRef.current;
    const next = update(before);
    if (next === before) return;
    setDoc(next);
    setMarkupState(next.markup);
    // tablature needs a tuning, to name its strings
    if (addedStaff(before, next) && !tuningFits(type, tuning)) {
      setTuningRequest('tablature');
      setOpenDetail('tuning');
    }
  };

  /** Move the cursor, which can space out the chords it's in, but isn't an edit to save */
  const moveCursorInDoc = (update: (state: DocumentEditorState) => DocumentEditorState) => {
    const next = update(docRef.current);
    if (next !== docRef.current) setDoc(next);
  };

  /** Fill in the page from a tab (or the fields of a fix waiting for review), which counts as no change */
  const fillIn = (fields: NewTabFields, fixSummary = '', kind: NewTabKind = DEFAULT_TAB_KIND) => {
    setContent(fields.content);
    startedWith.current = { content: fields.content, capo: fields.capo };
    const { content: _, ...rest } = fields;
    setDetails(rest);
    setTabKind(kind);
    setSummary(fixSummary);
    setBaseline({ fields, kind, summary: fixSummary, picked: pickedRef.current, keepPrivate });
  };

  useEffect(() => {
    let cancelled = false;
    if (songId) {
      fetchSongInfo(songId).then(
        (song) => {
          if (cancelled) return;
          setSongState(song ? { kind: 'loaded', song } : { kind: 'notFound' });
          if (song && canChangeSong && pickedRef.current.kind === 'none') {
            const linked: PickedSong = { kind: 'existing', songId, songName: song.songName, artistName: song.artistName };
            setPicked(linked);
            // the song in the link isn't a change the user made
            setBaseline((b) => (b ? { ...b, picked: linked } : b));
          }
        },
        (e) => {
          reportError(e, 'create_tab.song_details');
          if (!cancelled) setSongState({ kind: 'error' });
        },
      );
    }
    // a draft already has what the tab started from, and maybe changes to it
    if (mode === 'version' && fromTabId && !restored) {
      fetchTab(fromTabId).then(
        (tab) => {
          if (cancelled) return;
          if (!tab) {
            setPrefillError('That tab wasn’t found.');
            return;
          }
          const kind = kindOfType(fullTypeOf(tab));
          // a tuning for another instrument (from a ukulele tab, now Chords) is dropped, as switching the type does
          const tuning = tuningFromString(tab.tuning, kindType(kind)) ?? '';
          fillIn({ content: tab.content, versionDescription: '', difficulty: '', tuning: tuningFits(kindType(kind), tuning) ? tuning : '', capo: toCapo(tab.capo) }, '', kind);
        },
        (e) => {
          reportError(e, 'create_tab.load_source');
          if (!cancelled) setPrefillError('Check your connection and reload the page.');
        },
      );
    }
    return () => {
      cancelled = true;
    };
  }, [songId, fromTabId, mode]);

  // Nothing is filled in for a new tab, and a restored draft's baseline is what the page would have
  // started with, which only a fix or an edit loads.
  useEffect(() => {
    if (mode === 'new' || (mode === 'version' && restored)) {
      setBaseline({ fields: { content: '', versionDescription: '', difficulty: '', tuning: '', capo: 0 }, kind: DEFAULT_TAB_KIND, summary: '', picked: NO_SONG, keepPrivate });
    }
  }, []);

  // A fix starts from the user's earlier fix if it's still waiting for review, or else from the tab.
  // It runs once per source tab: signing in or out afterwards must not replace what was typed. It
  // runs again for the same tab only if filling it in didn't succeed (e.g. an edit needs its author).
  const prefilled = useRef('');
  useEffect(() => {
    const prefillKey = `${mode}:${baseTabId}`;
    if (!baseTabId || !account.ready || prefilled.current === prefillKey) return;
    let cancelled = false;
    // as it is on the server: starting from an older saved copy would undo changes made since
    let isLatest = true;
    const current = refreshTab(baseTabId).catch((e) => {
      if (!(e instanceof OfflineError)) throw e;
      isLatest = false;
      return fetchTab(baseTabId);
    });
    Promise.all([current, mode === 'fix' ? fetchMyTabFix(baseTabId).catch(() => undefined) : null]).then(
      ([tab, pending]) => {
        if (cancelled) return;
        if (!tab) {
          setPrefillError('That tab wasn’t found.');
          return;
        }
        if (mode === 'edit') {
          if (!canEditDirectly(tab, uid)) {
            setPrefillError('Only its author can edit this tab, and only until it’s approved.');
            return;
          }
          setOwnTab(tab);
        }
        if (mode === 'fix') setFixedTab(tab);
        const tabType = fullTypeOf(tab);
        const tabFields: NewTabFields = {
          content: tab.content,
          versionDescription: tab.versionDescription,
          difficulty: toDifficulty(tab.difficulty),
          tuning: tuningFromString(tab.tuning, tabType) ?? tab.tuning,
          capo: toCapo(tab.capo),
        };
        setPrefillError('');
        setBaseTabType(tabType);
        setOriginal(tabFields);
        setWrittenFrom((from) => from ?? tabFields);
        // the copy saved on this device can be older than the draft
        setTabChanged(isLatest && changedSinceDraft(start, tabFields));
        setHasPendingFix(!!pending);
        // undefined if it couldn't be checked, which submitting then does
        if (uid && pending !== undefined) earlierFixCheckedFor.current = uid;
        // a declined fix is started from again, unless a newer one is waiting
        const answer = getReviewResponses().find((r) => r.tabId === tab.id && !r.isApproved);
        const declinedFix = mode === 'fix' && !pending && answer?.isFix ? answer.fix : null;
        setDeclinedReason(
          declinedFix ? (answer?.reason ?? '') : mode === 'edit' && tab.status === REJECTED ? (answer && !answer.isFix ? answer.reason : '') : null,
        );
        const earlierFix = pending ?? declinedFix;
        const startFrom = earlierFix ?? tabFields;
        if (restored) {
          // carry on from the draft, compared with the tab as it would have been filled in
          setBaseline({ fields: startFrom, kind: DEFAULT_TAB_KIND, summary: earlierFix?.summary ?? '', picked: NO_SONG, keepPrivate });
        } else {
          fillIn({ ...startFrom, tuning: startFrom.tuning || '' }, earlierFix?.summary ?? '');
        }
        prefilled.current = prefillKey;
      },
      (e) => {
        reportError(e, 'create_tab.prefill');
        if (!cancelled) setPrefillError('Check your connection and reload the page.');
      },
    );
    return () => {
      cancelled = true;
    };
  }, [baseTabId, mode, account.ready, uid]);

  /** Finds out whether submitting would replace a fix this account suggested before, which isn't what's filled in here. */
  const checkEarlierFix = async (tabId: string, forUid: string): Promise<boolean> => {
    try {
      const exists = (await fetchMyTabFix(tabId)) !== null || getReviewResponses().some((r) => r.tabId === tabId && r.fix);
      earlierFixCheckedFor.current = forUid;
      const replaces = exists && !hasPendingFix && declinedReason === null;
      setReplacesEarlierFix(replaces);
      return replaces;
    } catch (e) {
      console.warn("Couldn't check for your earlier fix to this tab", e);
      return false;
    }
  };
  // The user signed in after writing the fix, or carries on from a draft.
  useEffect(() => {
    if (mode === 'fix' && baseTabId && uid && prefilled.current && earlierFixCheckedFor.current !== uid) void checkEarlierFix(baseTabId, uid);
  }, [mode, baseTabId, uid]);

  /** Set as soon as the page may be left without asking (submitted, or the draft saved or discarded), before it re-renders */
  const mayLeave = useRef(false);
  const changed = baseline ? !sameDraft(snapshot, baseline) : /\S/.test(markup);
  const unsaved = changed && !(saved && sameDraft(snapshot, saved)) && submission.kind !== 'done';
  const unsavedRef = useRef(unsaved);
  unsavedRef.current = unsaved;

  // Keep what's written in this browser tab as it changes, so a reload carries on from it.
  useEffect(() => {
    if (mayLeave.current) return;
    keepWorkingDraft(workingKey, changed && submission.kind !== 'done' ? { draft: snapshot, savedAs } : null);
  }, [workingKey, markup, details, tabKind, summary, picked, keepPrivate, writtenFrom, unanswered, changed, savedAs, submission.kind]);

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
  useBackToClose(showPreview, () => setShowPreview(false));

  const saveDraftRef = useRef(() => {});
  saveDraftRef.current = () => {
    if (!changed || submission.kind === 'submitting' || submission.kind === 'done') return;
    if (keepDraft()) showSnackbar('Draft saved');
    else setDraftError('Couldn’t save the draft.');
  };
  // Ctrl/⌘ S, anywhere on the page, so the browser never offers to save the page itself
  useEffect(() => {
    const apple = isApplePlatform(navigator.platform);
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !event.defaultPrevented && !(event.target as HTMLElement | null)?.closest('dialog')) setShowPreview(false);
      if (editorShortcut(event, apple) !== 'save') return;
      event.preventDefault();
      if (!event.repeat && !document.querySelector('dialog[open]')) saveDraftRef.current();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  /** Leave the page without asking, forgetting what was being written in it */
  const leaveWith = (leave: () => void) => {
    mayLeave.current = true;
    keepWorkingDraft(workingKey, null);
    leave();
  };

  const leavePage = () => {
    if (history.length > 1) goBack();
    else navigate('/', true);
  };

  /** Saves what's written, in the draft the page carries on from or else beside the others, and returns its key. Throws if the browser won't. */
  const saveSnapshot = (): string => {
    const draftSong = !canChangeSong && songId && song ? { songId, songName: song.songName, artistName: song.artistName } : undefined;
    if (creating && !savedAs) return saveAnotherDraft(key, snapshot, draftSong);
    saveDraft(savedAs ?? key, snapshot, draftSong);
    return savedAs ?? key;
  };

  const saveDraftAndLeave = (leave: () => void) => {
    try {
      saveSnapshot();
    } catch (e) {
      reportError(e, 'create_tab.save_draft');
      setDraftError(`Couldn’t save the draft. ${(e as Error)?.message ?? String(e)}`);
      setLeaving(null);
      return;
    }
    leaveWith(leave);
  };

  /** Saves what's written as a draft before the user goes to sign in, in case this page is closed meanwhile */
  const keepDraftForSignIn = () => {
    if (changed) keepDraft();
  };

  /** Saves what's written as a draft, staying on the page; returns whether it could */
  const keepDraft = (): boolean => {
    try {
      setSavedAs(saveSnapshot());
      setSaved(snapshot);
      unsavedRef.current = false; // in the installed app the page is left right away
      return true;
    } catch (e) {
      // the page still has it, and warns before it's closed
      reportError(e, 'create_tab.save_draft');
      return false;
    }
  };

  /** Replaces the draft with the tab as it is now, which has changed since the draft was written */
  const loadLatestVersion = () => {
    if (!original) return;
    forgetSavedDraft();
    setSaved(null);
    setSavedAs(null);
    fillIn(original);
    setWrittenFrom(original);
    setTabChanged(false);
    if (mode !== 'fix') return;
    // the user's earlier fix was just replaced by the tab
    setReplacesEarlierFix((replaces) => replaces || hasPendingFix || declinedReason !== null);
    setHasPendingFix(false);
    setDeclinedReason(null);
  };

  const discardAndLeave = (leave: () => void) => {
    forgetSavedDraft();
    leaveWith(leave);
  };

  /** Whether the user agrees to lose what they've written */
  const confirmDiscard = () =>
    askToConfirm({ title: 'Discard changes?', text: 'What you’ve written in this tab will be lost.', action: 'Discard', cancel: 'Keep editing' });

  /** Throws away the draft the user saved, and leaves, once they confirm it */
  const discardDraft = async () => {
    if (!(await confirmDiscard())) return;
    setSavedAs(null);
    setSaved(null);
    discardAndLeave(leavePage);
  };

  /** Whether the review offers to make the fix a new version, since moderators may decline one this big */
  const isBigFix = useMemo(
    () => showReview && mode === 'fix' && !!original && isBigChange(original.content, markup, details.versionDescription),
    [showReview, mode, original, markup, details.versionDescription],
  );

  /**
   * Go on with the fix as a new version for everyone, on its own page, which opens with what's written here. Without
   * `openReview` it goes on in the editor, as an ordinary new version if nothing was changed yet.
   */
  const makeNewVersion = (openReview: boolean) => {
    if (!songId || !fixTabId) return;
    if (!openReview && problems.includes('nothingChanged')) {
      // a draft of an unchanged tab would open as if something had been written
      discardAndLeave(() => navigate(createTabUrl(songId, fixTabId), true));
      return;
    }
    const kind = kindOfType(baseTabType);
    const tuning = tuningFits(kindType(kind), details.tuning) ? details.tuning : '';
    // the tab's own description doesn't say what makes the version different
    const versionDescription = details.versionDescription === original?.versionDescription ? '' : details.versionDescription;
    const draft: TabDraft = { ...snapshot, fields: { ...snapshot.fields, versionDescription, tuning }, kind, summary: '', keepPrivate: false, original: undefined };
    const versionKey = draftKey({ songId, fromTabId: fixTabId });
    let versionDraft = '';
    try {
      versionDraft = saveAnotherDraft(versionKey, draft, song ? { songId, songName: song.songName, artistName: song.artistName } : undefined);
    } catch {
      // storage is full or disabled: it's still kept until this browser tab closes
      keepWorkingDraft(versionKey, { draft, savedAs: null });
    }
    // the version takes the declined fix's place, which would otherwise stay on the tab to send again
    if (versionDraft && declinedReason !== null) discardFixResponse(fixTabId);
    const draftParam = versionDraft && `&draft=${encodeURIComponent(versionDraft)}`;
    discardAndLeave(() => navigate(`${createTabUrl(songId, fixTabId)}${draftParam}${openReview ? '&review=1' : ''}`, true));
  };

  const song = canChangeSong ? pickedSongNames(picked) : songState.kind === 'loaded' ? songState.song : null;
  const fields: NewTabFields = { content: markup, ...details };
  const problems = submitProblems(
    mode === 'fix' || mode === 'edit'
      ? { fields, summary, original: original && (mode === 'fix' || ownTab) ? original : null, type }
      : { fields, summary: '', song: song ?? (songId && songState.kind !== 'notFound' ? { songName: '', artistName: '' } : null), type, isVersion: mode === 'version' },
  );

  /** Add a staff of tablature at the cursor, asking for the tuning first if there's none */
  const addTablature = () => {
    if (!tuningFits(type, details.tuning)) {
      setTuningRequest('insertTablature');
      setOpenDetail('tuning');
      return;
    }
    changeDoc((s) => insertTablature(s, details.tuning));
  };

  const chooseTuning = (tuning: string) => {
    setDetails((d) => ({ ...d, tuning }));
    setOpenDetail(null);
    if (tuningRequest === 'insertTablature') changeDoc((s) => insertTablature(s, tuning), tuning);
    setTuningRequest(null);
  };

  /**
   * Fill in the content and capo from a file (the app's `prefillImport`): the capo only if the user
   * hasn't changed it, and the song picker from the song the file names, for a new tab with no song
   * picked yet
   */
  const applyImport = ({ imported, song: fileSong }: FileImport) => {
    forgetDeletedStaff.current();
    showDoc((s) => replaceContent(s, imported.content));
    const capo =
      imported.capo !== null && imported.capo >= 0 && imported.capo <= MAX_CAPO && details.capo === startedWith.current.capo ? imported.capo : details.capo;
    setDetails((d) => ({ ...d, capo }));
    startedWith.current = { content: imported.content, capo };
    if (canChangeSong && picked.kind === 'none' && fileSong) {
      setImportedSong((s) => ({ song: fileSong, revision: (s?.revision ?? 0) + 1 }));
      setSongPickerQuery(fileSong.title);
      setOpenDetail('song');
    }
    setImportError('');
  };

  const importFile = async (file: File) => {
    setImportError('');
    try {
      const fileText = file.size > MAX_TAB_FILE_BYTES ? '' : await file.text();
      const fileProblem = tabFileProblem(file.size, fileText);
      if (fileProblem) {
        setImportError(fileProblem);
        return;
      }
      const read: FileImport = { imported: readTabFile(fileText), song: songOfTabFile(fileText) };
      const edited = /\S/.test(markup) && markup !== startedWith.current.content;
      const replaces =
        !edited || (await askToConfirm({ title: 'Replace the tab?', text: 'The file’s tab replaces what’s in the editor now.', action: 'Replace' }));
      if (replaces) applyImport(read);
    } catch (e) {
      // the file the user picked isn't a tab, or couldn't be read: theirs to fix, so not reported
      setImportError(`Couldn’t import the file. ${(e as Error)?.message ?? String(e)}`);
    }
  };

  /** Remembers the tab being sent (or that there's none), also in the draft the user saved, which leaving without changes doesn't save again */
  const setUnanswered = (next: UnansweredTab | undefined) => {
    setUnansweredState(next);
    if (!saved) return;
    const updated = { ...saved, unanswered: next };
    setSaved(updated);
    try {
      if (savedAs) updateDraftUnanswered(savedAs, next);
    } catch {
      // storage is full or disabled: it's still kept while the page is open
    }
  };

  const submit = async () => {
    if (problems.length > 0 || !uid || submission.kind === 'submitting') return;
    forgetDeletedStaff.current();
    setSubmission({ kind: 'submitting' });
    let addingSong = false;
    try {
      if (mode === 'edit' && ownTab) {
        const updated = await updateOwnTab(ownTab, fields);
        forgetSavedDraft();
        const published = updated.status === APPROVED;
        if (published) showSnackbar('Tab published');
        else if (publishes) showSnackbar(NOT_PUBLISHED);
        leaveWith(() => navigate(tabUrl(ownTab.id), true));
        setSubmission({ kind: 'done', tabId: ownTab.id, published });
        return;
      }
      if (baseTabId) {
        // submitted right after signing in, before the page could say it replaces a fix of theirs: they submit again if it should
        if (earlierFixCheckedFor.current !== uid && (await checkEarlierFix(baseTabId, uid))) {
          setSubmission({ kind: 'idle' });
          return;
        }
        const published = await submitTabFix(baseTabId, { ...fields, summary });
        forgetSavedDraft();
        mayLeave.current = true;
        setSubmission({ kind: 'done', tabId: baseTabId, published });
        return;
      }
      // a new song (and its artist, if they're new) is added first; trying again reuses what was added
      let tabSongId = songId ?? '';
      if (canChangeSong) {
        const submitting = pickedRef.current;
        addingSong = submitting.kind === 'new';
        let current = submitting;
        tabSongId = await songIdToSubmit(submitting, songWriter, (next) => {
          // unless the user picked another song meanwhile
          if (pickedRef.current !== current) return;
          current = next;
          setPicked(next);
        });
        addingSong = false;
      }
      const sending = tabToSend(unanswered, tabSongId, keepPrivate, newTabId);
      setUnanswered(sending);
      const tab = await createTab(sending.id, tabSongId, fields, keepPrivate, kindType(tabKind));
      // Private and pending tabs don't show up in search, so keep the new one in Favorites.
      if (tab.status !== APPROVED) updateLibrary((lib) => (isFavorite(lib, tab.id) ? lib : toggleFavorite(lib, tab.id, 0)));
      forgetSavedDraft();
      mayLeave.current = true;
      setSubmission({ kind: 'done', tabId: tab.id, published: tab.status === APPROVED });
    } catch (e) {
      reportError(e, addingSong ? 'create_tab.add_song' : 'create_tab.submit');
      // the ID may be another account's tab by now, which would be refused every time
      if (creating && !addingSong && wasRefused(e)) setUnanswered(undefined);
      const message = (e as Error)?.message ?? String(e);
      // it says there what went wrong, if it was closed meanwhile
      setShowReview(true);
      setSubmission({ kind: 'error', message: addingSong ? `Couldn’t add the new song. ${message}` : message });
    }
  };

  useEffect(() => {
    if (submission.kind === 'done') {
      setShowReview(false);
      keepWorkingDraft(workingKey, null);
    }
  }, [submission.kind]);

  if (songState.kind === 'loading') return <p class="status">Loading…</p>;
  if (!canChangeSong) {
    // a version, a fix and an edit are of a song that's already there
    if (songState.kind === 'notFound') return <p class="status">This song wasn’t found.</p>;
    if (songState.kind === 'error' || songState.kind === 'none')
      return <p class="status error">Couldn’t load this song. Check your connection and try again.</p>;
  }

  // what's typed before the tab is filled in would be replaced by it, and without the tab a fix or an edit can't be submitted
  if (mode !== 'new' && !baseline && !restored && (baseTabId || !prefillError)) {
    if (!prefillError) return <p class="status">Loading…</p>;
    return (
      <p class="status error" role="alert">
        Couldn’t prefill the tab. {prefillError}
        {mode === 'edit' && account.ready && !uid && (
          <>
            {' '}
            If it’s yours, <SignInLink>sign in</SignInLink>.
          </>
        )}
      </p>
    );
  }

  const openReview = () => {
    setReviewed(true);
    setShowReview(true);
  };
  const togglePreview = () => {
    setDoc(closeFretPad(docRef.current));
    setShowPreview((show) => !show);
  };
  const submitting = submission.kind === 'submitting';
  const reviewButton = (
    <button type="button" class="primary review-button" onClick={openReview}>
      {mode === 'edit' && ownTab?.status !== REJECTED ? 'Review and save' : 'Review and submit'}
    </button>
  );

  return (
    <section class="create-tab">
      <header class="create-header">
        <div class="create-title">
          <h1>{song?.songName || text.title}</h1>
          {song?.songName && (
            <p class="artist">
              {song.artistName} · {text.title}
            </p>
          )}
        </div>
        <div class="create-header-actions">
          <FeedbackButton compact subject={{ tags: { screen: 'create_tab' } }} />
          <button type="button" aria-pressed={showPreview} onClick={togglePreview}>
            {showPreview ? 'Edit' : 'Preview'}
          </button>
        </div>
      </header>

      {prefillError && <p class="status error">Couldn’t prefill the tab. {prefillError}</p>}
      {hasPendingFix && <p class="notice">You already suggested a fix to this tab, and it’s waiting for review. It’s filled in below; submitting again replaces it.</p>}
      {replacesEarlierFix && <p class="notice">{REPLACES_EARLIER_FIX}</p>}
      {declinedReason !== null && <p class="notice">{declinedReason ? `Not approved: ${declinedReason}` : 'Not approved'}</p>}
      {tabChanged && (
        <div class="notice notice-action">
          <span>This tab has changed since you saved this draft.</span>
          <button type="button" class="link-button" onClick={async () => (await confirmDiscard()) && loadLatestVersion()}>
            Load latest version
          </button>
        </div>
      )}
      {/* a tab that changed says it's a draft too */}
      {savedAs && !tabChanged && (
        <div class="notice notice-action">
          <span>You’re carrying on from your saved draft.</span>
          <button type="button" class="link-button" onClick={() => void discardDraft()}>
            Discard
          </button>
        </div>
      )}
      {draftError && <p class="status error">{draftError}</p>}

      {mode === 'new' && !savedAs && !changed && !showPreview && drafts.length > 0 && (
        <p class="notice">
          <a href={DRAFTS_PATH}>You have {drafts.length === 1 ? '1 draft' : `${drafts.length} drafts`}</a>
        </p>
      )}

      {/* one card at a time */}
      {creating && !savedAs && <TabGuideCard />}
      {fixedTab && !hasPendingFix && !replacesEarlierFix && declinedReason === null && !savedAs && !tabChanged && (
        <aside class="notice fix-reminder" aria-label="What a fix can change">
          <strong>This changes the tab for everyone</strong>
          <p>{FIX_REMINDER_TEXT[fixLimitOf(fixedTab, uid, account.isAdmin)]}</p>
          <button type="button" class="link-button" disabled={submitting} onClick={() => makeNewVersion(false)}>
            Is it a preference? Make it a new version
          </button>
        </aside>
      )}

      {/* what's sent is what was there when it was submitted, so nothing can change until it's known how that went */}
      {submitting && !showReview && (
        <p class="status" role="status">
          Submitting…
        </p>
      )}
      <div class="detail-chips" role="toolbar" aria-label="Tab details" inert={submitting}>
        {canChangeSong && (
          <DetailChip needsAttention={reviewed && (picked.kind === 'none' || problems.includes('noGenre'))} onClick={() => setOpenDetail('song')}>
            {song ? `♪ ${song.songName}` : 'Pick song'}
          </DetailChip>
        )}
        {creating && <DetailChip onClick={() => setOpenDetail('type')}>{kindLabel(tabKind)}</DetailChip>}
        {mode === 'fix' && <DetailChip onClick={() => setOpenDetail('summary')}>{summary.trim() ? 'What did you change?' : 'Describe your fix'}</DetailChip>}
        <DetailChip needsAttention={reviewed && !details.difficulty} onClick={() => setOpenDetail('difficulty')}>
          {details.difficulty ? capitalize(details.difficulty) : 'Set difficulty'}
        </DetailChip>
        {hasTunings(type) && (
          <DetailChip needsAttention={reviewed && !tuningFits(type, details.tuning)} onClick={() => setOpenDetail('tuning')}>
            {details.tuning ? tuningLabel(details.tuning) : 'Set tuning'}
          </DetailChip>
        )}
        <DetailChip onClick={() => setOpenDetail('capo')}>Capo: {capoText(details.capo)}</DetailChip>
        <DetailChip needsAttention={reviewed && problems.includes('noDescription')} onClick={() => setOpenDetail('description')}>{details.versionDescription.trim() ? 'Description' : 'Add description'}</DetailChip>
        <button
          type="button"
          class="detail-chip"
          title="Reads ChordPro, Ultimate Guitar ([ch] and [tab] tags) and plain text files with chords above the lyrics. PDFs, images and Guitar Pro files can’t be imported."
          onClick={() => fileInput.current?.click()}
        >
          Import file…
        </button>
        <input
          ref={fileInput}
          type="file"
          accept={TAB_FILE_ACCEPT}
          hidden
          onChange={(e) => {
            const file = e.currentTarget.files?.[0];
            // so picking the same file again imports it again
            e.currentTarget.value = '';
            if (file) void importFile(file);
          }}
        />
      </div>
      {importError && <p class="status error">{importError}</p>}

      <div class="create-editor" inert={submitting}>
        {showPreview ? (
          <>
            <TabPreview content={markup} />
            <div class="editor-footer">
              <span />
              {reviewButton}
            </div>
          </>
        ) : (
          <DocumentEditor
            state={doc}
            onChange={changeDoc}
            onMoveCursor={moveCursorInDoc}
            onInsertTablature={addTablature}
            // their keys work from anywhere on the page, which `inert` doesn't stop
            onUndo={() => !submitting && goThroughHistory('undo')}
            onRedo={() => !submitting && goThroughHistory('redo')}
            footerEnd={reviewButton}
            changeTuningLabel={creating ? 'Change instrument or tuning' : hasTunings(type) ? 'Change tuning' : null}
            onChangeStaffTuning={setTuningStaff}
            onDeleteStaff={removeStaff}
            fretPadDisplay={fretPadDisplay}
            onFretPadDisplayChange={setFretPadDisplay}
          />
        )}
      </div>

      {openDetail === 'song' && (
        <Modal title="Song" onClose={() => setOpenDetail(null)}>
          <SongDialogContent
            loadFailure={songState.kind === 'notFound' || songState.kind === 'error' ? songState.kind : null}
            picked={picked}
            query={songPickerQuery}
            onQueryChange={setSongPickerQuery}
            newSong={newSong && picked.kind === 'none' && !importedSong}
            imported={importedSong}
            onPick={(next) => {
              setPicked(next);
              setOpenDetail(null);
            }}
            onCancel={() => setOpenDetail(null)}
          />
        </Modal>
      )}
      {openDetail && openDetail !== 'song' && (
        <DetailDialog
          detail={openDetail}
          details={details}
          tabKind={tabKind}
          tunings={tuningsForType(type)}
          onTabKind={(kind, done) => {
            setTabKind(kind);
            // a tuning for the old type's instrument doesn't fit the new one
            setDetails((d) => (tuningFits(kindType(kind), d.tuning) ? d : { ...d, tuning: '' }));
            if (done) setOpenDetail(null);
          }}
          summary={summary}
          onDetailsChange={(change) => setDetails((d) => ({ ...d, ...change }))}
          onSummaryChange={setSummary}
          onTuning={chooseTuning}
          onClose={() => {
            setOpenDetail(null);
            setTuningRequest(null);
          }}
        />
      )}

      {tuningStaff !== null && (
        <StaffTuningDialog
          tabKind={creating ? tabKind : null}
          type={type}
          tuning={details.tuning}
          otherStavesHaveNotes={hasNotesOutside(doc.content, tuningStaff)}
          onChange={(kind, tuning, wholeTab) => changeStaffTuning(tuningStaff, kind ?? tabKind, tuning, wholeTab)}
          onClose={() => setTuningStaff(null)}
        />
      )}

      {showReview && (
        <ReviewDialog
          mode={mode}
          song={song}
          songIsNew={picked.kind === 'new'}
          problems={problems}
          details={details}
          tabKind={creating ? tabKind : null}
          keepPrivate={keepPrivate}
          onKeepPrivateChange={creating ? setKeepPrivate : undefined}
          hint={reviewHint(mode, ownTab, publishes)}
          resubmits={ownTab?.status === REJECTED}
          publishes={publishes}
          replacesEarlierFix={replacesEarlierFix}
          onSignIn={keepDraftForSignIn}
          signedIn={!!uid}
          signInReady={account.ready}
          submission={submission}
          onMakeNewVersion={isBigFix ? () => makeNewVersion(true) : undefined}
          failed={text.failed}
          onFix={(problem) => {
            setShowReview(false);
            setShowPreview(false);
            setOpenDetail(PROBLEM_DETAIL[problem]);
          }}
          onSubmit={submit}
          onClose={() => setShowReview(false)}
        />
      )}

      {leaving && (
        <Modal title="Save as a draft?" onClose={() => setLeaving(null)}>
          <p>A draft stays {inThisPlace()}. To go on with it, start a new tab and open your drafts.</p>
          <div class="actions">
            <button type="button" class="danger" onClick={() => discardAndLeave(leaving.leave)}>
              Discard
            </button>
            <button type="button" onClick={() => setLeaving(null)}>
              Keep editing
            </button>
            <button type="button" class="primary" onClick={() => saveDraftAndLeave(leaving.leave)}>
              Save draft
            </button>
          </div>
        </Modal>
      )}
      {submission.kind === 'done' && mode === 'fix' && <FixSubmittedDialog tabId={submission.tabId} published={submission.published} />}
      {submission.kind === 'done' && creating && <TabCreatedDialog tabId={submission.tabId} isPrivate={keepPrivate} published={submission.published} />}
    </section>
  );
}

/** Shown to an admin whose submission waits for review after all */
const NOT_PUBLISHED = 'Couldn’t publish it now, so it’s waiting for review.';

/** What submitting does. `publishes` if it isn't reviewed first. */
function reviewHint(mode: Mode, ownTab: Tab | null, publishes: boolean): string {
  if (publishes) {
    return mode === 'fix' ? 'Your fix replaces this tab for everyone right away.' : 'It’s published right away, without a review.';
  }
  switch (mode) {
    case 'edit':
      if (ownTab?.status === REJECTED) return 'Moderators will review your tab again.';
      return ownTab?.status === PENDING
        ? 'Your tab is waiting for review. Moderators will review it as it is when they get to it.'
        : 'Only you and the people you share it with can see this tab.';
    case 'fix':
      return 'Fixes are reviewed by moderators. Once yours is approved, it replaces this tab.';
    case 'new':
    case 'version':
      return 'It will be added to your Favorites so you can find it.';
  }
}

/** A chip for a detail of the tab, marked once the user has tried to submit without it */
function DetailChip({ needsAttention = false, onClick, children }: { needsAttention?: boolean; onClick: () => void; children: ComponentChildren }) {
  return (
    <button type="button" class={`detail-chip${needsAttention ? ' needs-attention' : ''}`} onClick={onClick}>
      {needsAttention && <span aria-hidden="true">⚠ </span>}
      {children}
    </button>
  );
}

const DETAIL_TEXT: Record<Exclude<Detail, 'song'>, { title: string; hint: string }> = {
  type: { title: 'Type', hint: 'Chords above the lyrics, or tablature. For tablature, also pick the instrument it’s for.' },
  difficulty: { title: 'Difficulty', hint: 'How hard this version is to play, so players can find one at their level.' },
  tuning: { title: 'Tuning', hint: 'How the strings are tuned for this version, from the lowest string to the highest.' },
  capo: { title: 'Capo', hint: 'The fret the capo goes on. Write the chord shapes you play with the capo on.' },
  description: { title: 'Description', hint: 'What makes this version different than other versions of this song?' },
  summary: { title: 'What did you change?', hint: 'Optional. Helps moderators review your fix.' },
};

/** The dialog for changing one detail of the tab (the app's `TabDetailSheet`) */
function DetailDialog({
  detail,
  details,
  tabKind,
  tunings: typeTunings,
  onTabKind,
  summary,
  onDetailsChange,
  onSummaryChange,
  onTuning,
  onClose,
}: {
  detail: Exclude<Detail, 'song'>;
  details: Details;
  tabKind: NewTabKind;
  /** The tunings the tab's type can have */
  tunings: { value: string; label: string }[];
  /** `done` once the choice is complete: picking Tabs still needs an instrument */
  onTabKind: (kind: NewTabKind, done: boolean) => void;
  summary: string;
  onDetailsChange: (change: Partial<Details>) => void;
  onSummaryChange: (summary: string) => void;
  onTuning: (tuning: string) => void;
  onClose: () => void;
}) {
  const { title, hint } = DETAIL_TEXT[detail];
  const { tuning, capo } = details;
  const [showDifficulties, setShowDifficulties] = useState(false);
  // a tuning the list doesn't have (from an existing tab) stays selectable
  const tunings = !tuning || typeTunings.some((t) => t.value === tuning) ? typeTunings : [...typeTunings, { value: tuning, label: tuningLabel(tuning) }];
  const done = (
    <div class="actions">
      <button type="button" class="primary" onClick={onClose}>
        Done
      </button>
    </div>
  );
  return (
    <Modal title={title} onClose={onClose}>
      <div class="detail-hint">
        <p class="hint">{hint}</p>
        {detail === 'difficulty' && (
          <button
            type="button"
            class="icon-button"
            title="What the levels mean"
            aria-label="What the levels mean"
            aria-expanded={showDifficulties}
            onClick={() => setShowDifficulties((show) => !show)}
          >
            <Icon name="info" />
          </button>
        )}
      </div>
      {detail === 'type' && (
        <>
          <Choices
            options={[
              { value: 'chords', label: 'Chords' },
              { value: 'tabs', label: 'Tabs' },
            ]}
            selected={isTabsKind(tabKind) ? 'tabs' : 'chords'}
            onSelect={(choice) => {
              if (choice === 'chords') onTabKind('chords', true);
              else if (!isTabsKind(tabKind)) onTabKind('guitarTabs', false);
            }}
          />
          {isTabsKind(tabKind) && (
            <div class="sub-choices">
              <h3>Instrument</h3>
              <TablatureInstrumentPicker kind={tabKind} type={kindType(tabKind)} tuning={tuning} onKind={(kind) => onTabKind(kind, false)} onTuning={(t) => onDetailsChange({ tuning: t })} />
              {done}
            </div>
          )}
        </>
      )}
      {detail === 'difficulty' && (
        <Choices
          options={DIFFICULTIES.map((d) => ({ value: d, label: capitalize(d), supporting: showDifficulties ? DIFFICULTY_TEXT[d] : undefined }))}
          selected={details.difficulty}
          onSelect={(difficulty) => {
            onDetailsChange({ difficulty: difficulty as Difficulty });
            onClose();
          }}
        />
      )}
      {detail === 'tuning' && (
        <Choices options={tunings.map((t) => ({ value: t.value, label: t.label, supporting: t.label === t.value ? undefined : t.value }))} selected={tuning} onSelect={onTuning} />
      )}
      {detail === 'capo' && (
        <>
          <div class="capo-stepper">
            <button type="button" aria-label="Lower the capo" disabled={capo <= 0} onClick={() => onDetailsChange({ capo: toCapo(capo - 1) })}>
              −
            </button>
            <output aria-live="polite">{capo === 0 ? 'No capo' : `Fret ${capo}`}</output>
            <button type="button" aria-label="Raise the capo" disabled={capo >= MAX_CAPO} onClick={() => onDetailsChange({ capo: toCapo(capo + 1) })}>
              +
            </button>
          </div>
          {done}
        </>
      )}
      {detail === 'description' && (
        <>
          <textarea
            class="detail-text"
            rows={5}
            value={details.versionDescription}
            maxLength={MAX_DESCRIPTION_LENGTH}
            aria-label="Description"
            autoFocus
            onInput={(e) => onDetailsChange({ versionDescription: e.currentTarget.value })}
          />
          {done}
        </>
      )}
      {detail === 'summary' && (
        <>
          <textarea
            class="detail-text"
            rows={3}
            value={summary}
            maxLength={MAX_SUMMARY_LENGTH}
            aria-label="What did you change?"
            autoFocus
            onInput={(e) => onSummaryChange(e.currentTarget.value)}
          />
          {done}
        </>
      )}
    </Modal>
  );
}

/** Picks the instrument and tuning tablature is for, as chords' are picked (the app's `TablatureInstrumentPicker`) */
function TablatureInstrumentPicker({
  kind,
  type,
  tuning,
  onKind,
  onTuning,
}: {
  /** Null if only the tuning can be picked */
  kind: NewTabKind | null;
  /** The type whose tunings to pick from */
  type: string;
  tuning: string;
  onKind: (kind: NewTabKind) => void;
  onTuning: (tuning: string) => void;
}) {
  return (
    <div class="chord-instrument-picker">
      <InstrumentTuningPicker
        instruments={kind ? NEW_TAB_KINDS.filter((k) => isTabsKind(k.value)).map((k) => ({ value: k.value, label: k.instrument })) : []}
        instrument={kind ?? DEFAULT_TAB_KIND}
        onInstrument={onKind}
        tunings={tuningsForType(type).map((t) => ({ value: t.value, label: t.label === t.value ? t.value : `${t.label} (${t.value})` }))}
        tuning={tuning}
        onTuning={onTuning}
      />
    </div>
  );
}

/** Asks which instrument and tuning a staff of tablature is for, and whether the rest of the tab is too (the app's `StaffTuningSheet`) */
function StaffTuningDialog({
  tabKind,
  type,
  tuning,
  otherStavesHaveNotes,
  onChange,
  onClose,
}: {
  /** What a new tab is; null for a fix or an edit, which can only change the tuning */
  tabKind: NewTabKind | null;
  /** The tab's type now */
  type: string;
  /** The tab's tuning now, or empty */
  tuning: string;
  /** Whether changing the whole tab renames the strings under other notes */
  otherStavesHaveNotes: boolean;
  /** `kind` is null if only the tuning can change */
  onChange: (kind: NewTabKind | null, tuning: string, wholeTab: boolean) => void;
  onClose: () => void;
}) {
  // tablature in a chords tab is for guitar
  const [kind, setKind] = useState<NewTabKind | null>(tabKind === 'chords' ? 'guitarTabs' : tabKind);
  const [chosen, setChosen] = useState(tuning);
  const newType = kind ? kindType(kind) : type;
  const fits = tuningFits(newType, chosen);
  return (
    <Modal title={kind ? 'Change instrument or tuning' : 'Change tuning'} onClose={onClose}>
      <p class="hint">Renames the strings and keeps the frets as written. Strings the new instrument doesn’t have are removed, with their notes.</p>
      <TablatureInstrumentPicker
        kind={kind}
        type={newType}
        tuning={chosen}
        onKind={(next) => {
          setKind(next);
          if (!tuningFits(kindType(next), chosen)) setChosen(tuningsForType(kindType(next))[0]?.value ?? NO_TUNING);
        }}
        onTuning={setChosen}
      />
      {otherStavesHaveNotes && <p class="notice">Other tablature in this tab already has notes. Changing the whole tab renames its strings too, but doesn’t move its notes.</p>}
      <div class="actions">
        <button type="button" disabled={!fits} onClick={() => onChange(kind, chosen, false)}>
          Only this tablature
        </button>
        <button type="button" class="primary" disabled={!fits} onClick={() => onChange(kind, chosen, true)}>
          Change the whole tab
        </button>
      </div>
    </Modal>
  );
}

/** One of a few options, picked by clicking it */
function Choices({ options, selected, onSelect }: { options: { value: string; label: string; supporting?: string }[]; selected: string; onSelect: (value: string) => void }) {
  return (
    <div class="choices" role="radiogroup">
      {options.map((option) => (
        <button key={option.value} type="button" role="radio" aria-checked={option.value === selected} onClick={() => onSelect(option.value)}>
          <span class="choice-label">{option.label}</span>
          {option.supporting && <span class="hint">{option.supporting}</span>}
        </button>
      ))}
    </div>
  );
}

/**
 * Shown before submitting (the app's `ReviewTabSheet`): what's still missing, with a way to fix each,
 * the tab's details, and the submit button
 */
function ReviewDialog({
  mode,
  song,
  songIsNew,
  problems,
  details,
  tabKind,
  keepPrivate,
  onKeepPrivateChange,
  hint,
  resubmits,
  publishes,
  replacesEarlierFix,
  onSignIn,
  signedIn,
  signInReady,
  submission,
  onMakeNewVersion,
  failed,
  onFix,
  onSubmit,
  onClose,
}: {
  mode: Mode;
  song: { songName: string; artistName: string } | null;
  songIsNew: boolean;
  problems: SubmitProblem[];
  details: Details;
  /** What a new tab is; null for a fix or an edit, which keep the tab's type */
  tabKind: NewTabKind | null;
  keepPrivate: boolean;
  /** Set for a new tab, which can be kept private */
  onKeepPrivateChange?: (keepPrivate: boolean) => void;
  hint: string;
  /** Whether an edit sends the user's declined tab for review again, rather than just being saved */
  resubmits: boolean;
  /** Whether submitting publishes it at once, as an admin's */
  publishes: boolean;
  /** Whether a fix replaces an earlier one of the user's, which isn't filled in */
  replacesEarlierFix: boolean;
  /** The user is leaving to sign in */
  onSignIn: () => void;
  signedIn: boolean;
  signInReady: boolean;
  submission: Submission;
  /** Set for a fix that's better as a new version */
  onMakeNewVersion?: () => void;
  failed: string;
  onFix: (problem: SubmitProblem) => void;
  onSubmit: () => void;
  onClose: () => void;
}) {
  const { isAdmin } = useAccount();
  const submitting = submission.kind === 'submitting';
  /** Whether moderators get it, rather than it only being saved */
  const submits = mode === 'fix' || resubmits || (mode !== 'edit' && !keepPrivate);
  const submitText = publishes ? (mode === 'fix' ? 'Publish fix' : 'Publish') : mode === 'fix' ? 'Submit fix' : mode === 'edit' ? (resubmits ? 'Submit for review' : 'Save changes') : keepPrivate ? 'Save private tab' : 'Submit for review';
  return (
    <Modal title={publishes ? 'Ready to publish?' : submits ? 'Ready to submit?' : 'Ready to save?'} onClose={onClose} class="review-dialog">
      {song?.songName && (
        <p class="artist">
          {song.songName} · {song.artistName}
          {songIsNew && <span class="hint review-note">{publishes ? 'New song: it’s added along with your tab.' : 'New song: it’s added along with your tab, and shows in search once it’s reviewed.'}</span>}
        </p>
      )}
      <ul class="review-problems">
        {problems.length === 0 && (
          <li class="ready">
            <span aria-hidden="true">✓</span> Everything’s filled in.
          </li>
        )}
        {problems.map((problem) => (
          <li key={problem} class="problem">
            <span aria-hidden="true">⚠</span>
            <span class="problem-text">{PROBLEM_TEXT[problem]}</span>
            {problem !== 'songNotLoaded' && problem !== 'tabNotLoaded' && (
              <button type="button" class="link-button" onClick={() => onFix(problem)}>
                Fix
              </button>
            )}
          </li>
        ))}
      </ul>
      <dl class="review-details">
        {tabKind && (
          <>
            <dt>Type</dt>
            <dd>{kindLabel(tabKind)}</dd>
          </>
        )}
        {details.difficulty && (
          <>
            <dt>Difficulty</dt>
            <dd>{capitalize(details.difficulty)}</dd>
          </>
        )}
        {details.tuning && (
          <>
            <dt>Tuning</dt>
            <dd>{tuningLabel(details.tuning) === details.tuning ? details.tuning : `${tuningLabel(details.tuning)} (${details.tuning})`}</dd>
          </>
        )}
        <dt>Capo</dt>
        <dd>{capoText(details.capo)}</dd>
      </dl>
      {details.versionDescription.trim() && <p class="hint review-description">{details.versionDescription}</p>}
      {onKeepPrivateChange && (
        <label class="switch-row">
          <span>
            <strong>🔒 Keep private</strong>
            <span class="hint">{keepPrivateHint(keepPrivate, isAdmin)}</span>
          </span>
          <input type="checkbox" role="switch" checked={keepPrivate} onChange={(e) => onKeepPrivateChange(e.currentTarget.checked)} />
        </label>
      )}
      {onMakeNewVersion && (
        <div class="notice big-fix">
          <strong>This is a big change</strong>
          <p>
            {publishes ? 'It replaces the tab for everyone.' : 'Moderators may decline a fix this big.'} As a new version, it gets its own place beside the
            original.
          </p>
          <button type="button" disabled={submitting} onClick={onMakeNewVersion}>
            Make it a new version
          </button>
        </div>
      )}
      <p class="hint">
        {hint} Only submit tabs you wrote or have the right to share. <a href="/dmca">Copyright policy</a>
      </p>
      <TermsNotice doing="saving or submitting" />
      {submission.kind === 'error' && (
        <p class="status error">
          {failed} {submission.message}
        </p>
      )}
      {replacesEarlierFix && submission.kind !== 'done' && <p class="notice">{REPLACES_EARLIER_FIX}</p>}
      {signInReady && !signedIn ? (
        <SignInToSubmit onSignIn={onSignIn} />
      ) : (
        <div class="actions">
          <button type="button" class="primary" disabled={problems.length > 0 || !signedIn || submitting || submission.kind === 'done'} onClick={onSubmit}>
            {submitting ? (publishes ? 'Publishing…' : submits ? 'Submitting…' : 'Saving…') : submitText}
          </button>
        </div>
      )}
    </Modal>
  );
}

function keepPrivateHint(keepPrivate: boolean, isAdmin: boolean): string {
  if (isAdmin) return keepPrivate ? 'Only you can see this tab. You can publish it later.' : 'Everyone can find it in search within a few minutes.';
  return keepPrivate ? 'Only you can see this tab. You can submit it for review later.' : 'Moderators review it, then everyone can find it in search.';
}

/** A song's name, linking to the song for the accounts that have song pages (Pro). */
function SongLink({ name, songId }: { name: string; songId: string | undefined }) {
  const { isPlus } = useAccount();
  return isPlus && songId ? <a href={songUrl(songId)}>{name}</a> : <>{name}</>;
}

/** Picking the song a new tab is for, in its dialog (the app's `SongPickerSheet`) */
function SongDialogContent({
  loadFailure,
  picked,
  query,
  onQueryChange,
  newSong,
  imported,
  onPick,
  onCancel,
}: {
  /** Why the song the page was opened for isn't picked, if it was opened for one */
  loadFailure: 'notFound' | 'error' | null;
  picked: PickedSong;
  query: string;
  onQueryChange: (query: string) => void;
  /** Open on the new song's fields, named after `query` */
  newSong: boolean;
  /** The song an imported file names: the picker searches for it, and picks it if it's the one song found */
  imported: ImportedSong | null;
  onPick: (song: PickedSong) => void;
  onCancel: () => void;
}) {
  /** The imported file's song, until the first search for it has found songs */
  const lookingFor = useRef<TabFileSong | null>(imported?.song ?? null);
  const song = pickedSongNames(picked);
  return (
    <div class="song-field">
      {loadFailure === 'notFound' && !song && <p class="status">That song wasn’t found. Pick the song this is a tab of.</p>}
      {loadFailure === 'error' && !song && <p class="status error">Couldn’t load the song. Pick it again, or check your connection.</p>}
      {song && (
        <p class="picked-song">
          <span>
            <strong>
              <SongLink name={song.songName} songId={picked.kind === 'existing' ? picked.songId : undefined} />
            </strong>{' '}
            by {song.artistName}
            {picked.kind === 'new' && <span class="chip">New song</span>}
          </span>
        </p>
      )}
      <SongPicker
        // a new picker for each imported file, so its new song's fields start from the file's
        key={imported?.revision ?? 0}
        picked={picked}
        query={query}
        onQueryChange={onQueryChange}
        startNewSong={newSong}
        newSongName={imported?.song.title}
        newSongArtist={imported?.song.artist ?? ''}
        onFound={(songs) => {
          const fileSong = lookingFor.current;
          lookingFor.current = null;
          const match = fileSong && picked.kind === 'none' ? importedSongMatch(fileSong, songs) : null;
          if (match) onPick({ kind: 'existing', songId: match.id, songName: match.songName, artistName: match.artistName });
        }}
        onPick={onPick}
        onCancel={onCancel}
      />
    </div>
  );
}

function FixSubmittedDialog({ tabId, published }: { tabId: string; published: boolean }) {
  const { isAdmin } = useAccount();
  const backToTab = () => navigate(tabUrl(tabId), true);
  return (
    <Modal title={published ? 'Fix published' : 'Fix submitted'} onClose={backToTab}>
      {published ? (
        <p>Thanks! Everyone sees the tab with your fix now.</p>
      ) : isAdmin ? (
        <p>It couldn’t be published right away, so it’s waiting for review.</p>
      ) : (
        <p>Thanks! Moderators will review your fix. Once it’s approved, it replaces this tab.</p>
      )}
      <div class="actions">
        <button type="button" class="primary" onClick={backToTab}>
          Back to the tab
        </button>
      </div>
    </Modal>
  );
}

function TabCreatedDialog({ tabId, isPrivate, published }: { tabId: string; isPrivate: boolean; published: boolean }) {
  const openTab = () => navigate(tabUrl(tabId), true);
  return (
    <Modal title={published ? 'Tab published!' : 'Tab created!'} onClose={openTab}>
      {published ? (
        <p>Thanks! Everyone can find your tab in search within a few minutes.</p>
      ) : isPrivate ? (
        <p>
          Your private tab has been saved and added to your favorites. Only you can see it until you share it or submit it for
          review. Keep it in your favorites to find it again, since private tabs don’t show up in search.
        </p>
      ) : (
        <p>
          Your tab has been created and added to your favorites. It won’t be visible in search until moderators approve it,
          so don’t remove it from your favorites or you won’t be able to find it again.
        </p>
      )}
      <div class="actions">
        <button type="button" class="primary" onClick={openTab}>
          Check it out
        </button>
      </div>
    </Modal>
  );
}
