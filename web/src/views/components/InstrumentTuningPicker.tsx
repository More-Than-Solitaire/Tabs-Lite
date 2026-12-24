/** An instrument or tuning to pick; `value` is what picking it gives */
export interface PickerOption<T extends string = string> {
  value: T;
  label: string;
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
}: {
  instruments: PickerOption<I>[];
  instrument: I;
  onInstrument: (instrument: I) => void;
  tunings: PickerOption[];
  /** Empty if none is picked, or there's none */
  tuning: string;
  onTuning: (tuning: string) => void;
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
          {instruments.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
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
          {!tunings.some((option) => option.value === tuning) && (
            <option value={tuning} disabled>
              Set tuning
            </option>
          )}
          {tunings.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
      )}
    </>
  );
}
