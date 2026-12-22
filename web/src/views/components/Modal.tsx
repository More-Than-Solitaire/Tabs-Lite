import type { ComponentChildren } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { useBackToClose } from '../../router';
import { usePhone } from './usePhone';
import { useSheetDrag } from './useSheetDrag';

/** What had focus before the dialogs that are open, or null if nothing did */
let opener: HTMLElement | null = null;
/** Set for a moment after a dialog closes, in which one opening takes its place */
let handingOver = false;

/** Gives focus back to what opened a dialog, even when that dialog led to another one, whose own opener is gone. */
function useReturnFocus() {
  useEffect(() => {
    const active = document.activeElement;
    if (active instanceof HTMLElement && active !== document.body) {
      if (!active.closest('dialog')) opener = active;
    } else if (!handingOver) opener = null;
    return () => {
      handingOver = true;
      setTimeout(() => {
        handingOver = false;
        if (document.activeElement === document.body && !document.querySelector('dialog[open]')) opener?.focus({ preventScroll: true });
      });
    };
  }, []);
}

/**
 * A modal `<dialog>` that closes on Escape, Back, the ✕ button or a click outside it. On phones the stylesheet makes it
 * a sheet from the bottom edge (the right one on a phone's side), which a swipe closes too. `class` is for a dialog
 * styled differently: `clear-sheet` doesn't dim the page, for settings whose effect shows there.
 */
export function Modal({
  title,
  titleAction,
  hideTitle = false,
  onClose,
  class: className,
  children,
}: {
  title: string;
  /** A button shown right after the title */
  titleAction?: ComponentChildren;
  /** Leaves the title to screen readers, for a list of actions that says what it is */
  hideTitle?: boolean;
  onClose: () => void;
  class?: string;
  children: ComponentChildren;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const phone = usePhone();
  useReturnFocus(); // before the dialog takes focus
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
  // Chrome on Android closes dialogs on Back by itself, and Back can come before this one has opened: close() does nothing then
  useBackToClose(true, () => (dialog.current?.open ? dialog.current.close() : onClose()));
  useSheetDrag(dialog, phone);
  useKeyboardInset(dialog);
  return (
    <dialog
      ref={dialog}
      class={className ? `modal ${className}` : 'modal'}
      aria-label={title}
      onClose={onClose}
      // a click on the dialog element itself is on the backdrop, outside its content
      onClick={(e) => e.target === dialog.current && dialog.current?.close()}
    >
      <div class="modal-content">
        <header class={hideTitle ? 'untitled' : undefined}>
          <div class="modal-title">
            <h2>{title}</h2>
            {titleAction}
          </div>
          <button type="button" class="icon-button modal-close" aria-label="Close" onClick={() => dialog.current?.close()}>
            ✕
          </button>
        </header>
        {children}
      </div>
    </dialog>
  );
}

/** Keeps `--keyboard` on `dialog` at how much of the screen's bottom the on-screen keyboard covers, which a sheet there has to clear. */
function useKeyboardInset(dialog: { current: HTMLDialogElement | null }) {
  useEffect(() => {
    const viewport = window.visualViewport;
    if (!viewport) return;
    const update = () => {
      // zoomed in, the visible part is smaller without a keyboard
      const covered = viewport.scale > 1.01 ? 0 : Math.max(0, window.innerHeight - viewport.height - viewport.offsetTop);
      dialog.current?.style.setProperty('--keyboard', `${Math.round(covered)}px`);
    };
    update();
    viewport.addEventListener('resize', update);
    viewport.addEventListener('scroll', update);
    return () => {
      viewport.removeEventListener('resize', update);
      viewport.removeEventListener('scroll', update);
    };
  }, []);
}
