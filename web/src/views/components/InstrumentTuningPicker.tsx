import { ProMark } from './ProBadge';

/** An instrument or tuning to pick; `value` is what picking it gives */
export interface PickerOption<T extends string = string> {
  value: T;
  label: string;
  /** Whether it's marked as a Tabs Lite Pro one */
  pro?: boolean;
}

/**
 * Two menus to pick an instrument and a tuning, for chords (`ChordInstrumentPicker`) and for tablature being written.
 * Either is left out when there's only one to pick. A choice that isn't taken up goes back to what it was.
 */
export function InstrumentTuningPicker<I extends string>({
  instruments,
  instrument,
  onInstrument,
  tunings,
  tuning,
  onTuning,
  isPlus = true,
}: {
  instruments: PickerOption<I>[];
  instrument: I;
  onInstrument: (instrument: I) => void;
  tunings: PickerOption[];
  /** Empty if none is picked, or there's none */
  tuning: string;
  onTuning: (tuning: string) => void;
  /** Whether the user has Pro, which only matters if some options need it */
  isPlus?: boolean;
}) {
  return (
    <>
      {instruments.length > 1 && (
        <select
          aria-label="Instrument"
          value={instrument}
          onChange={(e) => {
            const picked = e.currentTarget.value as I;
            // until what's picked changes, so it doesn't show one that needs Pro
            e.currentTarget.value = instrument;
            onInstrument(picked);
          }}
        >
          <PickedOption />
          {instruments.map((option) => (
            <Option key={option.value} option={option} isPlus={isPlus} />
          ))}
        </select>
      )}
      {tunings.length > 1 && (
        <select
          aria-label="Tuning"
          value={tuning}
          onChange={(e) => {
            const picked = e.currentTarget.value;
            e.currentTarget.value = tuning;
            onTuning(picked);
          }}
        >
          <PickedOption />
          {!tunings.some((option) => option.value === tuning) && (
            <option value={tuning} disabled>
              Set tuning
            </option>
          )}
          {tunings.map((option) => (
            <Option key={option.value} option={option} isPlus={isPlus} />
          ))}
        </select>
      )}
    </>
  );
}

/** What the closed menu shows in browsers that can style it (`appearance: base-select`), where the stylesheet leaves out the Pro mark */
function PickedOption() {
  return (
    <button type="button">
      <selectedcontent />
    </button>
  );
}

/** One choice, with a Pro badge after a Pro one. Browsers that can't style a menu only show its text: "Drop D (Pro)". */
function Option({ option, isPlus }: { option: PickerOption; isPlus: boolean }) {
  return (
    <option value={option.value}>
      {option.label}
      {option.pro && (
        <span class="option-pro">
          <span class="option-text"> (</span>
          <ProMark isPro={isPlus} />
          <span class="option-text">)</span>
        </span>
      )}
    </option>
  );
}
