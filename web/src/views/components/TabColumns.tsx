import type { RefObject } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import type { ChordNotation } from '../../model/chord';
import { isHeading, paginate, type BlockRange } from '../../model/tabColumns';
import type { ContentBlock } from '../../model/tabContent';
import { Block } from './TabContentBlocks';

/** Space between blocks, in em, as `.block + .block` in style.css (and its `.space-before`). */
const BLOCK_GAP_EM = 0.75;
const PARAGRAPH_GAP_EM = 2;

/**
 * Tab content laid out like a printed songbook: pages as tall as `pageHeight`, each with `columns`
 * side-by-side columns that read down the first, then the next. Blocks are never split between
 * columns. The blocks are measured where they're shown (every column is as wide), and laid out again
 * when the content, text size, page height or width changes.
 *
 * @param pagesRef Set to the page elements, in order, for page turning
 */
export function TabColumns({
  blocks,
  columns,
  pageHeight,
  fontSize,
  onChord,
  notation,
  pagesRef,
}: {
  blocks: ContentBlock[];
  columns: number;
  pageHeight: number;
  fontSize: number;
  onChord: (chord: string) => void;
  notation: ChordNotation;
  pagesRef: RefObject<HTMLElement[]>;
}) {
  const container = useRef<HTMLDivElement>(null);
  const [pages, setPages] = useState<BlockRange[][] | null>(null);
  const [width, setWidth] = useState(0);
  const [fontsLoaded, setFontsLoaded] = useState(false);

  // Until the blocks are measured (or after they change), everything goes in the first column.
  const covers = pages !== null && pages.at(-1)?.at(-1)?.end === blocks.length;
  const shown: BlockRange[][] = covers ? pages : [[{ start: 0, end: blocks.length }]];

  const layout = () => {
    const root = container.current;
    if (!root) return;
    const elements = root.querySelectorAll<HTMLElement>('.tab-column > .block');
    if (elements.length !== blocks.length) return;
    const page = root.querySelector<HTMLElement>('.tab-page');
    const style = page ? getComputedStyle(page) : null;
    const chrome = style
      ? parseFloat(style.paddingTop) + parseFloat(style.paddingBottom) + parseFloat(style.borderTopWidth) + parseFloat(style.borderBottomWidth)
      : 0;
    const heights = Array.from(elements, (el, i) => {
      const gap = i === 0 ? 0 : (blocks[i].spaceBefore ? PARAGRAPH_GAP_EM : BLOCK_GAP_EM) * fontSize;
      return el.offsetHeight + gap;
    });
    const next = paginate(heights, Math.floor(pageHeight - chrome), columns, (i) => isHeading(blocks[i]));
    setPages((current) => (JSON.stringify(current) === JSON.stringify(next) ? current : next));
  };

  useLayoutEffect(layout, [blocks, columns, pageHeight, fontSize, width, fontsLoaded]);

  useEffect(() => {
    const root = container.current;
    if (!root) return;
    // only the width changes the blocks' heights; the height changes with the layout itself
    const observer = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width)));
    observer.observe(root);
    // web fonts loading change the heights too
    let cancelled = false;
    void document.fonts?.ready.then(() => !cancelled && setFontsLoaded(true));
    return () => {
      cancelled = true;
      observer.disconnect();
    };
  }, []);

  useLayoutEffect(() => {
    pagesRef.current = Array.from(container.current?.querySelectorAll<HTMLElement>('.tab-page') ?? []);
  });

  return (
    <div ref={container} class="tab-pages" style={{ '--tab-page-height': `${pageHeight}px`, '--tab-columns': columns }}>
      {shown.map((page, p) => (
        <div key={p} class="tab-page">
          {Array.from({ length: columns }, (_, c) => {
            const range = page[c];
            return (
              <div key={c} class="tab-column">
                {range &&
                  blocks
                    .slice(range.start, range.end)
                    .map((block, i) => <Block key={range.start + i} block={block} onChord={onChord} notation={notation} />)}
              </div>
            );
          })}
        </div>
      ))}
    </div>
  );
}
