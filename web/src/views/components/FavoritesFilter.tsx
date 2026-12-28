import { useEffect, useRef, useState } from 'preact/hooks';
import { TUNINGS } from '../../model/chordInstruments';
import type { Playlist } from '../../model/playlists';
import { FILTER_GROUPS, groupOf, nameOf, NO_FILTER, toggleValue, type FilteredSongs, type FilterGroup, type FilterValue, type SongFilter } from '../../model/songFilter';
import type { SongTag } from '../../model/tags';
import { countMetric } from '../../sentry';
import { playlistUrl, searchUrl } from '../routes';
import { FilterRow, useTextButtons } from './FilterRow';
import { Icon } from './Icon';
import { tagStyle } from './TagChips';
import { ManageTagsDialog } from './TagsDialog';
import { useKeyboardInset } from './useKeyboardInset';

const GROUP_NAMES: Record<FilterGroup, string> = { tags: 'Tags', playlists: 'Playlists', kind: 'Kind', difficulty: 'Difficulty', capo: 'Capo', tuning: 'Tuning' };

/** What `value` is called; `playlists` and `tags` have the names of the user's */
function labelOf(value: FilterValue, playlists: readonly Playlist[], tags: readonly SongTag[]): string {
  const name = nameOf(value);
  switch (groupOf(value)) {
    case 'tags':
      return tags.find((t) => t.id === name)?.name ?? '';
    case 'playlists':
      return playlists.find((p) => p.id === name)?.title || 'Untitled playlist';
    case 'difficulty':
      return name[0].toUpperCase() + name.slice(1);
    case 'capo':
      return name === '0' ? 'No capo' : `Capo ${name}`;
    case 'tuning':
      return (
        Object.values(TUNINGS)
          .flat()
          .find((t) => t.notes === name)?.name ?? name
      );
    default:
      return name;
  }
}

/** Finding songs in Favorites: a field in place of the page's buttons, what's picked, and the row to pick from. */
export function FavoritesFilter({
  filter,
  onChange,
  onClose,
  result,
  total,
  playlists,
  tags,
}: {
  filter: SongFilter;
  onChange: (filter: SongFilter) => void;
  onClose: () => void;
  result: FilteredSongs<unknown>;
  /** How many favorites there are */
  total: number;
  playlists: readonly Playlist[];
  tags: readonly SongTag[];
}) {
  const label = (value: FilterValue) => labelOf(value, playlists, tags);
  /** The color of the tag `value` is, if it's one */
  const colorOf = (value: FilterValue) => (groupOf(value) === 'tags' ? tags.find((t) => t.id === nameOf(value))?.color : undefined);
  const [managingTags, setManagingTags] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const field = useRef<HTMLInputElement>(null);
  useKeyboardInset(root);
  // not when coming back to the page, where the keyboard would cover the list
  const isNew = useRef(!filter.text && !filter.picked.length);
  useEffect(() => void (isNew.current && field.current?.focus()), []);
  const onTextButton = useTextButtons(field, 'favorites', (text) => onChange({ ...filter, text }));

  const toggle = (value: FilterValue) => {
    if (!filter.picked.includes(value)) countMetric('song_filter.picked', { page: 'favorites', group: groupOf(value) });
    onChange(toggleValue(filter, value));
  };
  const groups = FILTER_GROUPS.flatMap((group) => {
    const options = result.options[group];
    if (!options) return [];
    const values = options.map(({ value, count, picked }) => ({ key: value, label: `${label(value)} (${count})`, picked, onClick: () => toggle(value), color: colorOf(value) }));
    const action = group === 'tags' ? { label: 'Manage tags', onClick: () => setManagingTags(true) } : undefined;
    return [{ label: GROUP_NAMES[group], values, action }];
  });
  const filtering = filter.text.trim() !== '' || filter.picked.length > 0;

  return (
    <div
      ref={root}
      class="favorites-filter"
      onKeyDown={(e) => {
        if (e.key !== 'Escape' || e.defaultPrevented) return;
        e.preventDefault();
        onClose();
      }}
    >
      <div class="filter-field">
        <input
          ref={field}
          type="search"
          class="list-filter"
          value={filter.text}
          placeholder="Find in Favorites"
          aria-label="Find in Favorites"
          dir="auto"
          autoComplete="off"
          autoCorrect="off"
          autoCapitalize="off"
          enterKeyHint="done"
          onInput={(e) => onChange({ ...filter, text: e.currentTarget.value })}
          // there's nothing to submit: the keyboard goes away, to show the list
          onKeyDown={(e) => e.key === 'Enter' && e.currentTarget.blur()}
        />
        <button type="button" class="icon-button" aria-label="Close the filter" title="Close the filter" onClick={onClose}>
          <Icon name="close" />
        </button>
      </div>
      <FilterRow groups={groups} onTextButton={onTextButton} />
      {filtering && (
        <div class="filter-picked">
          {filter.picked.map((value) => {
            const color = colorOf(value);
            return (
              <button
                key={value}
                type="button"
                class={color ? 'filter-chip tag-colors' : 'filter-chip'}
                style={color ? tagStyle(color) : undefined}
                aria-label={`Remove filter: ${label(value)}`}
                onClick={() => toggle(value)}
              >
                {label(value)} <span aria-hidden="true">✕</span>
              </button>
            );
          })}
          <span aria-live="polite">
            {result.items.length} of {total} {total === 1 ? 'favorite' : 'favorites'}
          </span>
          <button type="button" class="link-button" onClick={() => onChange(NO_FILTER)}>
            Clear
          </button>
        </div>
      )}
      {managingTags && <ManageTagsDialog onClose={() => setManagingTags(false)} />}
    </div>
  );
}

/** With Favorites filtered by one tag or playlist: how many of its songs aren't favorites, so aren't listed, and a link to all of them. */
export function MoreSongs({ filter, playlists, tags, favorites }: { filter: SongFilter; playlists: readonly Playlist[]; tags: readonly SongTag[]; favorites: Playlist }) {
  const picked = filter.picked.filter((v) => groupOf(v) === 'tags' || groupOf(v) === 'playlists');
  if (picked.length !== 1) return null;
  const isTag = groupOf(picked[0]) === 'tags';
  const from = (isTag ? tags : playlists).find((s) => s.id === nameOf(picked[0]));
  if (!from) return null;
  const known = new Set(favorites.entries.map((e) => e.tabId));
  const more = new Set(from.entries.map((e) => e.tabId).filter((id) => !known.has(id))).size;
  if (!more) return null;
  const where = `${isTag ? 'with' : 'in'} ${labelOf(picked[0], playlists, tags)}`;
  return (
    <p class="status">
      {more === 1 ? `1 more song ${where} isn't a favorite.` : `${more} more songs ${where} aren't favorites.`}{' '}
      <a href={isTag ? searchUrl('', [], [from.id]) : playlistUrl(from.id)}>{isTag ? 'Show all' : 'Open playlist'}</a>
    </p>
  );
}
