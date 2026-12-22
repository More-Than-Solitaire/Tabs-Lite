import type { ComponentChildren } from 'preact';
import { useEffect, useId, useRef, useState } from 'preact/hooks';
import { useBackToClose } from '../../router';

/**
 * A ⋯ button that shows and hides `children` in a panel, for what doesn't fit on a phone. The panel is placed under
 * the nearest positioned ancestor, and closes on Escape, Back, a click outside it, or when focus leaves it.
 */
export function MoreMenu({ label, children }: { /** What the button and its panel are called by screen readers */ label: string; children: ComponentChildren }) {
  const [open, setOpen] = useState(false);
  const wrapper = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const panelId = useId();
  useBackToClose(open, () => setOpen(false));

  useEffect(() => {
    if (!open) return;
    // a dialog opened from the panel returns focus to its button there, so the panel stays open under it
    const isOutside = (target: EventTarget | null) => target instanceof Element && !wrapper.current?.contains(target) && !target.closest('dialog');
    const closeIfOutside = (event: MouseEvent) => isOutside(event.target) && setOpen(false);
    const onFocusOut = (event: FocusEvent) => isOutside(event.relatedTarget) && setOpen(false);
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || (event.target as Element | null)?.closest?.('dialog')) return;
      setOpen(false);
      button.current?.focus();
    };
    const element = wrapper.current;
    // click rather than pointerdown, so scrolling the tab by touch keeps the panel open
    document.addEventListener('click', closeIfOutside);
    document.addEventListener('keydown', onKey);
    element?.addEventListener('focusout', onFocusOut);
    return () => {
      document.removeEventListener('click', closeIfOutside);
      document.removeEventListener('keydown', onKey);
      element?.removeEventListener('focusout', onFocusOut);
    };
  }, [open]);

  return (
    <div ref={wrapper} class="more-menu">
      <button ref={button} type="button" aria-label={label} title={label} aria-expanded={open} aria-controls={open ? panelId : undefined} onClick={() => setOpen((o) => !o)}>
        <span aria-hidden="true">⋯</span>
      </button>
      {open && (
        <div id={panelId} class="more-menu-panel" role="group" aria-label={label}>
          {children}
        </div>
      )}
    </div>
  );
}
