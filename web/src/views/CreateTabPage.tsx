import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { useAccount } from '../account/account';
import { createTab, fetchMyTabFix, fetchSongInfo, submitTabFix, updateOwnTab } from '../data/create';
import { fetchTab, type Tab } from '../data/tabs';
import { canEditDirectly } from '../model/sharing';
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
import { isFavorite, toggleFavorite } from '../model/playlists';
import { parseTabContent } from '../model/tabContent';
import { emptyDocument, usedChords, type EditorMode, type TabDocument } from '../model/tabDocument';
import { insertChordTag, parseMarkup, serializeMarkup } from '../model/tabMarkup';
import { navigate } from '../router';
import { updateLibrary } from '../store/library';
import { loadPreferences, savePreferences, type Preferences } from '../store/settings';
import { ChordDialog } from './components/ChordDialog';
import { Modal } from './components/Modal';
import { SignInToSubmit } from './components/SignInToSubmit';
import { TabContentBlocks } from './components/TabContentBlocks';
import { ChordPicker, VisualTabEditor } from './components/VisualTabEditor';

/** `/create/tab?song=<songId>`, optionally starting from an existing tab's content (`&from=<tabId>`). */
export function createTabUrl(songId: string, fromTabId?: string): string {
  const params = new URLSearchParams({ song: songId });
  if (fromTabId) params.set('from', fromTabId);
  return `/create/tab?${params}`;
}

/** `/create/tab?song=<songId>&edit=<tabId>`: the author edits their own private or pending tab in place. */
export function editTabUrl(songId: string, tabId: string): string {
  return `/create/tab?${new URLSearchParams({ song: songId, edit: tabId })}`;
}

/** `/create/tab?song=<songId>&fix=<tabId>`: suggest a fix to a tab, which replaces it once approved. */
export function suggestFixUrl(songId: string, tabId: string): string {
  return `/create/tab?${new URLSearchParams({ song: songId, fix: tabId })}`;
}

type SongState = { kind: 'loading' } | { kind: 'notFound' } | { kind: 'error' } | { kind: 'loaded'; song: SongInfo };

type Submission = { kind: 'idle' } | { kind: 'submitting' } | { kind: 'error'; message: string } | { kind: 'done'; tabId: string };

/** The markup string is the source of truth; the visual editor's document writes back to it on every edit. */
interface Editor {
  mode: EditorMode;
  content: string;
  document: TabDocument;
}

const capitalize = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);

const toDifficulty = (value: string): Difficulty | '' => ((DIFFICULTIES as readonly string[]).includes(value) ? (value as Difficulty) : '');

/**
 * Write a new version of a song, optionally starting from `fromTabId`, suggest a fix to `fixTabId`,
 * or edit your own private or pending tab `editTabId` (the app's Create Tab Content screen).
 */
