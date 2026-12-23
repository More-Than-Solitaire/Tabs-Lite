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

  const chooseInstrument = (instrument: ChordInstrument, select: HTMLSelectElement) => {
    if (!isAvailable(instrument, null, isPlus)) {
      select.value = choice.instrument; // the change didn't happen
      navigate('/account');
      return;
    }
    onChange({ instrument });
    if (instrumentInfo(instrument).pro) void onProFeatureUsed();
  };

  const chooseTuning = (notes: string, select: HTMLSelectElement) => {
    const tuning = tunings.find((t) => t.notes === notes);
    if (!tuning || !isStringInstrument(choice.instrument)) return;
    if (!isAvailable(choice.instrument, tuning, isPlus)) {
      select.value = choice.tuning?.notes ?? '';
      navigate('/account');
      return;
    }
    onChange({ instrument: choice.instrument, chordTunings: { ...chordTunings, [choice.instrument]: notes } });
    if (tuning.pro) void onProFeatureUsed();
  };

  return (
    <div class="chord-instrument-picker">
      <select
        aria-label="Instrument"
        value={choice.instrument}
        onChange={(e) => chooseInstrument(e.currentTarget.value as ChordInstrument, e.currentTarget)}
      >
        {INSTRUMENTS.map((i) => (
          <option key={i.id} value={i.id}>
            {i.pro && !isPlus ? `${i.label} (Pro)` : i.label}
          </option>
        ))}
      </select>
      {tunings.length > 1 && (
        <select
          aria-label="Tuning"
          value={choice.tuning?.notes}
          onChange={(e) => chooseTuning(e.currentTarget.value, e.currentTarget)}
        >
          {tunings.map((t) => (
            <option key={t.notes} value={t.notes}>
              {t.pro && !isPlus ? `${tuningLabel(t)} (Pro)` : tuningLabel(t)}
            </option>
          ))}
        </select>
      )}
      {needsPro && <ProBadge isPro={isPlus} />}
    </div>
  );
}
