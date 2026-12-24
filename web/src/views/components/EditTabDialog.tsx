import { FIX_LIMIT_TEXT, type FixLimit } from '../../model/fixLimit';
import { Modal } from './Modal';

/**
 * Asks whether to write a new version of the song from a tab (at `versionUrl`) or, less prominently, fix the tab itself
 * (at `fixUrl`), saying what `limit` allows (the app's `EditTabChoiceDialog`).
 */
export function EditTabDialog({ versionUrl, fixUrl, limit, onClose }: { versionUrl: string; fixUrl: string; limit: FixLimit; onClose: () => void }) {
  return (
    <Modal title="Make it your own" class="edit-tab-dialog" onClose={onClose}>
      <p>Not everyone plays it the same way. Make the chords simpler or richer, or rearrange the verses, and it’s listed as its own version.</p>
      <a class="button primary" href={versionUrl}>
        New version
      </a>
      <a class="edit-tab-fix" href={fixUrl}>
        <strong>Fix this tab for everyone</strong>
        <span>{FIX_LIMIT_TEXT[limit]}</span>
      </a>
    </Modal>
  );
}
