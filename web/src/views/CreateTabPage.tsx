import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { useAccount } from '../account/account';
import { createTab, fetchMyTabFix, fetchSongInfo, songWriter, submitTabFix, updateOwnTab } from '../data/create';
import { fetchTab, refreshTab, type Tab } from '../data/tabs';
import { OfflineError } from '../model/errors';
import { canEditDirectly } from '../model/sharing';
import { PENDING } from '../model/tab';
import {
  DIFFICULTIES,
  MAX_CAPO,
  MAX_DESCRIPTION_LENGTH,
  MAX_SUMMARY_LENGTH,
  STANDARD_TUNING,
  TUNINGS,
  tuningFromString,
  validateNewTab,
  validateOwnTabEdit,
  validateTabFix,
  type Difficulty,
  type NewTabFields,
  type SongInfo,
} from '../model/newTab';
import { chordChoice } from '../model/chordInstruments';
import { importedSongMatch, NO_SONG, pickedSongNames, songIdToSubmit, type PickedSong } from '../model/songPicker';
import { isFavorite, toggleFavorite } from '../model/playlists';
import { parseTabContent } from '../model/tabContent';
import { emptyDocument, usedChords, type EditorMode, type TabDocument } from '../model/tabDocument';
import {
  MAX_TAB_FILE_BYTES,
  readTabFile,
  songOfTabFile,
  TAB_FILE_ACCEPT,
  tabFileProblem,
  type ImportedTab,
  type TabFileSong,
} from '../model/tabFile';
import { insertChordTag, parseMarkup, serializeMarkup } from '../model/tabMarkup';
import { guardNavigation, navigate } from '../router';
import { updateLibrary } from '../store/library';
import { usePreferences } from '../store/settings';
import { ChordDialog } from './components/ChordDialog';
import { Modal } from './components/Modal';
import { SignInToSubmit } from './components/SignInToSubmit';
import { TabContentBlocks } from './components/TabContentBlocks';
import { useTitle } from './components/useTitle';
import { ChordPicker, VisualTabEditor } from './components/VisualTabEditor';
import { songUrl, tabUrl } from './routes';
import { SongPicker } from './SongPicker';
import { capitalize } from './text';

/**
 * What the page is for: a tab of a song picked in the editor (`new`), another version of a song,
 * which can start from an existing tab's content (`version`), a fix to someone's tab (`fix`), or
 * changes to your own private or pending tab (`edit`). A fix and an edit start from the tab as it is.
 */
type Mode = 'new' | 'version' | 'fix' | 'edit';

