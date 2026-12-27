import type { ComponentChildren } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import {
  addChordAtCursor,
  addSectionHeader,
  canRedo,
  canUndo,
  closeFretPad,
  cursorPlaced,
  deselectChord,
  editContent,
  editStaffAsText,
  fretPadKey,
  moveChord,
  placeCursorAtEnd,
  renameChord,
  sectionTextChanged,
  selectChord,
  staffCellTapped,
  staffCursorIn,
  textCopied,
  wordAt,
  type DocumentEditorState,
  type FretPadKey,
} from '../../model/documentEditor';
import {
  contentChords,
  moveChordTo,
  offsetIn,
  removeChordAt,
  sectionIndexOf,
  textOf,
  type ChordPlace,
  type DocPosition,
  type EditorContent,
  type EditorSection,
} from '../../model/editorContent';
import { chordColumns, chordSuggestions, sanitizeChordName } from '../../model/tabDocument';
import { editorShortcut, isApplePlatform, TYPING_SELECTOR } from '../../model/shortcuts';
import { STAFF_SYMBOLS, staffOf } from '../../model/tabStaff';
import { copiedText, rememberCopied } from '../../store/copiedText';
import { useBackToClose } from '../../router';
import { isTouchScreen } from '../links';
import { Icon } from './Icon';
import { Modal } from './Modal';
import { offsetAtPlace, placeOf, textareaInset, type Place, type TextSize } from './textGeometry';
import { useKeyboardInset } from './useKeyboardInset';
import { usePhone } from './usePhone';
import { HOLD_MS, HOLD_SLOP_PX, HOLD_VIBRATION_MS } from './useLongPress';

/** Section headings the Section menu offers, as in the app */
const SECTIONS = ['Intro', 'Verse', 'Pre-Chorus', 'Chorus', 'Bridge', 'Solo', 'Outro'];

/** How tall each line of text is, as a multiple of the font size (`--doc-line` in style.css): the room above the letters holds the chords */
const LINE_HEIGHT_EM = 2.8;

/** Where a line's letters start below the top of the line, in ems: below the room for the chord */
const LETTERS_TOP_EM = (LINE_HEIGHT_EM - 1.2) / 2;

/** How far a chord has to be dragged before it moves rather than opening its menu, in pixels */
const DRAG_SLOP_PX = 4;

/** How soon, in milliseconds, and how close, in pixels, a second tap has to follow the first to select a word */
const DOUBLE_TAP = { ms: 300, px: 30 };

/** How long the screen has to stay still for the keyboard to have finished opening, in milliseconds */
const KEYBOARD_SETTLED_MS = 200;

/** Keys that only move the cursor */
const CURSOR_KEYS = new Set(['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home', 'End']);

/** Room left at the top of the screen when scrolling to the staff being written, for the title phones show there, in pixels */
const TOP_ROOM_PX = 60;

type Update = (update: (state: DocumentEditorState) => DocumentEditorState) => void;

type ChordRequest =
  | { kind: 'addAtCursor' }
  | { kind: 'menu'; line: number; index: number }
  | { kind: 'rename'; line: number; index: number; current: string };

/**
 * The visual tab editor (the app's `DocumentEditor`): the content as one document to write in, with
 * chords drawn above the text and tablature in staves of its own, and a bar under it of chords and
 * sections to insert at the cursor. `footerEnd` goes at the end of that bar.
 */
