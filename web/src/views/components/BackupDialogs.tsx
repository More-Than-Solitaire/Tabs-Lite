import { useState } from 'preact/hooks';
import { inThisPlace } from '../text';
import { CheckRow } from './CheckRow';
import { exportLibrary } from './exportLibrary';
import { Modal } from './Modal';

/** Asks whether to include the settings in a backup, then saves it */
export function ExportBackupDialog({ onClose }: { onClose: () => void }) {
  return (
    <BackupDialog
      title="Export backup"
      message="Your favorites and playlists will be saved to a file."
      option="Include settings"
      optionDetail="Theme, chords, autoscroll, tuner, and each tab’s text size and speed"
      action="Export"
      onConfirm={(includeSettings) => void exportLibrary(includeSettings)}
      onClose={onClose}
    />
  );
}

/** Asks whether to restore the settings of the backup the user picked, which has some; closing it imports nothing */
export function ImportBackupDialog({ onImport, onClose }: { onImport: (restoreSettings: boolean) => void; onClose: () => void }) {
  return (
    <BackupDialog
      title="Import backup"
      message="This backup has settings as well as favorites and playlists."
      option="Restore settings"
      optionDetail={`Replaces the settings ${inThisPlace()}`}
      action="Import"
      onConfirm={onImport}
      onClose={onClose}
    />
  );
}

/** A dialog with one checkbox about the settings, ticked to start with, which `onConfirm` gets */
function BackupDialog({
  title,
  message,
  option,
  optionDetail,
  action,
  onConfirm,
  onClose,
}: {
  title: string;
  message: string;
  option: string;
  optionDetail: string;
  action: string;
  onConfirm: (withSettings: boolean) => void;
  onClose: () => void;
}) {
  const [withSettings, setWithSettings] = useState(true);
  return (
    <Modal title={title} onClose={onClose}>
      <p>{message}</p>
      <CheckRow label={option} detail={optionDetail} checked={withSettings} onChange={setWithSettings} />
      <div class="actions">
        <button type="button" onClick={onClose}>
          Cancel
        </button>
        <button
          type="button"
          class="primary"
          onClick={() => {
            // not after closing: the share sheet on iPhones only opens straight from a tap
            onConfirm(withSettings);
            onClose();
          }}
        >
          {action}
        </button>
      </div>
    </Modal>
  );
}
