import type { ComponentChild } from 'preact';
import { useRef, useState } from 'preact/hooks';

/** A chord's shapes side by side, one at a time: swiped between, or changed with the buttons under them. `labels` say which each one is. */
export function ShapePager({ labels, children }: { labels: string[]; children: ComponentChild[] }) {
  const pages = useRef<HTMLDivElement>(null);
  const [index, setIndex] = useState(0);
  /** The shape a button is scrolling to, so the ones on the way don't count as shown */
  const goal = useRef<number | null>(null);
  const count = children.length;

  const goTo = (page: number) => {
    const el = pages.current;
    if (!el) return;
    goal.current = page;
    setIndex(page);
    const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
    el.scrollTo({ left: page * el.clientWidth, behavior: still ? 'instant' : 'smooth' });
  };
  const onScroll = () => {
    const el = pages.current;
    if (!el?.clientWidth) return;
    const shown = Math.min(count - 1, Math.max(0, Math.round(el.scrollLeft / el.clientWidth)));
    if (goal.current !== null && shown !== goal.current) return;
    goal.current = null;
    setIndex(shown);
  };
  /** A finger takes over from the button */
  const onTouchStart = () => {
    goal.current = null;
  };

  return (
    <>
      <div ref={pages} class="shape-pages" onScroll={onScroll} onTouchStart={onTouchStart} onWheel={onTouchStart}>
        {children.map((child, i) => (
          <div key={i} class="diagram-area" aria-hidden={i !== index}>
            {child}
          </div>
        ))}
      </div>
      {count > 1 && (
        <div class="pager">
          <button type="button" disabled={index === 0} onClick={() => goTo(index - 1)} aria-label="Previous shape">
            <Chevron points="15 5 8 12 15 19" />
          </button>
          <span aria-live="polite">{labels[index]}</span>
          <button type="button" disabled={index === count - 1} onClick={() => goTo(index + 1)} aria-label="Next shape">
            <Chevron points="9 5 16 12 9 19" />
          </button>
        </div>
      )}
    </>
  );
}

/** A centred chevron; a ‹ or › character sits low and off-centre in a round button. */
function Chevron({ points }: { points: string }) {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <polyline points={points} />
    </svg>
  );
}