export function DocumentEditor({
  state,
  onChange,
  onMoveCursor,
  onInsertTablature,
  onUndo,
  onRedo,
  footerEnd,
  changeTuningLabel,
  onChangeStaffTuning,
  onDeleteStaff,
}: {
  state: DocumentEditorState;
  onChange: Update;
  /** The cursor was put somewhere, which isn't an edit */
  onMoveCursor: Update;
  /** Add a staff of tablature at the cursor, once there's a tuning to name its strings */
  onInsertTablature: () => void;
  /** Go back to before the last edit */
  onUndo: () => void;
  /** Make the edit undone last again */
  onRedo: () => void;
  footerEnd?: ComponentChildren;
  /** What a staff's button calls `onChangeStaffTuning`, or null to leave it out */
  changeTuningLabel: string | null;
  /** Ask which instrument and tuning the staff at `sectionIndex` is for */
  onChangeStaffTuning: (sectionIndex: number) => void;
  /** Delete the staff at `sectionIndex` */
  onDeleteStaff: (sectionIndex: number) => void;
}) {
  const { content } = state;
  const [chordRequest, setChordRequest] = useState<ChordRequest | null>(null);
  const fields = useRef(new Map<number, HTMLElement>());
  const root = useRef<HTMLDivElement>(null);
  const footer = useRef<HTMLDivElement>(null);
  const used = contentChords(content);
  const cursorSection = state.selection ? sectionIndexOf(content, state.selection.start) : null;

  /** Undo or Redo was just tapped with a phone's keyboard closed, which moving the focus would open */
  const undoneWithoutKeyboard = useRef(false);
  const tapped = (action: () => void) => () => {
    undoneWithoutKeyboard.current = isTouchScreen() && !isKeyboardOpen();
    action();
  };

  // The cursor takes the focus when the editor moves it (a new section, a staff typed as text).
  useLayoutEffect(() => {
    if (state.focusRequest === 0 || !state.selection || cursorSection === null) return;
    const field = fields.current.get(cursorSection);
    if (!field) return;
    const opensKeyboard = undoneWithoutKeyboard.current && field !== document.activeElement;
    undoneWithoutKeyboard.current = false;
    if (opensKeyboard) {
      field.scrollIntoView({ block: 'nearest' });
      return;
    }
    field.focus();
    if (field instanceof HTMLTextAreaElement) {
      const section = content.sections[cursorSection];
      const start = offsetIn(content, section, state.selection.start);
      const end = offsetIn(content, section, state.selection.end);
      field.setSelectionRange(start, end);
    }
  }, [state.focusRequest]);

  /** Scrolls the line being written into what the bar, which the on-screen keyboard pushes up, leaves in sight */
  const keepCursorInSight = () => {
    // the stylesheet makes room for writing on a phone's side, before anything is measured
    root.current?.toggleAttribute('data-writing', isKeyboardOpen());
    const field = document.activeElement;
    if (!footer.current || !isKeyboardOpen() || !(field instanceof HTMLTextAreaElement) || !root.current?.contains(field)) return;
    const { top, bottom } = cursorRow(field);
    const hidden = bottom - footer.current.getBoundingClientRect().top;
    const above = top - (window.visualViewport?.offsetTop ?? 0);
    if (hidden > 0) window.scrollBy({ top: hidden, behavior: 'instant' });
    else if (above < 0) window.scrollBy({ top: above, behavior: 'instant' });
  };
  /** The height the keyboard left when the cursor was last kept in sight for it, and what does so again once the screen is still */
  const keyboard = useRef<{ left: number; settling?: number }>({ left: 0 });
  useKeyboardInset(root, () => {
    // before measuring: the stylesheet makes the bar shorter for it
    footer.current?.toggleAttribute('data-keyboard', isKeyboardOpen());
    const left = window.visualViewport?.height ?? 0;
    const { current } = keyboard;
    if (left !== current.left) keepCursorInSight();
    else if (!current.settling) return; // the user is scrolling, maybe away from the cursor
    current.left = left;
    // browsers scroll to the field themselves a moment after the keyboard opens, which can leave the line out of sight
    window.clearTimeout(current.settling);
    current.settling = window.setTimeout(() => {
      current.settling = undefined;
      keepCursorInSight();
    }, KEYBOARD_SETTLED_MS);
  });
  useEffect(keepCursorInSight, [state.selection]);

  /** Scrolls the staff being written above the fret pad, or as much of it as fits with the cursor in sight */
  const keepStaffInSight = () => {
    const cell = root.current?.querySelector('.staff-cursor')?.getBoundingClientRect();
    const cursor = cursorSection === null ? null : staffCursorIn(state, cursorSection);
    if (!cell || !cursor || !footer.current || cursorSection === null) return;
    const { start, end } = content.sections[cursorSection];
    const [first, last] = staffOf(content.lines.slice(start, end).map(({ line }) => line.text), cursor.line);
    const above = cell.top - (cursor.line - first) * cell.height - TOP_ROOM_PX;
    const pad = footer.current.getBoundingClientRect();
    // on a phone's side, the pad is beside the staff rather than under it
    const bottom = pad.left > cell.left ? window.innerHeight : pad.top;
    const below = cell.bottom + (last - cursor.line) * cell.height - bottom;
    const by = below > 0 ? Math.min(below, cell.top - TOP_ROOM_PX) : Math.min(above, 0);
    if (by !== 0) window.scrollBy({ top: by, behavior: 'instant' });
  };
  const phone = usePhone();
  useEffect(keepStaffInSight, [state.selection, state.fretPadOpen, phone]);
  useBackToClose(state.fretPadOpen, () => onChange(closeFretPad));

  const undoRedoRef = useRef({ undo: onUndo, redo: onRedo });
  undoRedoRef.current = { undo: onUndo, redo: onRedo };
  // the browser's own undo only knows the text, and loses track once the editor changes it
  useEffect(() => {
    const editor = root.current;
    const apple = isApplePlatform(navigator.platform);
    const onKey = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null;
      if (event.defaultPrevented || target?.closest('dialog') || (!editor?.contains(target) && target?.closest(TYPING_SELECTOR))) return;
      const shortcut = editorShortcut(event, apple);
      if (!shortcut) return;
      event.preventDefault();
      undoRedoRef.current[shortcut]();
    };
    // from the browser's menu, or shaking an iPhone
    const onBeforeInput = (event: InputEvent) => {
      if ((event.inputType !== 'historyUndo' && event.inputType !== 'historyRedo') || (event.target as HTMLElement).closest('dialog')) return;
      event.preventDefault();
      undoRedoRef.current[event.inputType === 'historyUndo' ? 'undo' : 'redo']();
    };
    document.addEventListener('keydown', onKey);
    editor?.addEventListener('beforeinput', onBeforeInput);
    return () => {
      document.removeEventListener('keydown', onKey);
      editor?.removeEventListener('beforeinput', onBeforeInput);
    };
  }, []);

  // a mouse gets the menu from a click on the chord, and the bar shouldn't change with every arrow key
  const selectedChord = isTouchScreen() ? state.selectedChord : null;

  const setField = (index: number) => (el: HTMLElement | null) => {
    if (el) fields.current.set(index, el);
    else fields.current.delete(index);
  };

  const click = isTouchScreen() ? 'Tap' : 'Click';
  const undoRedo = <UndoRedoButtons canUndo={canUndo(state)} canRedo={canRedo(state)} onUndo={tapped(onUndo)} onRedo={tapped(onRedo)} />;
  return (
    <div ref={root} class="document-editor">
      <p class="hint">
        To add a chord, place the cursor and use the bar below. {isTouchScreen() ? 'Tap a chord to change, move, or delete it, or hold it to drag it.' : 'Drag a chord to move it, or click it to change or delete it.'}{' '}
        {click} tablature to write frets with your keyboard or the fret pad.
      </p>
      <div
        class="doc-sections"
        // only the empty space below the sections is the container's own
        onClick={(e) => {
          if (e.target === e.currentTarget) onMoveCursor(placeCursorAtEnd);
        }}
      >
        {content.sections.map((section, index) => {
          const holdsCursor = cursorSection === index;
          if (section.kind === 'text') {
            return (
              <ChordTextSection
                key={`${index}:${section.start}`}
                content={content}
                section={section}
                sectionIndex={index}
                selectedChord={selectedChord}
                isSelecting={!!state.selection && (state.selection.start.line !== state.selection.end.line || state.selection.start.column !== state.selection.end.column)}
                showPlaceholder={content.sections.length === 1}
                fieldRef={setField(index)}
                onChange={onChange}
                onMoveCursor={onMoveCursor}
                onChordRequest={setChordRequest}
              />
            );
          }
          if (state.staffAsText && holdsCursor) {
            return <StaffTextSection key={`${index}:${section.start}`} content={content} section={section} sectionIndex={index} fieldRef={setField(index)} onChange={onChange} />;
          }
          return (
            <StaffGrid
              key={`${index}:${section.start}`}
              lines={content.lines.slice(section.start, section.end).map(({ line }) => line.text)}
              cursor={staffCursorIn(state, index)}
              fieldRef={setField(index)}
              onCellTapped={(line, column) => onChange((s) => staffCellTapped(s, index, line, column))}
              onKey={(key) => onChange((s) => fretPadKey(s, key, Date.now()))}
              onClose={() => onChange(closeFretPad)}
              onEditAsText={() => onChange((s) => editStaffAsText(s, index))}
              changeTuningLabel={changeTuningLabel}
              onChangeTuning={() => onChangeStaffTuning(index)}
              onDelete={() => onDeleteStaff(index)}
            />
          );
        })}
      </div>

      <div class="editor-footer" ref={footer}>
        {state.fretPadOpen ? (
          <FretPad onKey={(key) => onChange((s) => fretPadKey(s, key, Date.now()))} onDone={() => onChange(closeFretPad)} undoRedo={undoRedo} />
        ) : selectedChord ? (
          <ChordMenu
            content={content}
            chord={selectedChord}
            inBar
            // the cursor goes with the chord, which mustn't open a closed keyboard
            onChange={(update) => tapped(() => onChange(update))()}
            onRename={(current) => setChordRequest({ ...selectedChord, kind: 'rename', current })}
            onClose={() => onChange(deselectChord)}
          />
        ) : (
          <ChordBar
            undoRedo={undoRedo}
            used={used}
            onInsertChord={(chord) => onChange((s) => addChordAtCursor(s, chord))}
            onNewChord={() => setChordRequest({ kind: 'addAtCursor' })}
            onInsertSection={(name) => onChange((s) => addSectionHeader(s, name))}
            onInsertTablature={onInsertTablature}
          />
        )}
        {footerEnd}
      </div>

      {chordRequest?.kind === 'addAtCursor' && (
        <ChordPicker
          title="Add chord"
          initial=""
          used={used}
          onConfirm={(name) => {
            onChange((s) => addChordAtCursor(s, name));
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
            onChange((s) => renameChord(s, { line: chordRequest.line, index: chordRequest.index }, name));
            setChordRequest(null);
          }}
          onClose={() => setChordRequest(null)}
        />
      )}
      {chordRequest?.kind === 'menu' && (
        <ChordMenu
          content={content}
          chord={{ line: chordRequest.line, index: chordRequest.index }}
          onChange={onChange}
          onRename={(current) => setChordRequest({ ...chordRequest, kind: 'rename', current })}
          onClose={() => setChordRequest(null)}
        />
      )}
    </div>
  );
}

