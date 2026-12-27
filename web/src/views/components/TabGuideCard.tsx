import { useState } from 'preact/hooks';
import { useDismissed } from '../../store/flags';
import { TabGuidePages } from '../TabGuide';
import { Modal } from './Modal';

const DISMISSED_KEY = 'tabslite:tabGuideDismissed';

/**
 * Offers the guide to writing tabs above the editor, until it's closed (the app's `TabGuideCard`). The guide opens in a
 * dialog rather than at `/guide`, since leaving the editor would ask what to do with the tab being written.
 */
export function TabGuideCard() {
  const [dismissed, dismiss] = useDismissed(DISMISSED_KEY);
  const [open, setOpen] = useState(false);
  if (dismissed) return null;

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
