import { characterStart } from '../../model/editorContent';

/** Where a character of wrapped text is, in pixels from the top left of its section */
export interface Place {
  left: number;
  /** The top of the row the character is in */
  top: number;
}

/** How big a section's characters and rows are, in pixels, and how wide the text can get before it wraps */
export interface TextSize {
  charWidth: number;
  rowHeight: number;
  width: number;
}

/**
 * Where the character at `offset` of a line starts, as the `mirror` (a copy of the text field with an element for each
 * line) wraps it. An offset past the end of the text is as many columns after it.
 */
export function placeOf(mirror: HTMLElement, line: number, offset: number, { charWidth, rowHeight }: TextSize): Place {
  const element = mirror.children[line] as HTMLElement | undefined;
  if (!element) return { left: 0, top: 0 };
  const lineTop = element.offsetTop;
  const text = lineText(element);
  if (!text) return { left: offset * charWidth, top: lineTop };
  const isPastEnd = offset >= text.length;
  const rect = characterRect(element, isPastEnd ? text.length - 1 : offset);
  const row = Math.floor((rect.top + rect.height / 2 - element.getBoundingClientRect().top) / rowHeight);
  const left = (isPastEnd ? rect.right + (offset - text.length) * charWidth : rect.left) - mirror.getBoundingClientRect().left;
  return { left, top: lineTop + Math.max(0, row) * rowHeight };
}

/** The line and offset of the character at a point of the section, or how many columns past the end of its line it is */
export function offsetAtPlace(mirror: HTMLElement, { left, top }: Place, size: TextSize): { line: number; offset: number } {
  const lines = [...mirror.children] as HTMLElement[];
  let line = lines.findIndex((element) => top < element.offsetTop + element.offsetHeight);
  if (line < 0) line = lines.length - 1;
  const text = lineText(lines[line]);
  const rowTop = Math.max(top, lines[line].offsetTop);
  // the last character that starts at or before the point, in reading order
  const isBefore = (offset: number) => {
    const place = placeOf(mirror, line, offset, size);
    return place.top + size.rowHeight <= rowTop || (place.top <= rowTop && place.left <= left);
  };
  let first = 0;
  let last = text.length;
  while (first < last) {
    const middle = Math.ceil((first + last) / 2);
    if (isBefore(middle)) first = middle;
    else last = middle - 1;
  }
  if (first < text.length) return { line, offset: characterStart(text, first) };
  const end = placeOf(mirror, line, text.length, size);
  return { line, offset: text.length + Math.max(0, Math.floor((left - end.left) / size.charWidth)) };
}

/** A line's text, without the space that keeps an empty line as tall as the others */
const lineText = (element: HTMLElement): string => (element.dataset.empty === undefined ? (element.textContent ?? '') : '');

function characterRect(element: HTMLElement, offset: number): DOMRect {
  const node = element.firstChild!;
  const text = node.nodeValue ?? '';
  const start = characterStart(text, offset);
  const range = document.createRange();
  range.setStart(node, start);
  range.setEnd(node, start + (text.codePointAt(start)! > 0xffff ? 2 : 1));
  return range.getClientRects()[0] ?? range.getBoundingClientRect();
}

let inset: number | null = null;

/** The space iOS keeps at both sides of a textarea's text, whatever its padding, in pixels; 0 in other browsers */
export function textareaInset(): number {
  if (inset !== null) return inset;
  const field = document.createElement('textarea');
  field.wrap = 'off';
  field.value = '0'.repeat(20);
  field.style.cssText = 'position:absolute;visibility:hidden;width:1px;padding:0;border:0;overflow:hidden;font:16px monospace;white-space:pre';
  const text = document.createElement('span');
  text.textContent = field.value;
  text.style.cssText = 'position:absolute;visibility:hidden;font:16px monospace;white-space:pre';
  document.body.append(field, text);
  // browsers round the width of the text up to a whole pixel, and may count the inset at one side only
  inset = field.scrollWidth - text.getBoundingClientRect().width > 2 ? 3 : 0;
  field.remove();
  text.remove();
  return inset;
}