/** A chord drawn above the text: the `index`th chord of document `line`, above the character at `offset` of the section's line `row` */
interface ChordMark {
  line: number;
  index: number;
  name: string;
  row: number;
  offset: number;
}

function chordMarks(content: EditorContent, section: EditorSection): ChordMark[] {
  return content.lines
    .slice(section.start, section.end)
    .flatMap(({ line }, row) => (line.kind === 'chord' ? line.chords.map(({ name, offset }, index) => ({ line: section.start + row, index, name, row, offset })) : []));
}

/** Text whose width, divided by its length, is the width of one character of the editor's font */
const PROBE = '0000000000';

/** Class of the copy of a section's text that wraps as its text field does, to measure where its characters are */
const MIRROR_CLASS = 'doc-mirror';

/** The size of the text that `mirror` copies */
function textSize(mirror: HTMLElement): TextSize {
  const fontSize = parseFloat(getComputedStyle(mirror).fontSize) || 16;
  const probe = mirror.parentElement?.querySelector('.ch-probe')?.getBoundingClientRect().width ?? 0;
  return { charWidth: probe / PROBE.length || fontSize * 0.6, rowHeight: fontSize * LINE_HEIGHT_EM, width: mirror.getBoundingClientRect().width };
}

/** The top and bottom on the screen of the row of `field` with the cursor */
function cursorRow(field: HTMLTextAreaElement): { top: number; bottom: number } {
  const before = field.value.slice(0, field.selectionEnd).split('\n');
  const { top, height } = field.getBoundingClientRect();
  const mirror = field.parentElement?.querySelector<HTMLElement>(`.${MIRROR_CLASS}`);
  if (!mirror) {
    // a staff written as text doesn't wrap
    const lineHeight = height / field.value.split('\n').length;
    return { top: top + lineHeight * (before.length - 1), bottom: top + lineHeight * before.length };
  }
  const size = textSize(mirror);
  const place = placeOf(mirror, before.length - 1, before[before.length - 1].length, size);
  const rowTop = mirror.getBoundingClientRect().top + place.top;
  return { top: rowTop, bottom: rowTop + size.rowHeight };
}

