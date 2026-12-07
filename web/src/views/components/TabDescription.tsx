import { useLayoutEffect, useRef, useState } from 'preact/hooks';

/**
 * The tab's description (background on the song and notes on this version), shown as one line that
 * expands to all of it when clicked, like the app. Give it a `key` of the tab ID so a new tab starts
 * collapsed.
 */
export function TabDescription({ text }: { text: string }) {
  const [expanded, setExpanded] = useState(false);
  // whether the collapsed line is cut off, so there's more to show
  const [truncated, setTruncated] = useState(false);
  const ref = useRef<HTMLParagraphElement>(null);

  useLayoutEffect(() => {
    const el = ref.current;
    if (!el || expanded) return;
    const measure = () => setTruncated(el.scrollWidth > el.clientWidth);
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(el);
    return () => observer.disconnect();
  }, [text, expanded]);

  const trimmed = text.trim();
  if (!trimmed) return null;

  const toggle = () => setExpanded((e) => !e);
  const tappable = expanded || truncated;
  return (
    <p
      ref={ref}
      class={`description${expanded ? ' expanded' : ''}${tappable ? ' tappable' : ''}`}
      role={tappable ? 'button' : undefined}
      tabIndex={tappable ? 0 : undefined}
      aria-expanded={tappable ? expanded : undefined}
      title={tappable && !expanded ? 'Show full description' : undefined}
      onClick={tappable ? toggle : undefined}
      onKeyDown={
        tappable
          ? (e) => {
              if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                toggle();
              }
            }
          : undefined
      }
    >
      {trimmed}
    </p>
  );
}
