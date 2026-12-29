import { useEffect, useState } from 'preact/hooks';
import { Icon } from './Icon';

/** How long a message shows, in ms: longer with a button, which takes time to reach */
const SHOWN_MS = 4_000;
const SHOWN_WITH_ACTION_MS = 8_000;

interface Message {
  text: string;
  /** A button that undoes what the message says, or does more with it */
  action?: { label: string; run: () => void };
}

let message: Message | null = null;
let listener: ((m: Message | null) => void) | null = null;

function setMessage(next: Message | null) {
  message = next;
  listener?.(next);
}

/**
 * Says what just happened at the bottom of the screen for a few seconds, in place of any message there. Returns a
 * function that takes the message away early, for one whose action no longer applies.
 */
export function showSnackbar(text: string, action?: Message['action']): () => void {
  const shown: Message = { text, action };
  setMessage(shown);
  return () => {
    if (message === shown) setMessage(null);
  };
}

/** Where `showSnackbar`'s messages show. The app has one, always there so screen readers announce what appears in it. */
export function Snackbar() {
  const [shown, setShown] = useState(message);
  /** Whether it's pointed at or one of its buttons has focus, which keeps it there */
  const [held, setHeld] = useState(false);
  useEffect(() => {
    listener = setShown;
    setShown(message); // one from as the app started, before this was listening
    return () => void (listener = null);
  }, []);
  useEffect(() => {
    if (!shown || held) return;
    const timer = setTimeout(() => setMessage(null), shown.action ? SHOWN_WITH_ACTION_MS : SHOWN_MS);
    return () => clearTimeout(timer);
  }, [shown, held]);
  const close = () => {
    setHeld(false);
    setMessage(null);
  };
  return (
    <div class="snackbar-area" role="status">
      {shown && (
        <div
          class="snackbar"
          // a tap also enters it, and may never leave
          onPointerEnter={(e) => e.pointerType === 'mouse' && setHeld(true)}
          onPointerLeave={() => setHeld(false)}
          onFocusIn={() => setHeld(true)}
          onFocusOut={() => setHeld(false)}
        >
          <span>{shown.text}</span>
          {shown.action && (
            <button
              type="button"
              onClick={() => {
                const { run } = shown.action!;
                close(); // first, since running it may show another message
                run();
              }}
            >
              {shown.action.label}
            </button>
          )}
          <button type="button" class="icon-button" aria-label="Close" title="Close" onClick={close}>
            <Icon name="close" />
          </button>
        </div>
      )}
    </div>
  );
}
