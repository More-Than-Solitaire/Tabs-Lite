import { useState } from 'preact/hooks';
import { pastedLinkPath } from '../../model/pastedLink';
import { navigate } from '../../router';
import { isIosApp } from '../../store/install';
import { ActionRow } from './ActionRow';
import { Modal } from './Modal';

/** Opens a pasted link to a tab or playlist. Only in the installed iOS app: iOS opens every link in the browser instead. */
export function OpenLink() {
  const [open, setOpen] = useState(false);
  if (!isIosApp()) return null;
  return (
    <div class="action-list">
      <ActionRow icon="link" detail="Paste a link to a tab or playlist someone shared with you" onClick={() => setOpen(true)}>
        <strong>Open a link</strong>
      </ActionRow>
      {open && <OpenLinkDialog onClose={() => setOpen(false)} />}
    </div>
  );
}

function OpenLinkDialog({ onClose }: { onClose: () => void }) {
  const [text, setText] = useState('');
  const [failed, setFailed] = useState(false);

  /** Goes to the link in `value`, and returns whether it has one */
  const go = (value: string): boolean => {
    const path = pastedLinkPath(value, location.origin);
    if (!path) return false;
    navigate(path);
    onClose();
    return true;
  };

  return (
    <Modal title="Open a link" onClose={onClose}>
      <form
        class="stack"
        onSubmit={(e) => {
          e.preventDefault();
          setFailed(!go(text));
        }}
      >
        <label>
          Link to a tab or playlist
          <input
            // not `url`, which would refuse a message with the link in it
            type="text"
            inputMode="url"
            value={text}
            placeholder="https://tabslite.com/…"
            autoCapitalize="off"
            autoComplete="off"
            spellcheck={false}
            required
            autoFocus
            aria-invalid={failed}
            onInput={(e) => {
              setText(e.currentTarget.value);
              setFailed(false);
            }}
            onPaste={(e) => {
              if (go(e.clipboardData?.getData('text') ?? '')) e.preventDefault();
            }}
          />
        </label>
        {failed && (
          <p class="status error" role="alert">
            That isn't a link to a tab or playlist on Tabs Lite.
          </p>
        )}
        <div class="actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary">
            Open
          </button>
        </div>
      </form>
    </Modal>
  );
}
