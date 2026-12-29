import { useState } from 'preact/hooks';
import { kindType, NO_TUNING, tuningFits, tuningsForType, type NewTabKind } from '../../model/newTab';
import { Modal } from './Modal';
import { TablatureInstrumentPicker } from './TablatureInstrumentPicker';

/** Asks which instrument and tuning a staff of tablature is for, and whether the rest of the tab is too (the app's `StaffTuningSheet`) */
export function StaffTuningDialog({
  tabKind,
  type,
  tuning,
  otherStavesHaveNotes,
  onChange,
  onClose,
}: {
  /** What a new tab is; null for a fix or an edit, which can only change the tuning */
  tabKind: NewTabKind | null;
  /** The tab's type now */
  type: string;
  /** The tab's tuning now, or empty */
  tuning: string;
  /** Whether changing the whole tab renames the strings under other notes */
  otherStavesHaveNotes: boolean;
  /** `kind` is null if only the tuning can change */
  onChange: (kind: NewTabKind | null, tuning: string, wholeTab: boolean) => void;
  onClose: () => void;
}) {
  // tablature in a chords tab is for guitar
  const [kind, setKind] = useState<NewTabKind | null>(tabKind === 'chords' ? 'guitarTabs' : tabKind);
  const [chosen, setChosen] = useState(tuning);
  const newType = kind ? kindType(kind) : type;
  const fits = tuningFits(newType, chosen);
  return (
    <Modal title={kind ? 'Change instrument or tuning' : 'Change tuning'} onClose={onClose}>
      <p class="hint">Renames the strings and keeps the frets as written. Strings the new instrument doesn’t have are removed, with their notes.</p>
      <TablatureInstrumentPicker
        kind={kind}
        type={newType}
        tuning={chosen}
        onKind={(next) => {
          setKind(next);
          if (!tuningFits(kindType(next), chosen)) setChosen(tuningsForType(kindType(next))[0]?.value ?? NO_TUNING);
        }}
        onTuning={setChosen}
      />
      {otherStavesHaveNotes && <p class="notice">Other tablature in this tab already has notes. Changing the whole tab renames its strings too, but doesn’t move its notes.</p>}
      <div class="actions">
        <button type="button" disabled={!fits} onClick={() => onChange(kind, chosen, false)}>
          Only this tablature
        </button>
        <button type="button" class="primary" disabled={!fits} onClick={() => onChange(kind, chosen, true)}>
          Change the whole tab
        </button>
      </div>
    </Modal>
  );
}