/**
 * A section of text in a textarea that wraps, with its chords drawn in the room above each row. Touching the text
 * or a chord only moves the cursor, at a chord to select it. Holding a chord, or just beside it, opens its menu, or drags
 * it above another letter of the section. A mouse drags chords, and opens their menu with a click, without holding them.
 */
function ChordTextSection({
  content,
  section,
  sectionIndex,
  selectedChord,
  isSelecting,
  showPlaceholder,
  fieldRef,
  onChange,
  onMoveCursor,
  onChordRequest,
}: {
  content: EditorContent;
  section: EditorSection;
  sectionIndex: number;
  /** The chord to highlight, or null for none */
  selectedChord: ChordPlace | null;
  /** Whether text is selected, whose handles the room around the chords would be in the way of */
  isSelecting: boolean;
  showPlaceholder: boolean;
  fieldRef: (el: HTMLElement | null) => void;
  onChange: Update;
  onMoveCursor: Update;
  onChordRequest: (request: ChordRequest) => void;
}) {
  const textarea = useRef<HTMLTextAreaElement>(null);
  const mirror = useRef<HTMLDivElement>(null);
  /** The chord being held or dragged, and where it would be dropped */
  const [drag, setDrag] = useState<{ mark: number; dx: number; dy: number; target: (Place & { to: DocPosition }) | null } | null>(null);
  const text = textOf(content, section);
  const texts = text.split('\n');
  const marks = chordMarks(content, section);

  /** Puts each chord above its letter, wherever the text has wrapped to */
  const placeChords = () => {
    const copy = mirror.current;
    if (!copy) return;
    const size = textSize(copy);
    const places = marks.map((mark) => placeOf(copy, mark.row, mark.offset, size));
    const columns = chordColumns(
      marks.map(({ name }, i) => ({ row: places[i].top, column: places[i].left / size.charWidth, name })),
      size.width / size.charWidth,
    );
    const chords = copy.parentElement!.querySelectorAll<HTMLElement>('.doc-chord');
    chords.forEach((chord, i) => {
      chord.style.left = `${columns[i] * size.charWidth}px`;
      chord.style.top = `${places[i].top + (size.rowHeight * LETTERS_TOP_EM) / LINE_HEIGHT_EM}px`;
    });
  };
  const placeChordsRef = useRef(placeChords);
  placeChordsRef.current = placeChords;
  // before the browser paints, so chords aren't seen moving into place; moving the cursor leaves the content as it is
  useLayoutEffect(placeChords, [content, section]);
  useEffect(() => {
    // the text wraps elsewhere once the screen turns
    const observer = new ResizeObserver(() => placeChordsRef.current());
    if (mirror.current) observer.observe(mirror.current);
    return () => observer.disconnect();
  }, []);

  /**
   * The chord being pressed: whether it's held (or under a mouse, which needn't hold it), whether it was dragged, and
   * whether the touch was on its name rather than beside it
   */
  const press = useRef<{ mark: ChordMark; touch: boolean; held: boolean; moved: boolean; onName: boolean } | null>(null);
  /** When and where the text beside a chord was tapped last, to tell a double tap */
  const lastTap = useRef({ time: -Infinity, x: 0, y: 0 });

  const report = (el: HTMLTextAreaElement, isComposing = false) => onChange((s) => sectionTextChanged(s, sectionIndex, el.value, el.selectionStart, el.selectionEnd, isComposing));

  // the system's clipboard only gets the text, so the editor remembers the chords above it
  const reportCopy = (el: HTMLTextAreaElement) => {
    const { selectionStart, selectionEnd } = el;
    if (selectionStart === selectionEnd) return;
    onChange((s) => {
      const next = textCopied(s, sectionIndex, selectionStart, selectionEnd);
      rememberCopied(next.copied);
      return next;
    });
  };

  // Only report the cursor when it moved, so clicks and arrow keys don't re-render for nothing.
  const reportCursor = (el: HTMLTextAreaElement) =>
    onChange((s) => {
      const selection = s.selection;
      const start = selection ? offsetIn(s.content, section, selection.start) : -1;
      const end = selection ? offsetIn(s.content, section, selection.end) : -1;
      const same = selection && sectionIndexOf(s.content, selection.start) === sectionIndex && start === Math.min(el.selectionStart, el.selectionEnd) && end === Math.max(el.selectionStart, el.selectionEnd);
      return same && !s.fretPadOpen ? s : sectionTextChanged(s, sectionIndex, el.value, el.selectionStart, el.selectionEnd);
    });

  const select = (start: number, end = start) => {
    const field = textarea.current;
    if (!field) return;
    field.focus();
    field.setSelectionRange(start, end);
    reportCursor(field);
  };

  /** Puts the cursor at the letter a chord is above, and the chord in the bar */
  const selectMark = ({ line, index, offset }: ChordMark) => {
    select(offsetIn(content, section, { line, column: offset }));
    onChange((s) => selectChord(s, { line, index }));
  };

  /** A dialog would close the keyboard, so while that's open the bar above it is the menu */
  const openMenu = (mark: ChordMark) => (isTouchScreen() && isKeyboardOpen() ? selectMark(mark) : onChordRequest({ kind: 'menu', line: mark.line, index: mark.index }));

  /** The text beside a chord was tapped, in the room where the chord can be held: does what the text field would */
  const textTapped = ({ clientX, clientY }: MouseEvent) => {
    const copy = mirror.current;
    if (!copy) return;
    const size = textSize(copy);
    const box = copy.getBoundingClientRect();
    const at = offsetAtPlace(copy, { left: clientX - box.left + size.charWidth / 2, top: clientY - box.top }, size);
    const cursor = offsetIn(content, section, { line: section.start + at.line, column: at.offset });
    const { time, x, y } = lastTap.current;
    const now = performance.now();
    const isDouble = now - time < DOUBLE_TAP.ms && Math.hypot(clientX - x, clientY - y) < DOUBLE_TAP.px;
    lastTap.current = { time: isDouble ? -Infinity : now, x: clientX, y: clientY };
    if (isDouble) return select(...wordAt(text, cursor));
    select(cursor);
    onMoveCursor(cursorPlaced);
  };

  /** A click on a chord: a tap puts the cursor there, and a mouse or a held touch was dealt with when it was let go */
  const chordClicked = (e: MouseEvent, mark: ChordMark) => {
    const pressed = press.current;
    press.current = null;
    // a screen reader's click comes without a press
    if (!pressed) return openMenu(mark);
    if (!pressed.touch || pressed.held) return;
    if (pressed.onName) selectMark(pressed.mark);
    else textTapped(e);
  };

  /** Which of the marks is drawn nearest to a point of the screen: the room around chords close together overlaps */
  const nearestMark = (x: number, y: number): { index: number; rect: DOMRect; distance: number } =>
    [...mirror.current!.parentElement!.querySelectorAll('.doc-chord')]
      .map((chord, index) => {
        const rect = chord.getBoundingClientRect();
        return { index, rect, distance: Math.hypot(Math.max(rect.left - x, x - rect.right, 0), Math.max(rect.top - y, y - rect.bottom, 0)) };
      })
      .reduce((nearest, chord) => (chord.distance < nearest.distance ? chord : nearest));

  const startDrag = (e: PointerEvent) => {
    const copy = mirror.current;
    if (e.button !== 0 || !copy) return;
    const button = e.currentTarget as HTMLElement;
    button.setPointerCapture(e.pointerId);
    const size = textSize(copy);
    const { index: markIndex, rect, distance } = nearestMark(e.clientX, e.clientY);
    const mark = marks[markIndex];
    // where the chord's left edge and middle are, relative to the pointer: a chord goes above the letter at its left edge
    const grabX = e.clientX - rect.left - size.charWidth / 2;
    const grabY = e.clientY - (rect.top + rect.bottom) / 2;
    const startX = e.clientX;
    const startY = e.clientY;
    const touch = e.pointerType !== 'mouse';
    const pressed = { mark, touch, held: !touch, moved: false, onName: distance === 0 };
    press.current = pressed;
    let target: DocPosition | null = null;
    const hold = touch
      ? window.setTimeout(() => {
          pressed.held = true;
          navigator.vibrate?.(HOLD_VIBRATION_MS);
          setDrag({ mark: markIndex, dx: 0, dy: 0, target: null });
        }, HOLD_MS)
      : undefined;

    const move = (ev: PointerEvent) => {
      const dx = ev.clientX - startX;
      const dy = ev.clientY - startY;
      if (!pressed.held) {
        if (Math.hypot(dx, dy) > HOLD_SLOP_PX) window.clearTimeout(hold);
        return;
      }
      if (!pressed.moved && Math.hypot(dx, dy) < (touch ? HOLD_SLOP_PX : DRAG_SLOP_PX)) return;
      pressed.moved = true;
      // the chord sits above the letters, so it's dropped above the line under its bottom edge
      const box = copy.getBoundingClientRect();
      const at = offsetAtPlace(copy, { left: Math.max(0, ev.clientX - grabX - box.left), top: ev.clientY - grabY + size.rowHeight * 0.4 - box.top }, size);
      target = { line: section.start + at.line, column: at.offset };
      setDrag({ mark: markIndex, dx, dy, target: { ...placeOf(copy, at.line, at.offset, size), to: target } });
    };
    const end = (ev: PointerEvent) => {
      window.clearTimeout(hold);
      button.removeEventListener('pointermove', move);
      button.removeEventListener('pointerup', end);
      button.removeEventListener('pointercancel', end);
      setDrag(null);
      if (ev.type === 'pointercancel') return;
      if (pressed.held && !pressed.moved) openMenu(mark);
      else if (target) {
        const to = target;
        onChange((s) => editContent(s, (content) => moveChordTo(content, mark.line, mark.index, to)));
      }
    };
    button.addEventListener('pointermove', move);
    button.addEventListener('pointerup', end);
    button.addEventListener('pointercancel', end);
  };

  const dropTarget = drag?.target;
  return (
    <div class="doc-section">
      <div
        class="doc-text"
        data-selecting={isSelecting ? '' : undefined}
        style={{ '--textarea-inset': `${textareaInset()}px` }}
        // a held chord is dragged, rather than scrolling the page
        onTouchMove={(e) => {
          if (drag && e.cancelable) e.preventDefault();
        }}
      >
        <span class="ch-probe" aria-hidden="true">
          {PROBE}
        </span>
        <div ref={mirror} class={MIRROR_CLASS} aria-hidden="true">
          {texts.map((line, row) => (
            <div key={row} data-empty={line ? undefined : ''}>
              {line || ' '}
            </div>
          ))}
        </div>
        <textarea
          ref={(el) => {
            textarea.current = el;
            fieldRef(el);
          }}
          class="doc-input"
          value={text}
          spellcheck
          aria-label="Tab content"
          placeholder={showPlaceholder ? 'Type lyrics or text' : undefined}
          onInput={(e) => report(e.currentTarget, e.isComposing)}
          onSelect={(e) => reportCursor(e.currentTarget)}
          onKeyUp={(e) => {
            reportCursor(e.currentTarget);
            if (CURSOR_KEYS.has(e.key)) onMoveCursor(cursorPlaced);
          }}
          onClick={(e) => {
            reportCursor(e.currentTarget);
            onMoveCursor(cursorPlaced);
          }}
          onFocus={(e) => {
            // something may have been copied in another editor since, even in another browser tab
            onChange((s) => ({ ...s, copied: copiedText() }));
            reportCursor(e.currentTarget);
          }}
          onCopy={(e) => reportCopy(e.currentTarget)}
          onCut={(e) => reportCopy(e.currentTarget)}
        />
        {dropTarget && <span class="doc-drop" style={{ left: `${dropTarget.left}px`, top: `${dropTarget.top}px` }} />}
        {marks.map((mark, i) => (
          <span
            key={`${mark.line}:${mark.index}`}
            class={`doc-chord${drag?.mark === i ? ' dragging' : ''}${selectedChord?.line === mark.line && selectedChord.index === mark.index ? ' selected' : ''}`}
            style={{
              transform: drag?.mark === i ? `translate(${drag.dx}px, calc(${drag.dy}px - 100%))` : undefined,
            }}
          >
            <button
              type="button"
              class="chord"
              aria-label={`Chord ${mark.name}`}
              onPointerDown={startDrag}
              onMouseDown={keepFocus}
              onFocus={(e) => {
                // Chrome on Android focuses what's held, with no mousedown to prevent; without the text's focus, the
                // keyboard closes and the page moves under the finger
                if (press.current?.touch && isKeyboardOpen() && e.relatedTarget instanceof HTMLTextAreaElement) e.relatedTarget.focus({ preventScroll: true });
              }}
              onClick={(e) => chordClicked(e, mark)}
              // holding a chord would open the browser's own menu
              onContextMenu={(e) => e.preventDefault()}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  openMenu(mark);
                }
              }}
            >
              {mark.name}
            </button>
          </span>
        ))}
      </div>
    </div>
  );
}

