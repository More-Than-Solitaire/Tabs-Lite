import { SORT_NAMES, type SortBy } from '../../model/sortBy';
import { usePhone } from './usePhone';

/** The menu above a list of songs that says how it's sorted, and sorts it by another of `options` */
export function SortSelect<S extends SortBy>({ value, options, onChange }: { value: S; options: readonly S[]; onChange: (sortBy: S) => void }) {
  const phone = usePhone();
  return (
    <label class="inline">
      <span class={phone ? 'visually-hidden' : undefined}>Sort </span>
      <select value={value} onChange={(e) => onChange(e.currentTarget.value as S)}>
        {options.map((option) => (
          <option key={option} value={option}>
            {SORT_NAMES[option]}
          </option>
        ))}
      </select>
    </label>
  );
}
