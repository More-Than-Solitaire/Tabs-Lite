import type { ComponentChildren, JSX } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { chipColors, TAG_PALETTE } from '../../model/tagColors';
import type { SongTag } from '../../model/tags';
import { useTagsByTab } from '../../store/tags';

/** The style of a chip for a tag with the color `color`, for a class that has `.tag-colors` in the stylesheet, which picks the light or dark ones */
export function tagStyle(color: string): JSX.CSSProperties {
  const light = chipColors(color, false);
  const dark = chipColors(color, true);
  return { '--tag-light-bg': light.background, '--tag-light-fg': light.text, '--tag-dark-bg': dark.background, '--tag-dark-fg': dark.text } as JSX.CSSProperties;
}

/** A small chip that only shows a tag */
export function TagLabel({ color, children }: { color: string; children: ComponentChildren }) {
  return (
    <span class="tag-label tag-colors" style={tagStyle(color)} dir="auto">
      {children}
    </span>
  );
}

/** The user's tags on a song, on a line of its row; nothing if there are none */
export function SongTags({ tags }: { tags: readonly SongTag[] | undefined }) {
  if (!tags?.length) return null;
  return (
    <span class="song-tags">
      <span class="visually-hidden">Tags: </span>
      {tags.map((tag, i) => (
        <TagLabel key={tag.id} color={tag.color}>
          {tag.name}
          {i < tags.length - 1 && <span class="visually-hidden">, </span>}
        </TagLabel>
      ))}
    </span>
  );
}

/** The user's tags on the tab, which open to change them; nothing if it has none */
export function TabTags({ tabId, onClick }: { tabId: string; onClick: () => void }) {
  const tags = useTagsByTab().get(tabId);
  if (!tags) return null;
  return (
    <button type="button" class="tab-tags" aria-haspopup="dialog" title="Change tags" onClick={onClick}>
      <SongTags tags={tags} />
    </button>
  );
}

/** A tag's chip to pick. The room for its check mark, a dash while only `some` of the songs have the tag, is always there, so the chips around it don't move. */
export function TagCheckChip({ name, color, checked, some = false, onChange }: { name: string; color: string; checked: boolean; some?: boolean; onChange: (checked: boolean) => void }) {
  const box = useRef<HTMLInputElement>(null);
  // there's no attribute for it
  useEffect(() => void (box.current && (box.current.indeterminate = some)), [some]);
  return (
    <label class="tag-check tag-colors" style={tagStyle(color)}>
      <input ref={box} type="checkbox" class="visually-hidden" checked={checked} onChange={(e) => onChange(e.currentTarget.checked)} />
      <span class="tag-mark" aria-hidden="true" />
      <span dir="auto">{name}</span>
    </label>
  );
}

/** The colors to choose from for a tag, with a check mark on `color`; one that isn't among them comes first */
export function TagColorPicker({ color, onPick }: { color: string; onPick: (color: string) => void }) {
  const palette = TAG_PALETTE.some((c) => c.hex === color) ? TAG_PALETTE : [{ name: 'Other color', hex: color }, ...TAG_PALETTE];
  return (
    <div class="tag-palette" role="radiogroup" aria-label="Color">
      {palette.map(({ name, hex }) => (
        <label key={hex} class="tag-swatch tag-colors" style={{ ...tagStyle(hex), '--swatch': hex } as JSX.CSSProperties} title={name}>
          <input type="radio" name="tag-color" class="visually-hidden" aria-label={name} checked={hex === color} onChange={() => onPick(hex)} />
          <span class="tag-mark" aria-hidden="true" />
        </label>
      ))}
    </div>
  );
}