/** A staff of tablature typed as text: monospace lines that keep their alignment */
function StaffTextSection({
  content,
  section,
  sectionIndex,
  fieldRef,
  onChange,
}: {
  content: EditorContent;
  section: EditorSection;
  sectionIndex: number;
  fieldRef: (el: HTMLElement | null) => void;
  onChange: Update;
}) {
  const text = textOf(content, section);
  const rows = Math.max(1, text.split('\n').length);
  const report = (el: HTMLTextAreaElement, isComposing = false) => onChange((s) => sectionTextChanged(s, sectionIndex, el.value, el.selectionStart, el.selectionEnd, isComposing));
  return (
    <div class="doc-staff">
      <textarea ref={fieldRef} class="staff-input" value={text} rows={rows} wrap="off" spellcheck={false} aria-label="Tablature" onInput={(e) => report(e.currentTarget, e.isComposing)} onSelect={(e) => report(e.currentTarget)} />
    </div>
  );
}

/** Keys that write in a staff while it has the focus */
function keyOf(e: KeyboardEvent): FretPadKey | 'close' | null {
  if (e.ctrlKey || e.metaKey || e.altKey) return null;
  if (/^[0-9]$/.test(e.key)) return { kind: 'digit', digit: Number(e.key) };
  if (e.key === '|') return { kind: 'bar' };
  if (e.key.length === 1 && STAFF_SYMBOLS.includes(e.key)) return { kind: 'symbol', symbol: e.key };
  switch (e.key) {
    case 'ArrowLeft':
      return { kind: 'left' };
    case 'ArrowRight':
      return { kind: 'right' };
    case 'ArrowUp':
      return { kind: 'up' };
    case 'ArrowDown':
      return { kind: 'down' };
    case 'Backspace':
    case 'Delete':
    case '-':
      return { kind: 'clear' };
    case 'Insert':
      return { kind: 'insertColumn' };
    case 'Escape':
      return 'close';
    default:
      return null;
  }
}

