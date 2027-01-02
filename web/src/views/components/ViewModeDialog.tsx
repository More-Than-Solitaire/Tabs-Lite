import { TAB_VIEW_MODES, type TabViewMode } from '../../model/tabViewMode';
import { Icon } from './Icon';
import { Modal } from './Modal';

/** Each view mode's name, what it shows, and why it can't be picked for a tab with nothing to show in it */
const MODES: Record<TabViewMode, { name: string; description: string; unavailable: string }> = {
  Default: { name: 'Chords and lyrics', description: 'The whole tab, with any tablature', unavailable: '' },
  LyricsOnly: { name: 'Lyrics only', description: 'Without chords and tablature, for singing', unavailable: 'This tab has no lyrics' },
  ChordMap: { name: 'Chord map', description: "Just each section's chords, for when you know the words", unavailable: 'This tab has no chords' },
};

/** What `mode` is called */
export const viewModeName = (mode: TabViewMode): string => MODES[mode].name;

/** Picks how much of the tab is shown; those not `available` have nothing of this tab to show, so can't be picked. */
export function ViewModeDialog({
  selected,
  available,
  onSelect,
  onClose,
}: {
  selected: TabViewMode;
  available: readonly TabViewMode[];
  onSelect: (mode: TabViewMode) => void;
  onClose: () => void;
}) {
  return (
    <Modal title="View mode" onClose={onClose}>
      <p class="status view-modes-hint">Used for every tab</p>
      <ul class="version-options">
        {TAB_VIEW_MODES.map((mode) => {
          const { name, description, unavailable } = MODES[mode];
          const canPick = available.includes(mode);
          return (
            <li key={mode}>
              <button type="button" class="version-option" aria-current={mode === selected ? 'true' : undefined} disabled={!canPick} onClick={() => onSelect(mode)}>
                <span class="version-text">
                  {name}
                  <small>{canPick ? description : unavailable}</small>
                </span>
                {mode === selected && (
                  <span class="version-mark">
                    <Icon name="check" />
                  </span>
                )}
              </button>
            </li>
          );
        })}
      </ul>
    </Modal>
  );
}
