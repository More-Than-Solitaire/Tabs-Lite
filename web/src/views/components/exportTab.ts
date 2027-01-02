/** Exporting a tab, loaded once it's asked for: nothing else needs the PDF's fonts and layout. */
import type { ChordNotation } from '../../model/chord';
import { pdfMeasure, writePdf, type TextPainter, type TextPicture } from '../../model/pdfFile';
import { parseTabContent } from '../../model/tabContent';
import { exportFileName, FILE_TYPES, writeTabFile, type SongDetails, type TabFileFormat } from '../../model/tabFileExport';
import { layOutTabPdf, MONOSPACE_WIDTH, paperFor, type PdfFont } from '../../model/tabPdf';

/** How many pixels a point of text drawn as a picture has: 432 dots an inch, as fine as most printers */
const PIXELS_PER_POINT = 6;

/** The tab as it's shown, transposed and with its chords simplified (`content`, app markup), as a file in `format`. */
export async function tabFile(format: TabFileFormat, content: string, song: SongDetails, notation: ChordNotation): Promise<File> {
  const data = format === 'pdf' ? await tabPdf(content, song, notation) : writeTabFile(format, content, song);
  return new File([data], exportFileName(song.songName, song.artistName, format), { type: FILE_TYPES[format].mimeType });
}

/** The tab as a PDF, on the paper of the country the browser is set to. */
async function tabPdf(content: string, { songName, artistName }: SongDetails, notation: ChordNotation): Promise<Uint8Array<ArrayBuffer>> {
  const title = `${songName} - ${artistName}`;
  const paper = paperFor(new Intl.Locale(navigator.language || 'en').region);
  const painter = canvasPainter();
  return writePdf(title, layOutTabPdf(title, parseTabContent(content).blocks, notation, paper, pdfMeasure(painter)), paper, painter);
}

/** Draws text with this device's fonts. */
function canvasPainter(): TextPainter {
  const canvas = document.createElement('canvas');
  const context = canvas.getContext('2d', { willReadFrequently: true });
  if (!context) throw new Error('No canvas to draw text on');

  const setFont = (font: PdfFont, size: number) => {
    const weight = font === 'bold' || font === 'monoBold' ? 'bold ' : '';
    if (font !== 'mono' && font !== 'monoBold') {
      context.font = `${weight}${size}px Helvetica, Arial, sans-serif`;
      return;
    }
    // sized so its columns are as wide as Courier's, which the lines around it are in
    context.font = `${weight}100px monospace`;
    context.font = `${weight}${(size * MONOSPACE_WIDTH * 100) / context.measureText('0').width}px monospace`;
  };

  return {
    width(text, font, size) {
      setFont(font, size * PIXELS_PER_POINT);
      return context.measureText(text).width / PIXELS_PER_POINT;
    },
    picture(text, font, size): TextPicture | null {
      setFont(font, size * PIXELS_PER_POINT);
      const box = context.measureText(text);
      const left = Math.ceil(box.actualBoundingBoxLeft) + 1;
      const above = Math.ceil(box.actualBoundingBoxAscent) + 1;
      const columns = left + Math.ceil(box.actualBoundingBoxRight) + 1;
      const rows = above + Math.ceil(box.actualBoundingBoxDescent) + 1;
      if (columns <= 2 || rows <= 2) return null;
      canvas.width = columns;
      canvas.height = rows;
      // resizing the canvas resets it
      setFont(font, size * PIXELS_PER_POINT);
      context.fillText(text, left, above);
      return {
        bits: inkBits(context.getImageData(0, 0, columns, rows)),
        columns,
        rows,
        width: columns / PIXELS_PER_POINT,
        height: rows / PIXELS_PER_POINT,
        left: -left / PIXELS_PER_POINT,
        below: (rows - above) / PIXELS_PER_POINT,
      };
    },
  };
}

/** Which pixels are dark, as `TextPicture.bits`. Going by darkness keeps the face of an emoji, which is all one shape. */
function inkBits({ data, width, height }: ImageData): Uint8Array<ArrayBuffer> {
  const rowBytes = Math.ceil(width / 8);
  const bits = new Uint8Array(rowBytes * height).fill(255);
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      const i = (y * width + x) * 4;
      const brightness = (0.299 * data[i] + 0.587 * data[i + 1] + 0.114 * data[i + 2]) / 255;
      if (data[i + 3] * (1 - brightness) > 127) bits[y * rowBytes + (x >> 3)] &= ~(128 >> (x & 7));
    }
  }
  return bits;
}