/**
 * A staff of tablature shown as a grid (the app's `TabStaffGrid`): clicking a cell puts the cursor
 * there for the fret pad and the keyboard. Lines keep their alignment and scroll sideways.
 */
function StaffGrid({
  lines,
  cursor,
  fieldRef,
  onCellTapped,
  onKey,
  onClose,
  onEditAsText,
  changeTuningLabel,
  onChangeTuning,
  onDelete,
}: {
  lines: string[];
  cursor: { line: number; column: number } | null;
  fieldRef: (el: HTMLElement | null) => void;
  onCellTapped: (line: number, column: number) => void;
  onKey: (key: FretPadKey) => void;
  onClose: () => void;
  onEditAsText: () => void;
  /** What the button to change the instrument or tuning says, or null for none */
  changeTuningLabel: string | null;
  onChangeTuning: () => void;
  onDelete: () => void;
}) {
  const grid = useRef<HTMLDivElement>(null);
  const cell = useRef<HTMLSpanElement>(null);
  const probe = useRef<HTMLSpanElement>(null);
  const text = lines[cursor?.line ?? -1] ?? '';
  // a two-digit fret is one note: highlight both digits
  const wide = !!cursor && /[0-9]/.test(text[cursor.column] ?? '') && /[0-9]/.test(text[cursor.column + 1] ?? '');

  // keep the cursor in view as it moves along the staff
  useEffect(() => cell.current?.scrollIntoView({ block: 'nearest', inline: 'nearest' }), [cursor?.line, cursor?.column]);

  return (
    <div class="doc-staff">
      <div
        ref={(el) => {
          grid.current = el;
          fieldRef(el);
        }}
        class="staff-grid"
        tabIndex={0}
        role="group"
        aria-label={cursor ? `Tablature, string ${cursor.line + 1}, column ${cursor.column + 1}` : `Tablature: ${isTouchScreen() ? 'tap' : 'click'} a note to write in it`}
        // not as it's pressed: the fret pad moves the staff on a phone's side, and the click would go to what's there then
        onClick={(e) => {
          const el = grid.current;
          if (!el) return;
          const rect = el.getBoundingClientRect();
          const style = getComputedStyle(el);
          const charWidth = (probe.current?.getBoundingClientRect().width ?? 0) / PROBE.length || 9.6;
          const lineHeight = parseFloat(style.lineHeight) || 24;
          const x = e.clientX - rect.left - parseFloat(style.paddingLeft) + el.scrollLeft;
          const y = e.clientY - rect.top - parseFloat(style.paddingTop);
          const line = Math.floor(y / lineHeight);
          if (line < 0 || line >= lines.length) return;
          onCellTapped(line, Math.floor(x / charWidth));
        }}
        onKeyDown={(e) => {
          if (!cursor) return;
          const key = keyOf(e);
          if (!key) return;
          e.preventDefault();
          if (key === 'close') onClose();
          else onKey(key);
        }}
      >
        <span ref={probe} class="ch-probe" aria-hidden="true">
          {PROBE}
        </span>
        {cursor && (
          <span ref={cell} class="staff-cursor" style={{ left: `${cursor.column}ch`, top: `${cursor.line * 1.5}em`, width: wide ? '2ch' : '1ch' }} />
        )}
        <pre>{lines.join('\n')}</pre>
      </div>
      <div class="staff-actions">
        <button type="button" class="icon-button" onClick={onEditAsText} title="Edit as text">
          Edit as text
        </button>
        {changeTuningLabel && (
          <button type="button" class="icon-button" onClick={onChangeTuning} title={changeTuningLabel} aria-label={changeTuningLabel}>
            Tuning
          </button>
        )}
        <button type="button" class="icon-button danger" onClick={onDelete} title="Delete tablature" aria-label="Delete tablature">
          ✕
        </button>
      </div>
    </div>
  );
}

