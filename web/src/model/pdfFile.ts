/**
 * Writes pages of text as a PDF. Text every PDF reader has the letters for is written as text, in the fonts they all have
 * (Helvetica and Courier), so the file needs none of its own; other text (Cyrillic, Japanese, emoji) is drawn as a picture.
 */
import { HELVETICA_BOLD_WIDTHS, HELVETICA_WIDTHS } from './helveticaWidths';
import { MONOSPACE_WIDTH, type MeasureText, type Paper, type PdfFont, type PdfText } from './tabPdf';

/** A picture of some text, in black on nothing. Sizes and offsets are in points. */
export interface TextPicture {
  /** The pixels from the top left, a bit each and every row starting a byte: 0 is black, 1 is see-through */
  bits: Uint8Array<ArrayBuffer>;
  columns: number;
  rows: number;
  width: number;
  height: number;
  /** From the text's start to the picture's left edge, and from its baseline down to its bottom edge */
  left: number;
  below: number;
}

/** Draws the text PDF readers don't have the letters for, in the fonts of this device */
export interface TextPainter {
  /** How wide the text is, in points */
  width: MeasureText;
  /** Null for text with nothing to see in it */
  picture(text: string, font: PdfFont, size: number): TextPicture | null;
}

/** The PDF fonts' names, in the order their objects are written in */
const FONT_NAMES: Record<PdfFont, string> = { regular: 'Helvetica', bold: 'Helvetica-Bold', mono: 'Courier', monoBold: 'Courier-Bold' };
const FONTS = Object.keys(FONT_NAMES) as PdfFont[];

/** The characters of WinAnsi, the encoding of the fonts every reader has, from code 128 to 159; the rest are Latin-1's */
const WIN_ANSI_128 = '€\0‚ƒ„…†‡ˆ‰Š‹Œ\0Ž\0\0‘’“”•–—˜™š›œ\0žŸ';

/** The WinAnsi code of each character of `text`, or null if it has one that isn't in it */
export function winAnsi(text: string): number[] | null {
  const codes: number[] = [];
  for (let i = 0; i < text.length; i++) {
    const unit = text.charCodeAt(i);
    const special = unit > 255 ? WIN_ANSI_128.indexOf(text[i]) : -1;
    if (special >= 0) codes.push(128 + special);
    else if (unit === 0xa0 || unit < 32) codes.push(32);
    else if (unit < 127 || (unit > 0xa0 && unit < 256)) codes.push(unit);
    else return null;
  }
  return codes;
}

/** Measures text in the PDF's fonts, and with `painter` what it draws. */
export function pdfMeasure(painter: Pick<TextPainter, 'width'>): MeasureText {
  return (text, font, size) => {
    const codes = winAnsi(text);
    if (!codes) return painter.width(text, font, size);
    if (font === 'mono' || font === 'monoBold') return codes.length * MONOSPACE_WIDTH * size;
    const widths = font === 'bold' ? HELVETICA_BOLD_WIDTHS : HELVETICA_WIDTHS;
    return (codes.reduce((sum, code) => sum + widths[code - 32], 0) * size) / 1000;
  };
}

