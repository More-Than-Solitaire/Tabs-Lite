import { onProFeatureUsed } from '../../account/sponsorship';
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
import { offerPro } from './getPro';
import { InstrumentTuningPicker } from './InstrumentTuningPicker';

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
 * Pro ones are marked; picking one without Tabs Lite Pro says so and offers it instead.
 */
export function ChordInstrumentPicker({ choice, isPlus, onChange, chordTunings }: Props) {
  const tunings = isStringInstrument(choice.instrument) ? TUNINGS[choice.instrument] : [];

  const chooseInstrument = (instrument: ChordInstrument) => {
    if (!isAvailable(instrument, null, isPlus)) {
      void offerPro(`Chords for ${instrumentInfo(instrument).label.toLowerCase()} need Tabs Lite Pro.`, 'chord_instrument');
      return;
    }
    onChange({ instrument });
    if (instrumentInfo(instrument).pro) void onProFeatureUsed('chord_instrument');
  };

  const chooseTuning = (notes: string) => {
    const tuning = tunings.find((t) => t.notes === notes);
    if (!tuning || !isStringInstrument(choice.instrument)) return;
    if (!isAvailable(choice.instrument, tuning, isPlus)) {
      void offerPro('Alternate tunings need Tabs Lite Pro.', 'chord_tuning');
      return;
    }
    onChange({ instrument: choice.instrument, chordTunings: { ...chordTunings, [choice.instrument]: notes } });
    if (tuning.pro) void onProFeatureUsed('chord_tuning');
  };

  return (
    <div class="chord-instrument-picker">
      <InstrumentTuningPicker
        instruments={INSTRUMENTS.map((i) => ({ value: i.id, label: i.label, pro: i.pro }))}
        instrument={choice.instrument}
        onInstrument={chooseInstrument}
        tunings={tunings.map((t) => ({ value: t.notes, label: tuningLabel(t), pro: t.pro }))}
        tuning={choice.tuning?.notes ?? ''}
        onTuning={chooseTuning}
        isPlus={isPlus}
      />
    </div>
  );
}