/** Whether a phone's keyboard is up, which leaves less of the page in sight but doesn't resize it */
const isKeyboardOpen = () => !!window.visualViewport && window.innerHeight - window.visualViewport.height * window.visualViewport.scale > 120;

/** Keeps the focus where it is (the text, or the staff), so a bar button doesn't move the cursor */
const keepFocus = (e: MouseEvent) => e.preventDefault();

/** Undo and Redo, each disabled while there's nothing for it to do */
function UndoRedoButtons({ canUndo, canRedo, onUndo, onRedo }: { canUndo: boolean; canRedo: boolean; onUndo: () => void; onRedo: () => void }) {
  return (
    <div class="undo-redo" onMouseDown={keepFocus}>
      <button type="button" class="icon-button" title="Undo" aria-label="Undo" disabled={!canUndo} onClick={onUndo}>
        <Icon name="undo" />
      </button>
      <button type="button" class="icon-button" title="Redo" aria-label="Redo" disabled={!canRedo} onClick={onRedo}>
        <Icon name="redo" />
      </button>
    </div>
  );
}

/**
 * The bar under the editor (the app's `EditorChordBar`): Undo and Redo, which stay put, and beside them a
 * section heading, the chords already in the tab, a new chord, or a staff of tablature, each added at the cursor
 */
function ChordBar({
  undoRedo,
  used,
  onInsertChord,
  onNewChord,
  onInsertSection,
  onInsertTablature,
}: {
  undoRedo: ComponentChildren;
  used: string[];
  onInsertChord: (chord: string) => void;
  onNewChord: () => void;
  onInsertSection: (name: string) => void;
  onInsertTablature: () => void;
}) {
  return (
    <div class="chord-bar-row">
      {undoRedo}
      <div class="chord-bar" role="toolbar" aria-label="Add to the tab">
        <select
          aria-label="Add a section"
          value=""
          onChange={(e) => {
            const name = e.currentTarget.value;
            e.currentTarget.value = '';
            if (name) onInsertSection(name);
          }}
        >
          <option value="">+ Section</option>
          {SECTIONS.map((s) => (
            <option key={s} value={s}>
              {s}
            </option>
          ))}
        </select>
        {used.map((chord) => (
          <button key={chord} type="button" class="chord-chip" title={`Add ${chord} at the cursor`} onMouseDown={keepFocus} onClick={() => onInsertChord(chord)}>
            {chord}
          </button>
        ))}
        <button type="button" onMouseDown={keepFocus} onClick={onNewChord}>
          + Chord
        </button>
        <button type="button" onMouseDown={keepFocus} onClick={onInsertTablature}>
          + Tablature
        </button>
      </div>
    </div>
  );
}

