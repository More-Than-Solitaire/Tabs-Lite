import { useEffect, useRef } from 'preact/hooks';

/** A row of a checklist: a checkbox, dashed while only `some` of the songs have it */
export function CheckRow({
  label,
  detail,
  checked,
  some = false,
  disabled = false,
  onChange,
}: {
  label: string;
  detail?: string;
  checked: boolean;
  some?: boolean;
  disabled?: boolean;
  onChange: (checked: boolean) => void;
}) {
  const box = useRef<HTMLInputElement>(null);
  // there's no attribute for it
  useEffect(() => void (box.current && (box.current.indeterminate = some)), [some]);
  return (
    <label class="check-row">
      <input ref={box} type="checkbox" checked={checked} disabled={disabled} onChange={(e) => onChange(e.currentTarget.checked)} />
      <span>
        {label}
        {detail && <small>{detail}</small>}
      </span>
    </label>
  );
}
