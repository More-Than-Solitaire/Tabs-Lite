import { useEffect, useState } from 'preact/hooks';
import { isApplePlatform, isShortcutListKey } from '../../model/shortcuts';
import { Modal } from './Modal';

/** The site's shortcuts by where they work; `Mod` is Ctrl, or ⌘ on Apple keyboards */
const GROUPS: { title: string; shortcuts: [name: string, keys: string][] }[] = [
  {
    title: 'Everywhere',
    shortcuts: [
      ['Search (Pro)', 'Mod K or /'],
      ['Search field on this page', 'Mod F'],
      ['Keyboard shortcuts', 'Mod /'],
    ],
  },
  {
    title: 'On a tab',
    shortcuts: [
      ['Bigger or smaller text', 'Mod + / −'],
      ['Normal text size', 'Mod 0'],
      ['Transpose', 'Alt ↑ / ↓'],
      ['Start or pause autoscroll', 'Mod Enter'],
      ['Faster or slower autoscroll', 'Mod ↑ / ↓'],
      ['Previous or next song in playlist (Pro)', 'Mod ← / →'],
    ],
  },
  {
    title: 'In the tab editor',
    shortcuts: [
      ['Save draft', 'Mod S'],
      ['Undo', 'Mod Z'],
      ['Redo', 'Mod Shift Z'],
    ],
  },
  {
    title: 'With songs selected',
    shortcuts: [
      ['Select all', 'Mod A'],
      ['Remove', 'Delete'],
      ['Clear selection', 'Esc'],
    ],
  },
];

/** `keys` as they're written on the platform's keyboards */
const onKeyboard = (keys: string, apple: boolean) => (apple ? keys.replace('Mod', '⌘').replace('Alt', '⌥') : keys.replace('Mod', 'Ctrl'));

/** The list of keyboard shortcuts, which Ctrl/⌘ / opens. The app renders one. */
export function ShortcutList() {
  const [open, setOpen] = useState(false);
  const apple = isApplePlatform(navigator.platform);
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || !isShortcutListKey(event, apple) || (event.target as HTMLElement | null)?.closest('dialog')) return;
      event.preventDefault();
      setOpen(true);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);
  if (!open) return null;
  return (
    <Modal title="Keyboard shortcuts" onClose={() => setOpen(false)}>
      {GROUPS.map((group) => (
        <section class="shortcut-group" key={group.title}>
          <h3>{group.title}</h3>
          <dl>
            {group.shortcuts.map(([name, keys]) => (
              <div key={name}>
                <dt>{name}</dt>
                <dd>{onKeyboard(keys, apple)}</dd>
              </div>
            ))}
          </dl>
        </section>
      ))}
    </Modal>
  );
}