export function CreateTabPage({
  songId,
  fromTabId,
  fixTabId: fixParam,
  editTabId,
}: {
  songId: string;
  fromTabId?: string;
  fixTabId?: string;
  editTabId?: string;
}) {
  // editing and fixing both start from the tab as it is
  const fixTabId = fixParam ?? editTabId;
  const editing = !!editTabId && !fixParam;
  const account = useAccount(true);
  const uid = account.user?.uid;
  const [songState, setSongState] = useState<SongState>({ kind: 'loading' });
  const [editor, setEditor] = useState<Editor>({ mode: 'visual', content: '', document: emptyDocument() });
  const [versionDescription, setVersionDescription] = useState('');
  const [difficulty, setDifficulty] = useState<Difficulty | ''>('');
  const [tuning, setTuning] = useState(STANDARD_TUNING);
  const [capo, setCapo] = useState(0);
  const [prefillError, setPrefillError] = useState('');
  const [submission, setSubmission] = useState<Submission>({ kind: 'idle' });
  const [summary, setSummary] = useState('');
  /** When fixing a tab: the tab as it is, to tell whether anything was changed */
  const [original, setOriginal] = useState<NewTabFields | null>(null);
  /** When fixing a tab: the user's earlier fix is still waiting for review, and was filled in instead */
  const [hasPendingFix, setHasPendingFix] = useState(false);
  /** When editing your own tab: the tab as it is */
  const [ownTab, setOwnTab] = useState<Tab | null>(null);
  /** New tabs start private; their author can submit them for review later */
  const [keepPrivate, setKeepPrivate] = useState(true);

  useEffect(() => {
    document.title = editing ? 'Edit tab · Tabs Lite' : fixTabId ? 'Suggest a fix · Tabs Lite' : 'Create tab · Tabs Lite';
    let cancelled = false;
    fetchSongInfo(songId).then(
      (song) => !cancelled && setSongState(song ? { kind: 'loaded', song } : { kind: 'notFound' }),
      (e) => {
        reportError(e, 'create_tab.song_details');
        if (!cancelled) setSongState({ kind: 'error' });
      },
    );
    if (fromTabId && !fixTabId) {
      fetchTab(fromTabId).then(
        (tab) => {
          if (cancelled) return;
          if (!tab) {
            setPrefillError('That tab wasn’t found.');
            return;
          }
          setEditor((e) => ({ ...e, content: tab.content, document: parseMarkup(tab.content) }));
          setCapo(Math.min(MAX_CAPO, Math.max(0, Math.trunc(tab.capo))));
          setTuning(tuningFromString(tab.tuning) ?? STANDARD_TUNING);
        },
        (e) => {
          reportError(e, 'create_tab.load_fix');
          if (!cancelled) setPrefillError(String(e?.message ?? e));
        },
      );
    }
    return () => {
      cancelled = true;
    };
  }, [songId, fromTabId, fixTabId]);

  // A fix starts from the user's earlier fix if it's still waiting for review, or else from the tab.
  useEffect(() => {
    if (!fixTabId || !account.ready) return;
    let cancelled = false;
    Promise.all([fetchTab(fixTabId), editing ? null : fetchMyTabFix(fixTabId).catch(() => null)]).then(
      ([tab, pending]) => {
        if (cancelled) return;
        if (!tab) {
          setPrefillError('That tab wasn’t found.');
          return;
        }
        if (editing) {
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
          capo: Math.min(MAX_CAPO, Math.max(0, Math.trunc(tab.capo))),
        };
        const start = pending ?? tabFields;
        setOriginal(tabFields);
        setHasPendingFix(!!pending);
        setEditor((e) => ({ ...e, content: start.content, document: parseMarkup(start.content) }));
        setVersionDescription(start.versionDescription);
        setDifficulty(start.difficulty);
        setTuning(start.tuning || STANDARD_TUNING);
        setCapo(start.capo);
        setSummary(pending?.summary ?? '');
      },
      (e) => {
        reportError(e, 'create_tab.prefill');
        if (!cancelled) setPrefillError(String(e?.message ?? e));
      },
    );
    return () => {
      cancelled = true;
    };
  }, [fixTabId, editing, account.ready, uid]);

  // Warn before leaving the page (reload, close) with unsaved work.
  const dirty = editor.content !== '' && editor.content !== original?.content && submission.kind !== 'done';
  useEffect(() => {
    if (!dirty) return;
    const warn = (e: BeforeUnloadEvent) => e.preventDefault();
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

  const song = songState.kind === 'loaded' ? songState.song : null;
  const fields = { content: editor.content, versionDescription, difficulty, tuning, capo };
  const problem = !uid
    ? 'Sign in to submit.'
    : editing
      ? original && ownTab
        ? validateOwnTabEdit(fields, original)
        : 'Loading the tab…'
      : fixTabId
        ? original
          ? validateTabFix({ ...fields, summary }, original)
          : 'Loading the tab…'
        : validateNewTab(fields, song);

  const editDocument = (edit: (d: TabDocument) => TabDocument) =>
    setEditor((e) => {
      const document = edit(e.document);
      return { ...e, document, content: serializeMarkup(document) };
    });

  const setMode = (mode: EditorMode) =>
    // switching to the visual editor re-reads the markup, which may have been edited by hand
    setEditor((e) => (mode === 'visual' && e.mode !== 'visual' ? { ...e, mode, document: parseMarkup(e.content) } : { ...e, mode }));

  const submit = async () => {
    if (problem || submission.kind === 'submitting') return;
    setSubmission({ kind: 'submitting' });
    try {
      if (editing && ownTab) {
        await updateOwnTab(ownTab, fields);
        setSubmission({ kind: 'done', tabId: ownTab.id });
        navigate(`/tab/${encodeURIComponent(ownTab.id)}`, true);
        return;
      }
      if (fixTabId) {
        await submitTabFix(fixTabId, { ...fields, summary });
        setSubmission({ kind: 'done', tabId: fixTabId });
        return;
      }
      const tab = await createTab(songId, fields, keepPrivate);
      // Private and pending tabs don't show up in search, so keep the new one in Favorites.
      updateLibrary((lib) => (isFavorite(lib, tab.id) ? lib : toggleFavorite(lib, tab.id, 0)));
      setSubmission({ kind: 'done', tabId: tab.id });
    } catch (e) {
      reportError(e, 'create_tab.submit');
      setSubmission({ kind: 'error', message: (e as Error)?.message ?? String(e) });
    }
  };

  if (songState.kind === 'loading') return <p class="status">Loading…</p>;
  if (songState.kind === 'notFound') return <p class="status">This song wasn’t found.</p>;
  if (songState.kind === 'error') return <p class="status error">Couldn’t load this song. Check your connection and try again.</p>;

  // Tunings the rules accept but the picker doesn't list (prefilled from an existing tab) stay selectable.
  const tuningOptions = TUNINGS.some((t) => t.value === tuning) ? TUNINGS : [...TUNINGS, { value: tuning, label: tuning }];

  return (
    <section class="create-tab">
      <header class="tab-header">
        <h1>{editing ? 'Edit tab' : fixTabId ? 'Suggest a fix' : fromTabId ? 'New version' : 'Create tab'}</h1>
        <p class="artist">
          {account.isPlus ? <a href={`/song/${encodeURIComponent(songId)}`}>{songState.song.songName}</a> : songState.song.songName} by{' '}
          {songState.song.artistName}
        </p>
      </header>

      {prefillError && <p class="status error">Couldn’t prefill the tab. {prefillError}</p>}
      {account.ready && !uid && <SignInToSubmit newTab />}
      {hasPendingFix && (
        <p class="notice">You already suggested a fix to this tab, and it’s waiting for review. It’s filled in below; submitting again replaces it.</p>
      )}

      {/* Not a <form>: the chord pickers are forms, and their submit events would bubble up to it. */}
      <div>
        <fieldset class="card stack">
          <legend>Details</legend>
          {fixTabId && !editing && (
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
          <label>
            Description
            <textarea
              rows={3}
              value={versionDescription}
              maxLength={MAX_DESCRIPTION_LENGTH}
              placeholder="Optional. Background on the song and notes on this version. Keep these out of the tab content."
              onInput={(e) => setVersionDescription(e.currentTarget.value)}
            />
          </label>
          <div class="field-row">
            <label>
              Difficulty
              <select required value={difficulty} onChange={(e) => setDifficulty(e.currentTarget.value as Difficulty | '')}>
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
              <select value={tuning} onChange={(e) => setTuning(e.currentTarget.value)}>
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
                value={capo}
                onInput={(e) => setCapo(Number.parseInt(e.currentTarget.value, 10) || 0)}
              />
            </label>
          </div>
        </fieldset>

        <fieldset class="card">
          <legend>Content</legend>
          <div class="segmented" role="group" aria-label="Editor">
            <button type="button" aria-pressed={editor.mode === 'visual'} onClick={() => setMode('visual')}>
              Visual
            </button>
            <button type="button" aria-pressed={editor.mode === 'markup'} onClick={() => setMode('markup')}>
              Markup
            </button>
          </div>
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

        {!fixTabId && (
          <label class="inline">
            <input type="checkbox" checked={keepPrivate} onChange={(e) => setKeepPrivate(e.currentTarget.checked)} /> Keep private
          </label>
        )}
        <p class="hint">
          {editing
            ? ownTab?.status === 'pending'
              ? 'Your tab is waiting for review. Moderators will review it as it is when they get to it.'
              : 'Only you and the people you share it with can see this tab.'
            : fixTabId
              ? 'Fixes are reviewed by moderators. Once yours is approved, it replaces this tab.'
              : keepPrivate
                ? 'Only you can see a private tab, until you share it or submit it for review. It will be added to your Favorites so you can find it.'
                : 'New tabs are reviewed before they appear in search. Yours will be added to your Favorites so you can find it in the meantime.'}{' '}
          Only submit tabs you wrote or have the right to share. <a href="/dmca">Copyright policy</a>
        </p>
        {submission.kind === 'error' && (
          <p class="status error">
            {editing ? 'Couldn’t save your changes.' : fixTabId ? 'Couldn’t submit your fix.' : 'Couldn’t create tab.'} {submission.message}
          </p>
        )}
        <div class="actions">
          <button
            type="button"
            class="primary"
            disabled={!!problem || submission.kind === 'submitting' || submission.kind === 'done'}
            onClick={submit}
          >
            {submission.kind === 'submitting' ? 'Saving…' : editing ? 'Save changes' : fixTabId ? 'Submit fix' : 'Save tab'}
          </button>
          {problem && <span class="status">{problem}</span>}
        </div>
      </div>

      {submission.kind === 'done' && fixTabId && !editing && (
        <Modal title="Fix submitted" onClose={() => navigate(`/tab/${encodeURIComponent(fixTabId)}`, true)}>
          <p>Thanks! Moderators will review your fix. Once it’s approved, it replaces this tab.</p>
          <div class="actions">
            <button type="button" class="primary" onClick={() => navigate(`/tab/${encodeURIComponent(fixTabId)}`, true)}>
              Back to the tab
            </button>
          </div>
        </Modal>
      )}
      {submission.kind === 'done' && !fixTabId && (
        <Modal title="Tab created!" onClose={() => navigate(`/tab/${encodeURIComponent(submission.tabId)}`, true)}>
          {keepPrivate ? (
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
            <button type="button" class="primary" onClick={() => navigate(`/tab/${encodeURIComponent(submission.tabId)}`, true)}>
              Check it out
            </button>
          </div>
        </Modal>
      )}
    </section>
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
  const [prefs, setPrefs] = useState<Preferences>(loadPreferences);
  const [openChord, setOpenChord] = useState<string | null>(null);
  const { isPlus } = useAccount();
  if (parsed.blocks.length === 0) return <p class="status">Nothing to preview yet.</p>;
  return (
    <>
      <div class="tab-content preview">
        <TabContentBlocks blocks={parsed.blocks} onChord={setOpenChord} />
      </div>
      {openChord && (
        <ChordDialog
          chord={openChord}
          choice={chordChoice(prefs, isPlus)}
          chordTunings={prefs.chordTunings}
          isPlus={isPlus}
          useFlats={prefs.useFlats}
          onChoiceChange={(change) =>
            setPrefs((p) => {
              const next = { ...p, ...change };
              savePreferences(next);
              return next;
            })
          }
          onClose={() => setOpenChord(null)}
        />
      )}
    </>
  );
}