const MODE_TEXT: Record<Mode, { title: string; heading: string; submit: string; failed: string }> = {
  new: { title: 'Create tab', heading: 'Create tab', submit: 'Save tab', failed: 'Couldn’t create tab.' },
  version: { title: 'Create tab', heading: 'New version', submit: 'Save tab', failed: 'Couldn’t create tab.' },
  fix: { title: 'Suggest a fix', heading: 'Suggest a fix', submit: 'Submit fix', failed: 'Couldn’t submit your fix.' },
  edit: { title: 'Edit tab', heading: 'Edit tab', submit: 'Save changes', failed: 'Couldn’t save your changes.' },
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

type Submission = { kind: 'idle' } | { kind: 'submitting' } | { kind: 'error'; message: string } | { kind: 'done'; tabId: string };

/** The markup string is the source of truth; the visual editor's document writes back to it on every edit. */
interface Editor {
  mode: EditorMode;
  content: string;
  document: TabDocument;
}

/** Everything about a tab but its content, which the editor holds */
type Details = Omit<NewTabFields, 'content'>;

const toDifficulty = (value: string): Difficulty | '' => ((DIFFICULTIES as readonly string[]).includes(value) ? (value as Difficulty) : '');

const toCapo = (capo: number) => Math.min(MAX_CAPO, Math.max(0, Math.trunc(capo)));

/**
 * Write a new tab, for `songId` or a song picked in the editor (the song picker starts with
 * `songQuery`, describing a new song by that name if `newSong`), or a new version of `songId`
 * starting from `fromTabId`; suggest a fix to `fixTabId`; or edit your own private or pending tab
 * `editTabId` (the app's Create Tab Content screen). Only a new tab's song can be changed: a new song
 * and artist are added along with the tab, when it's submitted.
 */
export function CreateTabPage({
  songId,
  songQuery = '',
  newSong = false,
  fromTabId,
  fixTabId,
  editTabId,
}: {
  songId?: string;
  songQuery?: string;
  newSong?: boolean;
  fromTabId?: string;
  fixTabId?: string;
  editTabId?: string;
}) {
  const mode: Mode = fixTabId ? 'fix' : editTabId ? 'edit' : fromTabId ? 'version' : 'new';
  /** The tab a fix or an edit is of */
  const baseTabId = mode === 'fix' ? fixTabId : mode === 'edit' ? editTabId : undefined;
  const creating = mode === 'new' || mode === 'version';
  const canChangeSong = mode === 'new';
  const text = MODE_TEXT[mode];
  const account = useAccount(true);
  const uid = account.user?.uid;
  const [songState, setSongState] = useState<SongState>(songId ? { kind: 'loading' } : { kind: 'none' });
  /** A new tab's song, picked in the editor */
  const [picked, setPickedState] = useState<PickedSong>(NO_SONG);
  /** The picked song as it is now, for submitting, which updates it as the new song is added */
  const pickedRef = useRef<PickedSong>(NO_SONG);
  const setPicked = (song: PickedSong) => {
    pickedRef.current = song;
    setPickedState(song);
  };
  const [editor, setEditor] = useState<Editor>({ mode: 'visual', content: '', document: emptyDocument() });
  const [details, setDetails] = useState<Details>({ versionDescription: '', difficulty: '', tuning: STANDARD_TUNING, capo: 0 });
  const [prefillError, setPrefillError] = useState('');
  const [submission, setSubmission] = useState<Submission>({ kind: 'idle' });
  /** When fixing a tab: what was changed, for the moderators */
  const [summary, setSummary] = useState('');
  /** When fixing or editing a tab: the tab as it is, to tell whether anything was changed */
  const [original, setOriginal] = useState<NewTabFields | null>(null);
  /** When fixing a tab: the user's earlier fix is still waiting for review, and was filled in instead */
  const [hasPendingFix, setHasPendingFix] = useState(false);
  /** When editing your own tab: the tab as it is */
  const [ownTab, setOwnTab] = useState<Tab | null>(null);
  /** New tabs start private; their author can submit them for review later */
  const [keepPrivate, setKeepPrivate] = useState(true);
  /** The content and capo the page was filled in with (from the tab, or the last file imported), to tell whether the user changed them */
  const startedWith = useRef({ content: '', capo: 0 });
  const fileInput = useRef<HTMLInputElement>(null);
  const [importError, setImportError] = useState('');
  /** A file read while the editor has the user's changes, waiting for them to say it may replace them */
  const [pendingImport, setPendingImport] = useState<FileImport | null>(null);
  const [importedSong, setImportedSong] = useState<ImportedSong | null>(null);

  useTitle(text.title);

  const setContent = (content: string) => setEditor((e) => ({ ...e, content, document: parseMarkup(content) }));

  useEffect(() => {
    let cancelled = false;
    if (songId) {
      fetchSongInfo(songId).then(
        (song) => {
          if (cancelled) return;
          setSongState(song ? { kind: 'loaded', song } : { kind: 'notFound' });
          if (song && canChangeSong) setPicked({ kind: 'existing', songId, songName: song.songName, artistName: song.artistName });
        },
        (e) => {
          reportError(e, 'create_tab.song_details');
          if (!cancelled) setSongState({ kind: 'error' });
        },
      );
    }
    if (mode === 'version' && fromTabId) {
      fetchTab(fromTabId).then(
        (tab) => {
          if (cancelled) return;
          if (!tab) {
            setPrefillError('That tab wasn’t found.');
            return;
          }
          setContent(tab.content);
          startedWith.current = { content: tab.content, capo: toCapo(tab.capo) };
          setDetails((d) => ({ ...d, capo: toCapo(tab.capo), tuning: tuningFromString(tab.tuning) ?? STANDARD_TUNING }));
        },
        (e) => {
          reportError(e, 'create_tab.load_source');
          if (!cancelled) setPrefillError(String(e?.message ?? e));
        },
      );
    }
    return () => {
      cancelled = true;
    };
  }, [songId, fromTabId, mode]);

  // A fix starts from the user's earlier fix if it's still waiting for review, or else from the tab.
  // It runs once per source tab: signing in or out afterwards must not replace what was typed. It
  // runs again for the same tab only if filling it in didn't succeed (e.g. an edit needs its author).
  const prefilled = useRef('');
  useEffect(() => {
    const prefillKey = `${mode}:${baseTabId}`;
    if (!baseTabId || !account.ready || prefilled.current === prefillKey) return;
    let cancelled = false;
    // as it is on the server: starting from an older saved copy would undo changes made since
    const current = refreshTab(baseTabId).catch((e) => {
      if (e instanceof OfflineError) return fetchTab(baseTabId);
      throw e;
    });
    Promise.all([current, mode === 'fix' ? fetchMyTabFix(baseTabId).catch(() => null) : null]).then(
      ([tab, pending]) => {
        if (cancelled) return;
        if (!tab) {
          setPrefillError('That tab wasn’t found.');
          return;
        }
        if (mode === 'edit') {
          if (!canEditDirectly(tab, uid)) {
            setPrefillError('Only its author can edit this tab, and only while it’s private or waiting for review.');
            return;
          }
          setOwnTab(tab);
        }
        const tabFields: NewTabFields = {
          content: tab.content,
          versionDescription: tab.versionDescription,
          difficulty: toDifficulty(tab.difficulty),
          tuning: tuningFromString(tab.tuning) ?? tab.tuning,
          capo: toCapo(tab.capo),
        };
        const start = pending ?? tabFields;
        setOriginal(tabFields);
        setHasPendingFix(!!pending);
        setContent(start.content);
        startedWith.current = { content: start.content, capo: start.capo };
        setDetails({
          versionDescription: start.versionDescription,
          difficulty: start.difficulty,
          tuning: start.tuning || STANDARD_TUNING,
          capo: start.capo,
        });
        setSummary(pending?.summary ?? '');
        prefilled.current = prefillKey;
      },
      (e) => {
        reportError(e, 'create_tab.prefill');
        if (!cancelled) setPrefillError(String(e?.message ?? e));
      },
    );
    return () => {
      cancelled = true;
    };
  }, [baseTabId, mode, account.ready, uid]);

  // Warn before leaving the page (reload, close, a link, Back) with unsaved work.
  /** Set as soon as a submission succeeds, before the page re-renders, so leaving after it isn't questioned */
  const submitted = useRef(false);
  const dirty = editor.content !== '' && editor.content !== original?.content && submission.kind !== 'done';
  useEffect(() => {
    if (!dirty) return;
    const warn = (e: BeforeUnloadEvent) => e.preventDefault();
    window.addEventListener('beforeunload', warn);
    const removeGuard = guardNavigation(() => submitted.current || window.confirm('Discard this tab? What you wrote hasn’t been submitted.'));
    return () => {
      window.removeEventListener('beforeunload', warn);
      removeGuard();
    };
  }, [dirty]);

  const song = canChangeSong ? pickedSongNames(picked) : songState.kind === 'loaded' ? songState.song : null;
  const fields: NewTabFields = { content: editor.content, ...details };

  /** Why the tab can't be submitted yet, or null if it can */
  const findProblem = (): string | null => {
    // once loading the tab has failed (its error is shown above), it's no longer "loading"
    const notLoaded = prefillError ? 'The tab couldn’t be loaded.' : 'Loading the tab…';
    if (!uid) return 'Sign in to submit.';
    switch (mode) {
      case 'edit':
        return original && ownTab ? validateOwnTabEdit(fields, original) : notLoaded;
      case 'fix':
        return original ? validateTabFix({ ...fields, summary }, original) : notLoaded;
      case 'new':
      case 'version':
        return validateNewTab(fields, song);
    }
  };
  const problem = findProblem();

  const hint = (): string => {
    switch (mode) {
      case 'edit':
        return ownTab?.status === PENDING
          ? 'Your tab is waiting for review. Moderators will review it as it is when they get to it.'
          : 'Only you and the people you share it with can see this tab.';
      case 'fix':
        return 'Fixes are reviewed by moderators. Once yours is approved, it replaces this tab.';
      case 'new':
      case 'version':
        return keepPrivate
          ? 'Only you can see a private tab, until you share it or submit it for review. It will be added to your Favorites so you can find it.'
          : 'New tabs are reviewed before they appear in search. Yours will be added to your Favorites so you can find it in the meantime.';
    }
  };

  const editDocument = (edit: (d: TabDocument) => TabDocument) =>
    setEditor((e) => {
      const document = edit(e.document);
      return { ...e, document, content: serializeMarkup(document) };
    });

  const setEditorMode = (editorMode: EditorMode) =>
    // switching to the visual editor re-reads the markup, which may have been edited by hand
    setEditor((e) => (editorMode === 'visual' && e.mode !== 'visual' ? { ...e, mode: editorMode, document: parseMarkup(e.content) } : { ...e, mode: editorMode }));

  /**
   * Fill in the content and capo from a file (the app's `prefillImport`): the capo only if the user
   * hasn't changed it, and the song picker from the song the file names, for a new tab with no song
   * picked yet
   */
  const applyImport = ({ imported, song: fileSong }: FileImport) => {
    setContent(imported.content);
    const capo =
      imported.capo !== null && imported.capo >= 0 && imported.capo <= MAX_CAPO && details.capo === startedWith.current.capo ? imported.capo : details.capo;
    setDetails((d) => ({ ...d, capo }));
    startedWith.current = { content: imported.content, capo };
    if (canChangeSong && picked.kind === 'none' && fileSong) setImportedSong((s) => ({ song: fileSong, revision: (s?.revision ?? 0) + 1 }));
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
      const changed = /\S/.test(editor.content) && editor.content !== startedWith.current.content;
      if (changed) setPendingImport(read);
      else applyImport(read);
    } catch (e) {
      // the file the user picked isn't a tab, or couldn't be read: theirs to fix, so not reported
      setImportError(`Couldn’t import the file. ${(e as Error)?.message ?? String(e)}`);
    }
  };

  const submit = async () => {
    if (problem || submission.kind === 'submitting') return;
    setSubmission({ kind: 'submitting' });
    let addingSong = false;
    try {
      if (mode === 'edit' && ownTab) {
        await updateOwnTab(ownTab, fields);
        submitted.current = true;
        setSubmission({ kind: 'done', tabId: ownTab.id });
        navigate(tabUrl(ownTab.id), true);
        return;
      }
      if (baseTabId) {
        await submitTabFix(baseTabId, { ...fields, summary });
        setSubmission({ kind: 'done', tabId: baseTabId });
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
      const tab = await createTab(tabSongId, fields, keepPrivate);
      // Private and pending tabs don't show up in search, so keep the new one in Favorites.
      updateLibrary((lib) => (isFavorite(lib, tab.id) ? lib : toggleFavorite(lib, tab.id, 0)));
      setSubmission({ kind: 'done', tabId: tab.id });
    } catch (e) {
      reportError(e, addingSong ? 'create_tab.add_song' : 'create_tab.submit');
      const message = (e as Error)?.message ?? String(e);
      setSubmission({ kind: 'error', message: addingSong ? `Couldn’t add the new song. ${message}` : message });
    }
  };

  if (songState.kind === 'loading') return <p class="status">Loading…</p>;
  if (!canChangeSong) {
    // a version, a fix and an edit are of a song that's already there
    if (songState.kind === 'notFound') return <p class="status">This song wasn’t found.</p>;
    if (songState.kind === 'error' || songState.kind === 'none')
      return <p class="status error">Couldn’t load this song. Check your connection and try again.</p>;
  }

  return (
    <section class="create-tab">
      <header class="tab-header">
        <h1>{text.heading}</h1>
        {!canChangeSong && song && (
          <p class="artist">
            <SongLink name={song.songName} songId={songId} /> by {song.artistName}
          </p>
        )}
      </header>

      {prefillError && <p class="status error">Couldn’t prefill the tab. {prefillError}</p>}
      {account.ready && !uid && <SignInToSubmit />}
      {hasPendingFix && (
        <p class="notice">You already suggested a fix to this tab, and it’s waiting for review. It’s filled in below; submitting again replaces it.</p>
      )}

      {/* Not a <form>: the chord pickers are forms, and their submit events would bubble up to it. */}
      <div>
        <fieldset class="card stack">
          <legend>Details</legend>
          {canChangeSong && (
            <SongField
              // a song from the link that couldn't be loaded is picked again
              loadFailure={songState.kind === 'notFound' || songState.kind === 'error' ? songState.kind : null}
              startOpen={songState.kind !== 'loaded'}
              picked={picked}
              onPick={setPicked}
              songQuery={songQuery}
              newSong={newSong}
              imported={importedSong}
            />
          )}
          {mode === 'fix' && (
            <label>
              What did you change?
              <textarea
                rows={2}
                value={summary}
                maxLength={MAX_SUMMARY_LENGTH}
                placeholder="Optional. Helps moderators review your fix."
                onInput={(e) => setSummary(e.currentTarget.value)}
              />
            </label>
          )}
          <DetailsFields details={details} onChange={(change) => setDetails((d) => ({ ...d, ...change }))} />
        </fieldset>

        <fieldset class="card">
          <legend>Content</legend>
          <div class="editor-toolbar">
            <div class="segmented" role="group" aria-label="Editor">
              <button type="button" aria-pressed={editor.mode === 'visual'} onClick={() => setEditorMode('visual')}>
                Visual
              </button>
              <button type="button" aria-pressed={editor.mode === 'markup'} onClick={() => setEditorMode('markup')}>
                Markup
              </button>
            </div>
            <button type="button" onClick={() => fileInput.current?.click()}>
              Import from a file…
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
          <p class="hint">
            Import reads ChordPro, Ultimate Guitar ([ch] and [tab] tags) and plain text files with chords above the lyrics. PDFs,
            images and Guitar Pro files can’t be imported.
          </p>
          {importError && <p class="status error">{importError}</p>}
          {editor.mode === 'visual' ? (
            <VisualTabEditor document={editor.document} onEdit={editDocument} />
          ) : (
            <MarkupEditor content={editor.content} onChange={(content) => setEditor((e) => ({ ...e, content }))} />
          )}
        </fieldset>

        <section class="card">
          <h2>Preview</h2>
          <Preview content={editor.content} />
        </section>

        {creating && (
          <label class="inline">
            <input type="checkbox" checked={keepPrivate} onChange={(e) => setKeepPrivate(e.currentTarget.checked)} /> Keep private
          </label>
        )}
        <p class="hint">
          {hint()} {picked.kind === 'new' && 'New song: it’s added along with your tab, and shows in search once it’s reviewed. '}
          Only submit tabs you wrote or have the right to share. <a href="/dmca">Copyright policy</a>
        </p>
        {submission.kind === 'error' && (
          <p class="status error">
            {text.failed} {submission.message}
          </p>
        )}
        <div class="actions">
          <button
            type="button"
            class="primary"
            disabled={!!problem || submission.kind === 'submitting' || submission.kind === 'done'}
            onClick={submit}
          >
            {submission.kind === 'submitting' ? 'Saving…' : text.submit}
          </button>
          {problem && <span class="status">{problem}</span>}
        </div>
      </div>

      {pendingImport && (
        <Modal title="Replace the tab?" onClose={() => setPendingImport(null)}>
          <p>The file’s tab replaces what’s in the editor now.</p>
          <div class="actions">
            <button
              type="button"
              class="primary"
              onClick={() => {
                applyImport(pendingImport);
                setPendingImport(null);
              }}
            >
              Replace
            </button>
            <button type="button" onClick={() => setPendingImport(null)}>
              Cancel
            </button>
          </div>
        </Modal>
      )}
      {submission.kind === 'done' && mode === 'fix' && <FixSubmittedDialog tabId={submission.tabId} />}
      {submission.kind === 'done' && creating && <TabCreatedDialog tabId={submission.tabId} isPrivate={keepPrivate} />}
    </section>
  );
}

/** A song's name, linking to the song for the accounts that have song pages (Pro). */
function SongLink({ name, songId }: { name: string; songId: string | undefined }) {
  const { isPlus } = useAccount();
  return isPlus && songId ? <a href={songUrl(songId)}>{name}</a> : <>{name}</>;
}

/** The song a new tab is for: the picked one with a button to change it, or the picker. */
function SongField({
  loadFailure,
  startOpen,
  picked,
  onPick,
  songQuery,
  newSong,
  imported,
}: {
  /** Why the song the page was opened for isn't picked, if it was opened for one */
  loadFailure: 'notFound' | 'error' | null;
  startOpen: boolean;
  picked: PickedSong;
  onPick: (song: PickedSong) => void;
  /** What the picker starts out searching for, or (if `newSong`) the name of the new song it starts out describing */
  songQuery: string;
  newSong: boolean;
  /** The song an imported file names: the picker opens searching for it, and picks it if it's the one song found */
  imported: ImportedSong | null;
}) {
  const [open, setOpen] = useState(startOpen);
  const [query, setQuery] = useState(songQuery);
  /** The picker opens on the new song's fields (from a `/create/song` link) only the first time */
  const [startNewSong, setStartNewSong] = useState(newSong);
  /** The imported file's song, until the first search for it has found songs */
  const lookingFor = useRef<TabFileSong | null>(null);
  const song = pickedSongNames(picked);

  useEffect(() => {
    if (!imported) return;
    lookingFor.current = imported.song;
    setQuery(imported.song.title);
    setStartNewSong(false);
    setOpen(true);
  }, [imported?.revision]);

  const pick = (next: PickedSong) => {
    onPick(next);
    setOpen(false);
    setStartNewSong(false);
  };
  return (
    <div class="song-field">
      <span class="field-label">Song</span>
      {loadFailure === 'notFound' && !song && <p class="status">That song wasn’t found. Pick the song this is a tab of.</p>}
      {loadFailure === 'error' && !song && <p class="status error">Couldn’t load the song. Pick it again, or check your connection.</p>}
      {open ? (
        <SongPicker
          // a new picker for each imported file, so its new song's fields start from the file's
          key={imported?.revision ?? 0}
          picked={picked}
          query={query}
          onQueryChange={setQuery}
          startNewSong={startNewSong}
          newSongName={imported?.song.title}
          newSongArtist={imported?.song.artist ?? ''}
          onFound={(songs) => {
            const fileSong = lookingFor.current;
            lookingFor.current = null;
            const match = fileSong && picked.kind === 'none' ? importedSongMatch(fileSong, songs) : null;
            if (match) pick({ kind: 'existing', songId: match.id, songName: match.songName, artistName: match.artistName });
          }}
          onPick={pick}
          onCancel={song ? () => setOpen(false) : undefined}
        />
      ) : (
        <div class="picked-song">
          {song ? (
            <span>
              <strong>
                <SongLink name={song.songName} songId={picked.kind === 'existing' ? picked.songId : undefined} />
              </strong>{' '}
              by {song.artistName}
              {picked.kind === 'new' && <span class="chip">New song</span>}
            </span>
          ) : (
            <span class="status">No song picked yet</span>
          )}
          <button type="button" onClick={() => setOpen(true)}>
            {song ? 'Change' : 'Pick song'}
          </button>
        </div>
      )}
    </div>
  );
}

/** The description, difficulty, tuning and capo of a tab. */
function DetailsFields({ details, onChange }: { details: Details; onChange: (change: Partial<Details>) => void }) {
  const { tuning } = details;
  // Tunings the rules accept but the picker doesn't list (prefilled from an existing tab) stay selectable.
  const tuningOptions = TUNINGS.some((t) => t.value === tuning) ? TUNINGS : [...TUNINGS, { value: tuning, label: tuning }];
  return (
    <>
      <label>
        Description
        <textarea
          rows={3}
          value={details.versionDescription}
          maxLength={MAX_DESCRIPTION_LENGTH}
          placeholder="Optional. Background on the song and notes on this version. Keep these out of the tab content."
          onInput={(e) => onChange({ versionDescription: e.currentTarget.value })}
        />
      </label>
      <div class="field-row">
        <label>
          Difficulty
          <select required value={details.difficulty} onChange={(e) => onChange({ difficulty: e.currentTarget.value as Difficulty | '' })}>
            <option value="" disabled>
              Choose…
            </option>
            {DIFFICULTIES.map((d) => (
              <option key={d} value={d}>
                {capitalize(d)}
              </option>
            ))}
          </select>
        </label>
        <label>
          Tuning
          <select value={tuning} onChange={(e) => onChange({ tuning: e.currentTarget.value })}>
            {tuningOptions.map((t) => (
              <option key={t.value} value={t.value}>
                {t.label === t.value ? t.label : `${t.label} (${t.value})`}
              </option>
            ))}
          </select>
        </label>
        <label>
          Capo
          <input
            type="number"
            min={0}
            max={MAX_CAPO}
            step={1}
            value={details.capo}
            onInput={(e) => onChange({ capo: Number.parseInt(e.currentTarget.value, 10) || 0 })}
          />
        </label>
      </div>
    </>
  );
}

function FixSubmittedDialog({ tabId }: { tabId: string }) {
  const backToTab = () => navigate(tabUrl(tabId), true);
  return (
    <Modal title="Fix submitted" onClose={backToTab}>
      <p>Thanks! Moderators will review your fix. Once it’s approved, it replaces this tab.</p>
      <div class="actions">
        <button type="button" class="primary" onClick={backToTab}>
          Back to the tab
        </button>
      </div>
    </Modal>
  );
}

function TabCreatedDialog({ tabId, isPrivate }: { tabId: string; isPrivate: boolean }) {
  const openTab = () => navigate(tabUrl(tabId), true);
  return (
    <Modal title="Tab created!" onClose={openTab}>
      {isPrivate ? (
        <p>
          Your private tab has been created and added to your favorites. Only you can see it until you share it or submit it
          for review, so don’t remove it from your favorites or you won’t be able to find it again.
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

/** Raw markup editing with a chord inserter (the app's Markup mode). */
function MarkupEditor({ content, onChange }: { content: string; onChange: (content: string) => void }) {
  const textarea = useRef<HTMLTextAreaElement>(null);
  const [picking, setPicking] = useState(false);
  const selection = useRef({ start: content.length, end: content.length });
  const used = useMemo(() => usedChords(parseMarkup(content)), [content]);

  const remember = () => {
    const el = textarea.current;
    if (el) selection.current = { start: el.selectionStart, end: el.selectionEnd };
  };

  const insert = (chord: string) => {
    const { start, end } = selection.current;
    const result = insertChordTag(content, Math.min(start, content.length), Math.min(end, content.length), chord);
    onChange(result.text);
    selection.current = { start: result.cursor, end: result.cursor };
    requestAnimationFrame(() => {
      textarea.current?.focus();
      textarea.current?.setSelectionRange(result.cursor, result.cursor);
    });
  };

  return (
    <div class="stack">
      <p class="hint">
        Put a chord before the character it belongs to with <code>{'{ch:Am}'}</code>. Inside <code>[tab]…[/tab]</code>, chords
        are drawn above the lyrics; outside, they're shown inline.
      </p>
      <textarea
        ref={textarea}
        class="markup-input"
        rows={18}
        value={content}
        aria-label="Tab content"
        spellcheck={false}
        onInput={(e) => {
          onChange(e.currentTarget.value);
          remember();
        }}
        onSelect={remember}
        onKeyUp={remember}
        onClick={remember}
      />
      <div class="actions">
        <button type="button" onClick={() => setPicking(true)}>
          Insert chord
        </button>
      </div>
      {picking && (
        <ChordPicker
          title="Insert chord"
          initial=""
          used={used}
          onConfirm={(chord) => {
            setPicking(false);
            insert(chord);
          }}
          onClose={() => setPicking(false)}
        />
      )}
    </div>
  );
}

/** The tab as the tab page will show it. Chords open their diagrams. */
function Preview({ content }: { content: string }) {
  const parsed = useMemo(() => parseTabContent(content), [content]);
  const [prefs, updatePrefs] = usePreferences();
  const [openChord, setOpenChord] = useState<string | null>(null);
  const { isPlus } = useAccount();
  if (parsed.blocks.length === 0) return <p class="status">Nothing to preview yet.</p>;
  return (
    <>
      <TabContentBlocks class="preview" blocks={parsed.blocks} onChord={setOpenChord} />
      {openChord && (
        <ChordDialog
          chord={openChord}
          choice={chordChoice(prefs, isPlus)}
          chordTunings={prefs.chordTunings}
          isPlus={isPlus}
          useFlats={prefs.useFlats}
          onChoiceChange={updatePrefs}
          onClose={() => setOpenChord(null)}
        />
      )}
    </>
  );
}
