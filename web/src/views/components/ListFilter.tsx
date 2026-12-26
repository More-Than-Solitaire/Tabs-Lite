/** How many rows a list has before it can be filtered: fewer are found at a glance */
export const FILTER_FROM = 10;

/** A field that filters the list under it as it's typed in. `label` says what it finds. */
export function ListFilter({ label, value, onChange }: { label: string; value: string; onChange: (value: string) => void }) {
  return (
    <input
      type="search"
      class="list-filter"
      value={value}
      placeholder={label}
      aria-label={label}
      dir="auto"
      autoComplete="off"
      autoCorrect="off"
      enterKeyHint="done"
      onInput={(e) => onChange(e.currentTarget.value)}
      // there's nothing to submit: the keyboard goes away, to show the list
      onKeyDown={(e) => e.key === 'Enter' && e.currentTarget.blur()}
    />
  );
}
