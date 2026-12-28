import { clearPlayHistory } from '../../store/playHistory';
import { updatePreferences } from '../../store/settings';
import { askToConfirm } from './ConfirmDialog';

/** Clears the play history once the user confirms it */
export async function confirmClearHistory(): Promise<void> {
  const sure = await askToConfirm({
    title: 'Clear play history?',
    text: "The list of songs you've opened and played will be deleted. Your playlists and favorites aren't affected.",
    action: 'Clear play history',
    cancel: 'Keep history',
    danger: true,
  });
  if (sure) clearPlayHistory();
}

/** Remembers which tabs are opened and played from now on, or stops, which asks whether to forget the ones so far */
export function setKeepPlayHistory(keep: boolean): void {
  updatePreferences({ keepPlayHistory: keep });
  if (!keep) void confirmClearHistory();
}
