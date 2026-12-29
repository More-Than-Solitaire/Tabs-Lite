import { DEFAULT_TAB_KIND, isTabsKind, NEW_TAB_KINDS, tuningsForType, type NewTabKind } from '../../model/newTab';
import { InstrumentTuningPicker } from './InstrumentTuningPicker';

/** Picks the instrument and tuning tablature is for, as chords' are picked (the app's `TablatureInstrumentPicker`) */
export function TablatureInstrumentPicker({
  kind,
  type,
  tuning,
  onKind,
  onTuning,
}: {
  /** Null if only the tuning can be picked */
  kind: NewTabKind | null;
  /** The type whose tunings to pick from */
  type: string;
  tuning: string;
  onKind: (kind: NewTabKind) => void;
  onTuning: (tuning: string) => void;
}) {
  return (
    <div class="chord-instrument-picker">
      <InstrumentTuningPicker
        instruments={kind ? NEW_TAB_KINDS.filter((k) => isTabsKind(k.value)).map((k) => ({ value: k.value, label: k.instrument })) : []}
        instrument={kind ?? DEFAULT_TAB_KIND}
        onInstrument={onKind}
        tunings={tuningsForType(type).map((t) => ({ value: t.value, label: t.label === t.value ? t.value : `${t.label} (${t.value})` }))}
        tuning={tuning}
        onTuning={onTuning}
      />
    </div>
  );
}
