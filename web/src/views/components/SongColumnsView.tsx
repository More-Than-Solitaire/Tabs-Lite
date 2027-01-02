import { render, type RefObject } from 'preact';
import { useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks';
import type { ChordNotation } from '../../model/chord';
import { COLUMN_GAP, columnsHeight, largestTextSize, longestFixedLine, songColumnsLayout, type SongColumns, type SongRoom } from '../../model/songColumns';
import type { ContentBlock } from '../../model/tabContent';
import { chordLineHeight } from '../../model/tabLayout';
import type { FontStyle } from '../../store/settings';
import { TabContentBlocks, type ChordClick } from './TabContentBlocks';

/** How long the page has to keep its size before the song is fitted to it again, in ms: dragging the pinned chords changes it all along */
const SETTLE_MS = 150;

interface SongProps {
  blocks: ContentBlock[];
  onChord: ChordClick;
  notation: ChordNotation;
  compact: boolean;
  /** Whether the chords are being followed (Smart Scroll) */
  following: boolean;
}

/**
 * The song of the tab page in `article`, under what sticks to the top of the screen (`sticky`), in the `chosen` columns where
 * there's room. The first column is the song in the page, as it is without columns, so whatever scrolls or measures it works
 * the same; the others are copies of it, drawn further up. With `fit`, finds the text size at which all of it is on the screen.
 */
export function SongColumnsView({
  article,
  sticky,
  chosen,
  fit,
  onFit,
  pinching,
  fontSize,
  fontStyle,
  ...song
}: {
  article: RefObject<HTMLElement | null>;
  sticky: RefObject<HTMLElement | null>;
  chosen: SongColumns;
  fit: boolean;
  /** Called with the text size in px at which the song fits on the screen, or null if it's too long for any */
  onFit: (fontSize: number | null) => void;
  /** Whether the text size is being pinched, during which the number of columns stays */
  pinching: boolean;
  /** In px */
  fontSize: number;
  /** The site's font, which changes how tall the song is */
  fontStyle: FontStyle;
} & SongProps) {
  const { blocks, compact, notation } = song;
  const box = useRef<HTMLDivElement>(null);
  const first = useRef<HTMLDivElement>(null);
  const bottomProbe = useRef<HTMLDivElement>(null);
  const room = useSongRoom(box, bottomProbe, sticky);
  const longestLine = useMemo(() => longestFixedLine(blocks), [blocks]);
  const settledFontSize = useRef(fontSize);
  if (!pinching) settledFontSize.current = fontSize;
  const lineHeight = chordLineHeight(compact);
  const layout = room && songColumnsLayout(chosen, room, fontSize, lineHeight, longestLine, settledFontSize.current);
  const count = layout?.count ?? 1;

  // places the copies, and again as the page's header scrolls away, which leaves more room for each column
  useLayoutEffect(() => {
    const element = box.current;
    const strip = first.current;
    if (!element || !strip || !room || !layout) return;
    const { top, bottom } = room;
    let placed: number | null = null;
    const place = () => {
      if (count === 1) return;
      const start = Math.max(top, element.getBoundingClientRect().top);
      const stride = Math.max(0, Math.min(layout.stride, bottom - start - layout.overlap));
      if (stride === placed) return;
      placed = stride;
      const height = strip.offsetHeight;
      element.style.setProperty('--stride', `${stride}px`);
      element.querySelectorAll<HTMLElement>(':scope > [data-column]').forEach((part) => {
        // nothing is left for a column once the one before it ends with the song
        part.hidden = height <= Number(part.dataset.column) * stride + layout.overlap;
      });
    };
    const resize = () => {
      element.style.height = count > 1 ? `${columnsHeight(layout, strip.offsetHeight)}px` : '';
      // so that a short song can be scrolled up to where all of it shows
      element.style.minHeight = fit ? `${bottom - top}px` : '';
      placed = null;
      place();
    };
    resize();
    const observer = new ResizeObserver(resize);
    observer.observe(strip);
    window.addEventListener('scroll', place, { passive: true });
    return () => {
      observer.disconnect();
      window.removeEventListener('scroll', place);
    };
  }, [room, count, layout?.stride, layout?.overlap, fit]);

  const latest = useRef({ onFit, fontSize });
  latest.current = { onFit, fontSize };
  const fonts = useLoadedFonts();
  /** Whether the song was on the screen without fitting it, so turning that on is the user's doing and not how the tab opened */
  const seenUnfitted = useRef(false);
  const settled = useRef(false);
  useLayoutEffect(() => {
    if (!room) return;
    if (!fit) {
      seenUnfitted.current = true;
      settled.current = false;
      return;
    }
    const refit = () => {
      const element = box.current;
      if (!element || !article.current) return;
      const size = fittedSize(article.current, room, chosen, lineHeight, longestLine, song);
      const turnedOn = seenUnfitted.current;
      seenUnfitted.current = false;
      const readingSong = element.getBoundingClientRect().top <= room.top + 1;
      const resized = size !== null && size !== latest.current.fontSize;
      latest.current.onFit(size);
      if (size === null || !(turnedOn || (resized && readingSong))) return;
      // once it's drawn at that size
      requestAnimationFrame(() => window.scrollBy({ top: element.getBoundingClientRect().top - room.top, behavior: 'instant' }));
    };
    // before it's first seen, but then not for every step of a change
    if (!settled.current) {
      settled.current = true;
      refit();
      return;
    }
    const timer = setTimeout(refit, SETTLE_MS);
    return () => clearTimeout(timer);
  }, [fit, room, chosen, blocks, notation, compact, fontStyle, fonts]);

  const copies = Array.from({ length: count - 1 }, (_, i) => i + 1);
  return (
    <div ref={box} class="song-columns" style={{ '--columns': count, '--column-gap': `${COLUMN_GAP}px`, '--overlap': `${layout?.overlap ?? 0}px` }}>
      <div ref={bottomProbe} class="screen-probe" aria-hidden="true" />
      <div ref={first} class="song-column">
        <TabContentBlocks {...song} fontSize={fontSize} class="cast-content" />
      </div>
      {copies.map((column) => (
        <div key={column} class="song-column copy" data-column={column} style={{ '--column': column }} aria-hidden="true">
          <TabContentBlocks {...song} fontSize={fontSize} copy />
        </div>
      ))}
      {/* fades out the end of each column that the next one repeats */}
      {copies.map((column) => (
        <div key={`end${column}`} class="column-end" data-column={column} style={{ '--column': column - 1 }}>
          <div />
        </div>
      ))}
    </div>
  );
}

/** The biggest text size at which `song` is all on the screen in `room`, or null if there's none, by drawing it unseen in `page`. */
function fittedSize(page: HTMLElement, room: SongRoom, chosen: SongColumns, lineHeight: number, longestLine: number, song: SongProps): number | null {
  const unseen = document.createElement('div');
  unseen.className = 'song-columns unseen';
  unseen.style.width = `${room.width}px`;
  page.append(unseen);
  let characterWidth = 0;
  const draw = (fontSize: number, width: number) => {
    unseen.style.width = `${width}px`;
    const tablatureColumns = characterWidth > 0 ? Math.floor(width / (characterWidth * fontSize)) : null;
    render(<TabContentBlocks {...song} fontSize={fontSize} tablatureColumns={tablatureColumns} copy />, unseen);
  };
  try {
    const sample = 20;
    draw(sample, room.width);
    const probe = unseen.querySelector('.column-probe');
    if (probe?.textContent) characterWidth = probe.getBoundingClientRect().width / probe.textContent.length / sample;
    return largestTextSize((size) => {
      const { width, readableHeight } = songColumnsLayout(chosen, room, size, lineHeight, longestLine);
      draw(size, width);
      return unseen.scrollWidth <= Math.ceil(width) && unseen.offsetHeight <= readableHeight;
    });
  } finally {
    render(null, unseen);
    unseen.remove();
  }
}

/** The room the song in `box` has, kept up to date, or null before it's measured. `probe` is as tall as the screen without the browser's bars. */
function useSongRoom(box: RefObject<HTMLElement | null>, probe: RefObject<HTMLElement | null>, sticky: RefObject<HTMLElement | null>): SongRoom | null {
  const [room, setRoom] = useState<SongRoom | null>(null);
  useLayoutEffect(() => {
    const element = box.current;
    const screen = probe.current;
    const bar = sticky.current;
    if (!element || !screen) return;
    // pinned chords stick together with the toolbar, in a wrapper
    const stuck = bar?.closest<HTMLElement>('.tab-controls.pinned') ?? bar;
    const measure = () => {
      const width = element.clientWidth;
      // it sticks below the notch, where there is one
      const top = stuck ? Math.round(stuck.offsetHeight + (parseFloat(getComputedStyle(stuck).top) || 0)) : 0;
      const bottom = screen.clientHeight - parseFloat(getComputedStyle(screen).paddingBottom);
      if (width > 0) setRoom((old) => (old && old.width === width && old.top === top && old.bottom === bottom ? old : { width, top, bottom }));
    };
    measure();
    const observer = new ResizeObserver(measure);
    for (const el of [element, screen, stuck]) if (el) observer.observe(el);
    return () => observer.disconnect();
  });
  return room;
}

/** Goes up whenever a font has loaded, as text may be another size in it. */
function useLoadedFonts(): number {
  const [loads, setLoads] = useState(0);
  useLayoutEffect(() => {
    const onLoaded = () => setLoads((n) => n + 1);
    document.fonts?.addEventListener('loadingdone', onLoaded);
    return () => document.fonts?.removeEventListener('loadingdone', onLoaded);
  }, []);
  return loads;
}
