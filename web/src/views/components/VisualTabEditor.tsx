import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import {
  chordColumns,
  addChord,
  appendBlock,
  chordSuggestions,
  deleteLine,
  documentLines,
  editLineText,
  emptyTablatureBlock,
  isSectionHeader,
  mergeWithPrevious,
  previousAddress,
  removeChord,
  renameChord,
  sameAddress,
  sanitizeChordName,
  usedChords,
  type LineAddress,
  type LineRef,
  type TabDocument,
} from '../../model/tabDocument';
import { appendLine, insertSection, moveChordBy, pasteLines, splitLineAt } from '../../model/tabEditing';
import { parseLine, serializeLine } from '../../model/tabMarkup';
import { Modal } from './Modal';

/** Section headers offered by the Section menu, as in the app. */
const SECTIONS = ['Intro', 'Verse', 'Pre-Chorus', 'Chorus', 'Bridge', 'Solo', 'Outro'];

type Edit = (document: TabDocument) => TabDocument;

type ChordRequest =
  | { kind: 'add'; address: LineAddress; offset: number }
  | { kind: 'menu'; address: LineAddress; index: number }
  | { kind: 'rename'; address: LineAddress; index: number; current: string };

interface FocusRequest {
  address: LineAddress;
  cursor: number;
}

const key = (a: LineAddress) => `${a.block}:${a.line}`;

/** Text whose width, divided by its length, is the width of one character of the editor's font */
const PROBE = '0000000000';

/**
 * Visual editor for tab content (port of the app's `VisualTabEditor`): each line is an input with
 * its chords drawn above it, as the tab view renders them. Click above a character to add a chord;
 * click a chord to change, move or delete it. Enter splits a line, Backspace at the start joins it
 * to the previous one.
 */
