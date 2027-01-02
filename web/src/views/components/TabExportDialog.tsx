import { useEffect, useState } from 'preact/hooks';
import type { ChordNotation } from '../../model/chord';
import type { SongDetails, TabFileFormat } from '../../model/tabFileExport';
import { failureOutcome, reportError } from '../../sentry';
import { exportFinished } from '../../usage';
import { ActionRow } from './ActionRow';
import type { IconName } from './Icon';
import { Modal } from './Modal';
import { saveFile } from './saveFile';
import { showSnackbar } from './Snackbar';

/** The formats, with the app's words for them */
const CHOICES: { format: TabFileFormat; icon: IconName; title: string; detail: string }[] = [
  { format: 'pdf', icon: 'pdf', title: 'Export to PDF', detail: 'For printing or sharing. Chords as you see them, transposed.' },
  { format: 'chordpro', icon: 'document', title: 'Export to ChordPro', detail: 'A .cho file that many songbook apps can open.' },
  {
    format: 'ultimateguitar',
    icon: 'document',
    title: 'Export to Ultimate Guitar format',
    detail: 'A text file with chords marked up like [ch]Am[/ch], as Ultimate Guitar writes them.',
  },
  { format: 'plaintext', icon: 'document', title: 'Export to plain text', detail: 'A text file with the chords above the lyrics.' },
];

/** What writes the files, which the first dialog downloads */
const loadExporter = () => import('./exportTab');

/** Exports a tab to a file: `content` is the tab as it's shown, in app markup (the app's `TabExportDialog`). */
export function TabExportDialog({ tabId, content, song, notation, onClose }: { tabId: string; content: string; song: SongDetails; notation: ChordNotation; onClose: () => void }) {
  const [busy, setBusy] = useState(false);
  // ready before a format is picked: Safari only shows the share sheet soon after a tap
  useEffect(() => void loadExporter().catch(() => {}), []);

  const exportTo = async (format: TabFileFormat) => {
    setBusy(true);
    try {
      const { tabFile } = await loadExporter();
      const result = await saveFile(await tabFile(format, content, song, notation));
      exportFinished('tab', format, result === 'cancelled' ? 'cancelled' : 'success');
      if (result === 'downloaded') showSnackbar(format === 'pdf' ? 'Exported to PDF' : 'Exported');
    } catch (e) {
      reportError(e, 'tab.export', { tab_id: tabId, format });
      exportFinished('tab', format, failureOutcome(e));
      showSnackbar(format === 'pdf' ? "Couldn't export to PDF. Please try again." : "Couldn't export the tab. Please try again.");
    }
    onClose();
  };

  return (
    <Modal title="Export this tab" onClose={onClose}>
      <div class="action-list">
        {CHOICES.map(({ format, icon, title, detail }) => (
          <ActionRow key={format} icon={icon} detail={detail} disabled={busy} onClick={() => void exportTo(format)}>
            {title}
          </ActionRow>
        ))}
      </div>
    </Modal>
  );
}
