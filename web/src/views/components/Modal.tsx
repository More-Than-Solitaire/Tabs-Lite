import type { ComponentChildren } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { useBackToClose } from '../../router';

/** A modal `<dialog>` that closes on Escape, Back, the ✕ button or a backdrop click. `class` is for a dialog styled differently. */
export function Modal({
  title,
  titleAction,
  onClose,
  class: className,
  children,
}: {
  title: string;
  /** A button shown right after the title */
  titleAction?: ComponentChildren;
  onClose: () => void;
  class?: string;
  children: ComponentChildren;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
  // Chrome on Android closes dialogs on Back by itself; one that's closed already ignores close()
  useBackToClose(true, () => dialog.current?.close());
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
        <header>
          <div class="modal-title">
            <h2>{title}</h2>
            {titleAction}
          </div>
          <button type="button" class="icon-button" aria-label="Close" onClick={() => dialog.current?.close()}>
            ✕
          </button>
        </header>
        {children}
      </div>
    </dialog>
  );
}
