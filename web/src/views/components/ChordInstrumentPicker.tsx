import { onProFeatureUsed } from '../../account/sponsorship';
import { navigate } from '../../router';
import {
  INSTRUMENTS,
  TUNINGS,
  instrumentInfo,
  isAvailable,
  isStringInstrument,
  tuningLabel,
  type ChordChoice,
  type ChordInstrument,
} from '../../model/chordInstruments';
import type { Preferences } from '../../store/settings';
import { InstrumentTuningPicker } from './InstrumentTuningPicker';
import { ProBadge } from './ProBadge';

interface Props {
  /** What's shown now, after the Pro fallback. */
  choice: ChordChoice;
  isPlus: boolean;
  /** Called with the preferences to save for a new choice. */
  onChange: (change: Partial<Preferences>) => void;
  chordTunings: Preferences['chordTunings'];
}

/**
 * Pick the instrument chord diagrams are shown for and, when it has more than one, the tuning. The
 * Pro ones are marked; picking one without Tabs Lite Pro opens the account page instead.
 */
export function ChordInstrumentPicker({ choice, isPlus, onChange, chordTunings }: Props) {
  const tunings = isStringInstrument(choice.instrument) ? TUNINGS[choice.instrument] : [];
  const needsPro = instrumentInfo(choice.instrument).pro || tunings.length > 1;

  const chooseInstrument = (instrument: ChordInstrument) => {
    if (!isAvailable(instrument, null, isPlus)) {
      navigate('/account');
      return;
    }
    onChange({ instrument });
    if (instrumentInfo(instrument).pro) void onProFeatureUsed();
  };

  const chooseTuning = (notes: string) => {
    const tuning = tunings.find((t) => t.notes === notes);
    if (!tuning || !isStringInstrument(choice.instrument)) return;
    if (!isAvailable(choice.instrument, tuning, isPlus)) {
      navigate('/account');
      return;
    }
    onChange({ instrument: choice.instrument, chordTunings: { ...chordTunings, [choice.instrument]: notes } });
    if (tuning.pro) void onProFeatureUsed();
  };

  return (
    <div class="chord-instrument-picker">
      <InstrumentTuningPicker
        instruments={INSTRUMENTS.map((i) => ({ value: i.id, label: i.pro && !isPlus ? `${i.label} (Pro)` : i.label }))}
        instrument={choice.instrument}
        onInstrument={chooseInstrument}
        tunings={tunings.map((t) => ({ value: t.notes, label: t.pro && !isPlus ? `${tuningLabel(t)} (Pro)` : tuningLabel(t) }))}
        tuning={choice.tuning?.notes ?? ''}
        onTuning={chooseTuning}
      />
      {needsPro && <ProBadge isPro={isPlus} />}
    </div>
  );
}