/** A PDF with `pages` on `paper`, named `title` in its details. */
export async function writePdf(title: string, pages: PdfText[][], paper: Paper, painter: TextPainter): Promise<Uint8Array<ArrayBuffer>> {
  // objects 1 to 3 are the catalog, the page tree and the details, then the fonts
  const objects: Uint8Array[] = [];
  const add = (object: Uint8Array): number => objects.push(object);
  const pageIds: number[] = [];
  add(ascii('<< /Type /Catalog /Pages 2 0 R >>'));
  add(new Uint8Array()); // the page tree lists the pages, so it's written last
  add(ascii(`<< /Title <feff${hex(utf16(title), 4)}> /Producer (Tabs Lite) >>`));
  const fontIds = FONTS.map((font) => add(ascii(`<< /Type /Font /Subtype /Type1 /BaseFont /${FONT_NAMES[font]} /Encoding /WinAnsiEncoding >>`)));
  const fonts = fontIds.map((id, i) => `/F${i} ${id} 0 R`).join(' ');

  for (const page of pages) {
    let content = '';
    let pictures = '';
    for (const { text, x, y, font, size } of page) {
      const codes = winAnsi(text);
      if (codes) {
        content += `BT /F${FONTS.indexOf(font)} ${number(size)} Tf ${number(x)} ${number(paper.height - y)} Td <${hex(codes, 2)}> Tj ET\n`;
        continue;
      }
      const picture = painter.picture(text, font, size);
      if (!picture) continue;
      const dictionary = `/Type /XObject /Subtype /Image /ImageMask true /BitsPerComponent 1 /Width ${picture.columns} /Height ${picture.rows}`;
      const id = add(await stream(dictionary, picture.bits));
      pictures += `/P${id} ${id} 0 R `;
      const place = [picture.width, 0, 0, picture.height, x + picture.left, paper.height - y - picture.below];
      content += `q ${place.map(number).join(' ')} cm /P${id} Do Q\n`;
    }
    const contentId = add(await stream('', ascii(content)));
    const resources = `<< /Font << ${fonts} >> /XObject << ${pictures}>> >>`;
    pageIds.push(
      add(ascii(`<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${paper.width} ${paper.height}] /Resources ${resources} /Contents ${contentId} 0 R >>`)),
    );
  }
  objects[1] = ascii(`<< /Type /Pages /Count ${pageIds.length} /Kids [${pageIds.map((id) => `${id} 0 R`).join(' ')}] >>`);

  // the second line has bytes above 127, which tell file transfers it isn't text
  const parts = [ascii('%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n')];
  const offsets: number[] = [];
  let length = parts[0].length;
  const write = (part: Uint8Array<ArrayBuffer>) => {
    parts.push(part);
    length += part.length;
  };
  objects.forEach((object, i) => {
    offsets.push(length);
    write(concat([ascii(`${i + 1} 0 obj\n`), object, ascii('\nendobj\n')]));
  });
  const table = length;
  const rows = offsets.map((offset) => `${String(offset).padStart(10, '0')} 00000 n \n`).join('');
  write(ascii(`xref\n0 ${objects.length + 1}\n0000000000 65535 f \n${rows}`));
  write(ascii(`trailer\n<< /Size ${objects.length + 1} /Root 1 0 R /Info 3 0 R >>\nstartxref\n${table}\n%%EOF\n`));
  return concat(parts);
}

/** A stream object with `data`, compressed where the browser can (Safari before 16.4 can't) */
async function stream(dictionary: string, data: Uint8Array<ArrayBuffer>): Promise<Uint8Array> {
  const compresses = typeof CompressionStream !== 'undefined';
  const body = compresses ? new Uint8Array(await new Response(new Blob([data]).stream().pipeThrough(new CompressionStream('deflate'))).arrayBuffer()) : data;
  const filter = compresses ? ' /Filter /FlateDecode' : '';
  return concat([ascii(`<< ${dictionary} /Length ${body.length}${filter} >>\nstream\n`), body, ascii('\nendstream')]);
}

/** A number with at most two decimals, which is less than a printer's dot */
const number = (value: number) => String(Math.round(value * 100) / 100);

/** Numbers in hexadecimal, `digits` each */
const hex = (values: number[], digits: number) => values.map((value) => value.toString(16).padStart(digits, '0')).join('');

/** The UTF-16 code units of `text` */
const utf16 = (text: string) => Array.from({ length: text.length }, (_, i) => text.charCodeAt(i));

/** `text`, whose characters are all below 256, as a byte each */
const ascii = (text: string) => Uint8Array.from(utf16(text));

/** `parts` one after another */
function concat(parts: Uint8Array[]): Uint8Array<ArrayBuffer> {
  const whole = new Uint8Array(parts.reduce((sum, part) => sum + part.length, 0));
  let offset = 0;
  for (const part of parts) {
    whole.set(part, offset);
    offset += part.length;
  }
  return whole;
}
