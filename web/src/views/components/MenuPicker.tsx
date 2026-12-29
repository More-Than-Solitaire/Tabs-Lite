import type { ComponentChildren } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { useBackToClose } from '../../router';
import { Icon } from './Icon';
import { Modal } from './Modal';

/** The least room left between a menu and the window's right edge, in CSS px */
const EDGE = 16;

/** A button that opens something to pick from: a menu under it, or on phones a sheet called `title`. */
export function MenuPicker({
  label,
  title,
  hint,
  phone,
  class: className,
  children,
}: {
  /** What the button says */
  label: ComponentChildren;
  title: string;
  /** What the button does, for a tooltip */
  hint: string;
  phone: boolean;
  /** The button's class */
  class: string;
  /** What's in the menu, drawn only while it's open; `close` closes it */
  children: (close: () => void) => ComponentChildren;
}) {
  const [open, setOpen] = useState(false);
  const close = () => setOpen(false);
  const picker = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const menuOpen = open && !phone;
  useBackToClose(menuOpen, close);
  useEffect(() => {
    if (!menuOpen) return;
    const onPointerDown = (event: PointerEvent) => {
      if (!picker.current?.contains(event.target as Node)) close();
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      close();
      button.current?.focus();
    };
    document.addEventListener('pointerdown', onPointerDown);
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [menuOpen]);
  // a button near the right edge would open a menu past it, which scrolls the page sideways
  useLayoutEffect(() => {
    if (!menu.current) return;
    const past = menu.current.getBoundingClientRect().right - (document.documentElement.clientWidth - EDGE);
    if (past > 0) menu.current.style.marginLeft = `${-past}px`;
  }, [menuOpen]);

  return (
    <div
      ref={picker}
      class="menu-picker"
      // Safari doesn't focus a clicked button, so a click in the menu may move focus to nothing
      onFocusOut={(e) => menuOpen && e.relatedTarget && !picker.current?.contains(e.relatedTarget as Node) && close()}
    >
      <button
        ref={button}
        type="button"
        class={className}
        title={hint}
        aria-haspopup={phone ? 'dialog' : undefined}
        aria-expanded={phone ? undefined : open}
        onClick={() => setOpen(!open)}
      >
        {label}
        <Icon name="down" />
      </button>
      {menuOpen && <div ref={menu} class="picker-menu">{children(close)}</div>}
      {open && phone && (
        <Modal title={title} onClose={close}>
          {children(close)}
        </Modal>
      )}
    </div>
  );
}