/**
 * Keys for writing tablature (the app's `FretPad`), shown instead of the chord bar while a staff has the
 * cursor: frets, techniques, moving the cursor, and adding or removing columns. The keyboard works too.
 */
function FretPad({ onKey, onDone, undoRedo }: { onKey: (key: FretPadKey) => void; onDone: () => void; undoRedo: ComponentChildren }) {
  const key = (label: string, value: FretPadKey, description?: string, isArrow = false) => (
    <button key={label} type="button" class={isArrow ? 'arrow' : undefined} aria-label={description} title={description} onMouseDown={keepFocus} onClick={() => onKey(value)}>
      {label}
    </button>
  );
  return (
    <div class="fret-pad" role="toolbar" aria-label="Fret pad">
      <div class="fret-pad-head">
        {undoRedo}
        <span class="hint">
          {isTouchScreen() ? 'Tap two digits quickly for frets 10 and up' : 'Press two digits quickly for frets 10 and up. Type with your keyboard, or use the keys here.'}
        </span>
        <button type="button" onMouseDown={keepFocus} onClick={onDone}>
          Done
        </button>
      </div>
      <div class="fret-pad-row">{[1, 2, 3, 4, 5, 6, 7, 8, 9, 0].map((digit) => key(String(digit), { kind: 'digit', digit }))}</div>
      <div class="fret-pad-row">
        {[...STAFF_SYMBOLS].map((symbol) => key(symbol, { kind: 'symbol', symbol }))}
        {key('|', { kind: 'bar' }, 'Bar line')}
      </div>
      <div class="fret-pad-row">
        {key('←', { kind: 'left' }, 'Previous column', true)}
        {key('↑', { kind: 'up' }, 'String above', true)}
        {key('↓', { kind: 'down' }, 'String below', true)}
        {key('→', { kind: 'right' }, 'Next column', true)}
        {key('+', { kind: 'insertColumn' }, 'Insert column')}
        {key('−', { kind: 'deleteColumn' }, 'Delete column')}
        {key('⌫', { kind: 'clear' }, 'Clear note')}
      </div>
    </div>
  );
}

/** Change, move or delete one chord: a dialog, or with `inBar` a row of buttons for the bar, which keep the focus in the text */
function ChordMenu({
  content,
  chord: place,
  inBar = false,
  onChange,
  onRename,
  onClose,
}: {
  content: EditorContent;
  /** Which chord it's for */
  chord: ChordPlace;
  inBar?: boolean;
  onChange: Update;
  onRename: (current: string) => void;
  onClose: () => void;
}) {
  const editorLine = content.lines[place.line]?.line;
  const chord = editorLine?.kind === 'chord' ? editorLine.chords[place.index] : undefined;
  useEffect(() => {
    if (!chord) onClose();
  }, [chord]);
  if (!chord) return null;
  // moving pushes the chords in the way along, so this one keeps its place in the line's order
  const move = (delta: number) => onChange((s) => moveChord(s, place, delta));
  const remove = () => {
    onChange((s) => editContent(s, (content) => removeChordAt(content, place.line, place.index)));
    if (!inBar) onClose();
  };
  if (inBar) {
    return (
      <div class="chord-bar-row chord-menu" role="toolbar" aria-label={`Chord ${chord.name}`} onMouseDown={keepFocus}>
        <div class="chord-bar">
          <strong>{chord.name}</strong>
          <button type="button" aria-label="Move left" disabled={chord.offset === 0} onClick={() => move(-1)}>
            ←
          </button>
          <button type="button" aria-label="Move right" onClick={() => move(1)}>
            →
          </button>
          <button type="button" onClick={() => onRename(chord.name)}>
            Change
          </button>
          <button type="button" class="danger" onClick={remove}>
            Delete
          </button>
        </div>
        <button type="button" class="icon-button" aria-label="Close" onClick={onClose}>
          ✕
        </button>
      </div>
    );
  }
  return (
    <Modal title={`Chord ${chord.name}`} onClose={onClose}>
      <div class="actions">
        <button type="button" disabled={chord.offset === 0} onClick={() => move(-1)}>
          ← Move left
        </button>
        <button type="button" onClick={() => move(1)}>
          Move right →
        </button>
      </div>
      <div class="actions">
        <button type="button" onClick={() => onRename(chord.name)}>
          Change chord
        </button>
        <button type="button" class="danger" onClick={remove}>
          Delete chord
        </button>
        <button type="button" class="primary" onClick={onClose}>
          Done
        </button>
      </div>
    </Modal>
  );
}

/** A chord name field with suggestions (the app's `ChordPickerDialog`) */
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
          <input ref={input} type="text" value={chord} autoFocus autoComplete="off" autoCorrect="off" spellcheck={false} onInput={(e) => setChord(e.currentTarget.value)} />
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
