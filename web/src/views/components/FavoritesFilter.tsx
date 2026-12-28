import { useEffect, useRef } from 'preact/hooks';
import { TUNINGS } from '../../model/chordInstruments';
import type { Playlist } from '../../model/playlists';
import { FILTER_GROUPS, groupOf, nameOf, NO_FILTER, toggleValue, type FilteredSongs, type FilterGroup, type FilterValue, type SongFilter } from '../../model/songFilter';
import { countMetric } from '../../sentry';
import { FilterRow, useTextButtons } from './FilterRow';
import { Icon } from './Icon';
import { useKeyboardInset } from './useKeyboardInset';

const GROUP_NAMES: Record<FilterGroup, string> = { playlists: 'Playlists', kind: 'Kind', difficulty: 'Difficulty', capo: 'Capo', tuning: 'Tuning' };

/** What `value` is called; `playlists` have the names of the user's */
function labelOf(value: FilterValue, playlists: readonly Playlist[]): string {
  const name = nameOf(value);
  switch (groupOf(value)) {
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
}: {
  filter: SongFilter;
  onChange: (filter: SongFilter) => void;
  onClose: () => void;
  result: FilteredSongs<unknown>;
  /** How many favorites there are */
  total: number;
  playlists: readonly Playlist[];
}) {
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
    const values = options.map(({ value, count, picked }) => ({ key: value, label: `${labelOf(value, playlists)} (${count})`, picked, onClick: () => toggle(value) }));
    return [{ label: GROUP_NAMES[group], values }];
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
          {filter.picked.map((value) => (
            <button key={value} type="button" class="filter-chip" aria-label={`Remove filter: ${labelOf(value, playlists)}`} onClick={() => toggle(value)}>
              {labelOf(value, playlists)} <span aria-hidden="true">✕</span>
            </button>
          ))}
          <span aria-live="polite">
            {result.items.length} of {total} {total === 1 ? 'favorite' : 'favorites'}
          </span>
          <button type="button" class="link-button" onClick={() => onChange(NO_FILTER)}>
            Clear
          </button>
        </div>
      )}
    </div>
  );
}

/** With Favorites filtered by one playlist: how many of its songs aren't favorites, so aren't listed, and a link to it. */
export function MoreInPlaylist({ filter, playlists, favorites }: { filter: SongFilter; playlists: readonly Playlist[]; favorites: Playlist }) {
  const picked = filter.picked.filter((v) => groupOf(v) === 'playlists');
  const playlist = picked.length === 1 ? playlists.find((p) => p.id === nameOf(picked[0])) : undefined;
  if (!playlist) return null;
  const known = new Set(favorites.entries.map((e) => e.tabId));
  const more = new Set(playlist.entries.map((e) => e.tabId).filter((id) => !known.has(id))).size;
  if (!more) return null;
  const title = playlist.title || 'Untitled playlist';
  return (
    <p class="status">
      {more === 1 ? `1 more song in ${title} isn't a favorite.` : `${more} more songs in ${title} aren't favorites.`} <a href={`/playlist/${playlist.id}`}>Open playlist</a>
    </p>
  );
}
