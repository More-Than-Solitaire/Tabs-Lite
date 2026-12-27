import type { BlockSpan } from '../../model/cast';

/** Where a tab is on the page, in px from the top of the document */
export interface CastLayout {
  headerTop: number;
  blocks: BlockSpan[];
}

/** Where the tab in `article`'s header and content blocks are now */
export function measureCastLayout(article: HTMLElement): CastLayout {
  const scrollY = window.scrollY;
  const blocks: BlockSpan[] = [];
  article.querySelectorAll<HTMLElement>('.cast-content > .block').forEach((block, i) => {
    const rect = block.getBoundingClientRect();
    blocks.push({ top: rect.top + scrollY, bottom: rect.bottom + scrollY });
    if (i > 0) blocks[i - 1].bottom = blocks[i].top;
  });
  return { headerTop: article.getBoundingClientRect().top + scrollY, blocks };
}
