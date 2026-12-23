import { useState } from 'preact/hooks';
import { TabGuidePages } from '../TabGuide';
import { Modal } from './Modal';

const DISMISSED_KEY = 'tabslite:tabGuideDismissed';

/** Whether the card was closed on an earlier visit */
function wasDismissed(): boolean {
  try {
    return localStorage.getItem(DISMISSED_KEY) === '1';
  } catch {
    return false;
  }
}

/**
 * Offers the guide to writing tabs above the editor, until it's closed (the app's `TabGuideCard`). The guide opens in a
 * dialog rather than at `/guide`, since leaving the editor would ask what to do with the tab being written.
 */
export function TabGuideCard() {
  const [dismissed, setDismissed] = useState(wasDismissed);
  const [open, setOpen] = useState(false);
  if (dismissed) return null;

  const dismiss = () => {
    setDismissed(true);
    try {
      localStorage.setItem(DISMISSED_KEY, '1');
    } catch {
      // can't remember it; the card comes back next visit
    }
  };

  return (
    <>
      <aside class="notice tab-guide-card" aria-label="Guide to writing tabs">
        <div class="tab-guide-offer">
          <span>New to writing tabs? See how it works and what gets approved.</span>
          <button type="button" class="link-button" onClick={() => setOpen(true)}>
            Read the guide
          </button>
        </div>
        <button type="button" class="icon-button" aria-label="Dismiss" onClick={dismiss}>
          ✕
        </button>
      </aside>
      {open && (
        <Modal title="Writing a tab" onClose={() => setOpen(false)}>
          <TabGuidePages onDone={() => setOpen(false)} />
        </Modal>
      )}
    </>
  );
}