export function VisualTabEditor({ document, onEdit }: { document: TabDocument; onEdit: (edit: Edit) => void }) {
  const [chordRequest, setChordRequest] = useState<ChordRequest | null>(null);
  const [focusedLine, setFocusedLine] = useState<LineAddress | null>(null);
  const [pendingFocus, setPendingFocus] = useState<FocusRequest | null>(null);
  const [charWidth, setCharWidth] = useState(0);
  const probe = useRef<HTMLSpanElement>(null);
  const inputs = useRef(new Map<string, HTMLInputElement>());

  const lines = documentLines(document);
  const used = usedChords(document);

  // The editor is monospace, so one character's width converts click positions to offsets.
  useLayoutEffect(() => {
    if (probe.current) setCharWidth(probe.current.getBoundingClientRect().width / PROBE.length);
  }, []);

  // A layout effect, so keys typed straight after Enter land in the new line. The request stays
  // until its line is on the page, which may be a render after it was made.
  useLayoutEffect(() => {
    if (!pendingFocus) return;
    const input = inputs.current.get(key(pendingFocus.address));
    if (!input) return;
    input.focus();
    const cursor = Math.min(pendingFocus.cursor, input.value.length);
    input.setSelectionRange(cursor, cursor);
    setPendingFocus(null);
  }, [pendingFocus, document]);

  const focusLine = (address: LineAddress, cursor: number) => setPendingFocus({ address, cursor });

  /** Makes an edit that says which line the cursor goes to afterwards. */
  const editAndFocus = ([edited, focus]: [TabDocument, LineAddress]) => {
    onEdit(() => edited);
    focusLine(focus, 0);
  };

  const onKeyDown = (ref: LineRef, index: number, e: KeyboardEvent) => {
    const input = e.currentTarget as HTMLInputElement;
    const start = input.selectionStart ?? 0;
    const end = input.selectionEnd ?? start;
    if (e.key === 'Enter') {
      e.preventDefault();
      editAndFocus(splitLineAt(document, ref.address, start));
    } else if (e.key === 'Backspace' && start === 0 && end === 0) {
      const previous = previousAddress(document, ref.address);
      if (!previous) return;
      e.preventDefault();
      const previousLine = document.blocks[previous.block].lines[previous.line];
      const cursor = parseLine(serializeLine(previousLine)).text.length;
      onEdit((d) => mergeWithPrevious(d, ref.address));
      focusLine(previous, cursor);
    } else if (e.key === 'ArrowUp' && index > 0) {
      e.preventDefault();
      focusLine(lines[index - 1].address, start);
    } else if (e.key === 'ArrowDown' && index < lines.length - 1) {
      e.preventDefault();
      focusLine(lines[index + 1].address, start);
    }
  };

  // a text field would join pasted lines into one
  const onPaste = (ref: LineRef, e: ClipboardEvent) => {
    const input = e.currentTarget as HTMLInputElement;
    const start = input.selectionStart ?? input.value.length;
    const pasted = pasteLines(document, ref.address, start, input.selectionEnd ?? start, e.clipboardData?.getData('text/plain') ?? '');
    if (!pasted) return;
    e.preventDefault();
    const [edited, focus, cursor] = pasted;
    onEdit(() => edited);
    focusLine(focus, cursor);
  };

  // a document always has a line (`emptyDocument`), so there is a last one
  const addSection = (name: string) => {
    const after = lines.find((l) => sameAddress(l.address, focusedLine))?.address ?? lines[lines.length - 1].address;
    editAndFocus(insertSection(document, after, name));
  };

  return (
    <div class="visual-editor">
      <p class="hint">Click above a word to add a chord. Click a chord to change, move or delete it.</p>
      <div class="editor-lines">
        {/* inside the lines, so it's measured in their font */}
        <span ref={probe} class="ch-probe" aria-hidden="true">
          {PROBE}
        </span>
        {lines.map((ref, index) => {
          const { line, address } = ref;
          const columnsAt = line.kind === 'chord' ? chordColumns(line.chords) : [];
          const maxChord = line.kind === 'chord' ? Math.max(0, ...line.chords.map((c, i) => columnsAt[i] + c.name.length)) : 0;
          const columns = Math.max(line.text.length, maxChord) + 2;
          return (
            <div key={key(address)} class={`editor-line${ref.inTab ? '' : ' inline'}`}>
              <div class="editor-line-main">
                {line.kind === 'chord' && (
                  <div
                    class="chord-row"
                    style={{ width: `${columns}ch` }}
                    title="Add a chord here"
                    onClick={(e) => {
                      const rect = (e.currentTarget as HTMLElement).getBoundingClientRect();
                      const offset = charWidth > 0 ? Math.max(0, Math.floor((e.clientX - rect.left) / charWidth)) : line.text.length;
                      setChordRequest({ kind: 'add', address, offset });
                    }}
                  >
                    {line.chords.map((chord, i) => (
                      <button
                        key={i}
                        type="button"
                        class="chord chord-chip"
                        style={{ left: `${columnsAt[i]}ch` }}
                        aria-label={`Chord ${chord.name}`}
                        onClick={(e) => {
                          e.stopPropagation();
                          setChordRequest({ kind: 'menu', address, index: i });
                        }}
                      >
                        {chord.name}
                      </button>
                    ))}
                  </div>
                )}
                <input
                  ref={(el) => {
                    if (el) inputs.current.set(key(address), el);
                    else inputs.current.delete(key(address));
                  }}
                  type="text"
                  class={`line-input${isSectionHeader(line) ? ' section-header' : ''}${line.kind === 'raw' ? ' raw' : ''}`}
                  style={{ width: `${columns}ch` }}
                  value={line.text}
                  placeholder={lines.length === 1 ? 'Type lyrics or text' : undefined}
                  aria-label={`Line ${index + 1}`}
                  spellcheck={line.kind !== 'raw'}
                  onFocus={() => setFocusedLine(address)}
                  onInput={(e) => {
                    const text = e.currentTarget.value;
                    onEdit((d) => editLineText(d, address, text));
                  }}
                  onKeyDown={(e) => onKeyDown(ref, index, e)}
                  onPaste={(e) => onPaste(ref, e)}
                />
              </div>
              <button type="button" class="icon-button" aria-label={`Delete line ${index + 1}`} title="Delete line" onClick={() => onEdit((d) => deleteLine(d, address))}>
                ✕
              </button>
            </div>
          );
        })}
      </div>
      <div class="actions editor-toolbar">
        <button type="button" onClick={() => editAndFocus(appendLine(document))}>
          + Line
        </button>
        <select
          aria-label="Add a section"
          value=""
          onChange={(e) => {
            const name = e.currentTarget.value;
            e.currentTarget.value = '';
            if (name) addSection(name);
          }}
        >
          <option value="">+ Section…</option>
          {SECTIONS.map((s) => (
            <option key={s} value={s}>
              {s}
            </option>
          ))}
        </select>
        <button type="button" onClick={() => onEdit((d) => appendBlock(d, emptyTablatureBlock()))}>
          + Tablature
        </button>
      </div>

      {chordRequest?.kind === 'add' && (
        <ChordPicker
          title="Add chord"
          initial=""
          used={used}
          onConfirm={(name) => {
            onEdit((d) => addChord(d, chordRequest.address, chordRequest.offset, name));
            setChordRequest(null);
          }}
          onClose={() => setChordRequest(null)}
        />
      )}
      {chordRequest?.kind === 'rename' && (
        <ChordPicker
          title="Change chord"
          initial={chordRequest.current}
          used={used}
          onConfirm={(name) => {
            onEdit((d) => renameChord(d, chordRequest.address, chordRequest.index, name));
            setChordRequest(null);
          }}
          onClose={() => setChordRequest(null)}
        />
      )}
      {chordRequest?.kind === 'menu' && (
        <ChordMenu
          document={document}
          address={chordRequest.address}
          index={chordRequest.index}
          onEdit={onEdit}
          onIndexChange={(index) => setChordRequest({ ...chordRequest, index })}
          onRename={(current) => setChordRequest({ kind: 'rename', address: chordRequest.address, index: chordRequest.index, current })}
          onClose={() => setChordRequest(null)}
        />
      )}
    </div>
  );
}

