/** Whether the browser has a switch control of its own (Safari), which on iPhones also gives a tap to the finger */
const native = typeof HTMLInputElement !== 'undefined' && 'switch' in HTMLInputElement.prototype;

/** An on and off switch, for the end of a labeled row. */
export function Switch({ checked, disabled = false, onChange }: { checked: boolean; disabled?: boolean; onChange: (on: boolean) => void }) {
  // Preact's types don't know the attribute; the stylesheet draws the switch without it
  const own = native ? { switch: true } : {};
  return <input type="checkbox" role="switch" {...own} checked={checked} disabled={disabled} onChange={(e) => onChange(e.currentTarget.checked)} />;
}