/** Change, move or delete one chord. */
function ChordMenu({
  document,
  address,
  index,
  onEdit,
  onIndexChange,
  onRename,
  onClose,
}: {
  document: TabDocument;
  address: LineAddress;
  index: number;
  onEdit: (edit: Edit) => void;
  onIndexChange: (index: number) => void;
  onRename: (current: string) => void;
  onClose: () => void;
}) {
  const line = document.blocks[address.block]?.lines[address.line];
  const chord = line?.kind === 'chord' ? line.chords[index] : undefined;
  useEffect(() => {
    if (!chord) onClose();
  }, [chord]);
  if (!chord) return null;

  const move = (delta: number) => {
    const [moved, newIndex] = moveChordBy(document, address, index, delta);
    onEdit(() => moved);
    onIndexChange(newIndex);
  };

  return (
    <Modal title={`Chord ${chord.name}`} onClose={onClose}>
      <div class="actions">
        <button type="button" aria-label="Move left" disabled={chord.offset === 0} onClick={() => move(-1)}>
          ← Move left
        </button>
        <button type="button" aria-label="Move right" onClick={() => move(1)}>
          Move right →
        </button>
      </div>
      <div class="actions">
        <button type="button" onClick={() => onRename(chord.name)}>
          Change chord
        </button>
        <button
          type="button"
          class="danger"
          onClick={() => {
            onEdit((d) => removeChord(d, address, index));
            onClose();
          }}
        >
          Delete chord
        </button>
        <button type="button" class="primary" onClick={onClose}>
          Done
        </button>
      </div>
    </Modal>
  );
}

/** A chord name field with suggestions (port of `ChordPickerDialog`). */
export function ChordPicker({
  title,
  initial,
  used,
  onConfirm,
  onClose,
}: {
  title: string;
  initial: string;
  used: string[];
  onConfirm: (name: string) => void;
  onClose: () => void;
}) {
  const [chord, setChord] = useState(initial);
  const input = useRef<HTMLInputElement>(null);
  const clean = sanitizeChordName(chord);
  useEffect(() => input.current?.select(), []);
  return (
    <Modal title={title} onClose={onClose}>
      <form
        class="stack"
        onSubmit={(e) => {
          e.preventDefault();
          if (clean) onConfirm(clean);
        }}
      >
        <label>
          Chord
          <input ref={input} type="text" value={chord} autoFocus autoComplete="off" spellcheck={false} onInput={(e) => setChord(e.currentTarget.value)} />
        </label>
        <div class="chord-suggestions">
          {chordSuggestions(chord, used).map((s) => (
            <button key={s} type="button" onClick={() => onConfirm(s)}>
              {s}
            </button>
          ))}
        </div>
        <div class="actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary" disabled={!clean}>
            OK
          </button>
        </div>
      </form>
    </Modal>
  );
}
