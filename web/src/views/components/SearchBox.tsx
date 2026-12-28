import { useEffect, useId, useMemo, useRef, useState } from 'preact/hooks';
import { fetchSuggestions } from '../../data/search';
import { highlightMatch, stillMatching } from '../../model/search';
import { suggestSaved, type SavedSuggestion } from '../../model/savedSearch';
import { parseSearchText, withoutSyntax } from '../../model/searchText';
import { RECENTS, type Recent } from '../../model/playHistory';
import { isLocal, tabsWithTags, usualKinds, withFilters, withKnownTags, type SearchDefinition } from '../../model/searchDefinition';
import { DEFAULT_KINDS, SEARCH_KINDS, toggleKind, type SearchKind } from '../../model/songSearch';
import { byName } from '../../model/tags';
import type { Tab } from '../../model/tab';
import { PHONE_QUERIES } from '../../model/tabLayout';
import { navigate, useBackToClose } from '../../router';
import { countMetric } from '../../sentry';
import { getLibrary } from '../../store/library';
import { useTags } from '../../store/tags';
import { findSavedTabs } from '../../store/offline';
import { clearRecentSearches, forgetSearch, getRecentSearches, rememberSearch } from '../../store/recentSearches';
import { usePlayHistory } from '../../store/playHistory';
import { RECENT_LABELS } from '../text';
import { playlistTabUrl, searchUrl, tabUrl } from '../routes';
import { FilterRow, useTextButtons, type FilterRowGroup } from './FilterRow';
import { Icon as NamedIcon } from './Icon';
import { ManageTagsDialog } from './TagsDialog';
import { useKeyboardInset } from './useKeyboardInset';

const SEARCH_ICON =
  'M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z';
const HISTORY_ICON =
  'M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42A8.954 8.954 0 0 0 13 21a9 9 0 0 0 0-18zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z';
const FILL_ICON = 'M5 15h2V8.41L18.59 20 20 18.59 8.41 7H15V5H5z';
const BACK_ICON = 'M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z';
const REMOVE_ICON =
  'M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z';

/** Where an open search covers the whole screen, as in style.css */
const FULL_SCREEN = PHONE_QUERIES.bar;

function Icon({ path, class: className }: { path: string; class?: string }) {
  return (
    <svg class={className} viewBox="0 0 24 24" aria-hidden="true">
      <path d={path} />
    </svg>
  );
}

/** An entry of the list under the field: a search to run, or a saved song to open */
type Item = { search: string } | { saved: SavedSuggestion };

/** What the field shows while `item` is highlighted */
const textOf = (item: Item) => ('saved' in item ? item.saved.tab.songName : item.search);

/**
 * Search field with a suggestions dropdown: recent searches while it's empty; while typing, songs saved on this device,
 * which open straight away, and song and artist names from Tabs Lite's search. Picking a name or submitting opens the
 * search page, filtered by `kinds` (chords if none) unless others are picked in the row of buttons that opens with the field. With tags picked,
 * `tagIds` at first, it only finds the user's own songs with all of them, and needs nothing typed.
 */
export function SearchBox({
  initial = '',
  autoFocus = false,
  large = false,
  kinds = [],
  recent: initialRecent = null,
  tagIds = [],
  onSearch,
}: {
  initial?: string;
  autoFocus?: boolean;
  large?: boolean;
  kinds?: readonly SearchKind[];
  /** Which songs of the play history it finds; null for any song */
  recent?: Recent | null;
  /** The IDs of the tags it finds songs by */
  tagIds?: readonly string[];
  /** Shows a search in place of opening the search page */
  onSearch?: (definition: SearchDefinition) => void;
}) {
  /** What the field shows, which follows the highlighted entry while arrowing through the list */
  const [text, setText] = useState(initial);
  /** What was actually typed: suggestions are fetched and highlighted for this, and Esc goes back to it */
  const [typed, setTyped] = useState(initial);
  /** The names suggested last, and what was typed to get them */
  const [suggestions, setSuggestions] = useState<{ query: string; names: string[] }>({ query: '', names: [] });
  /** The tabs saved on this device, read each time the list opens */
  const [savedTabs, setSavedTabs] = useState<Tab[]>([]);
  const [recent, setRecent] = useState<string[]>([]);
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(-1);
  /** The kinds of tab to search for */
  const [chosen, setChosen] = useState<readonly SearchKind[]>(kinds.length ? kinds : DEFAULT_KINDS);
  const [recentSongs, setRecentSongs] = useState(initialRecent);
  const history = usePlayHistory();
  const tags = byName(useTags());
  /** The IDs of the tags to find songs by */
  const [chosenTags, setChosenTags] = useState<readonly string[]>(tagIds);
  const [managingTags, setManagingTags] = useState(false);
  /** Whether it only finds the user's own songs, so names from everyone's aren't suggested */
  const local = isLocal({ recent: recentSongs, tags: chosenTags });
  const form = useRef<HTMLFormElement>(null);
  const input = useRef<HTMLInputElement>(null);
  useKeyboardInset(form);
  // The home page focuses the field on load; the list waits until the user does something.
  /** The words typed, which songs and searches are suggested for */
  const plain = withoutSyntax(typed);
  const skipFocus = useRef(autoFocus);
  const id = useId();
  const listId = `${id}-list`;

  useEffect(() => {
    setText(initial);
    setTyped(initial);
  }, [initial]);
  useEffect(() => setChosen(kinds.length ? kinds : DEFAULT_KINDS), [kinds.join()]);
  useEffect(() => setRecentSongs(initialRecent), [initialRecent]);
  useEffect(() => setChosenTags(tagIds), [tagIds.join()]);

  useEffect(() => {
    // each lookup is a request to our search backend, so none for a closed list (a results page's own query)
    if (!open || local) return;
    let cancelled = false;
    const timer = setTimeout(async () => {
      const result = await fetchSuggestions(plain);
      if (!cancelled) setSuggestions({ query: plain, names: result });
    }, 200);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [plain, open, local]);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    void findSavedTabs(() => true).then((tabs) => !cancelled && setSavedTabs(tabs));
    return () => {
      cancelled = true;
    };
  }, [open]);

  const showingRecent = !plain.trim();
  const saved = useMemo(() => {
    const times = recentSongs && new Set(history.filter((p) => recentSongs === 'opened' || p.playedAt !== null).map((p) => p.tabId));
    const tagged = tabsWithTags(tags, chosenTags);
    return suggestSaved(savedTabs.filter((tab) => (!times || times.has(tab.id)) && (!tagged || tagged.has(tab.id))), plain, getLibrary());
  }, [savedTabs, plain, recentSongs, history, chosenTags]);
  // the last names would otherwise stay until the new ones arrive, whether or not they still match
  const names = local ? [] : showingRecent ? recent : suggestions.query === plain ? suggestions.names : stillMatching(suggestions.names, plain);
  const items: Item[] = [...saved.map((s) => ({ saved: s })), ...names.map((search) => ({ search }))];
  const expanded = open && items.length > 0;

  const show = () => {
    setRecent(getRecentSearches());
    setOpen(true);
  };

  const close = () => {
    setOpen(false);
    setActive(-1);
  };

  /** Closes the list and undoes the edit, so the field matches the page again */
  const cancel = () => {
    setText(initial);
    setTyped(initial);
    setChosen(kinds.length ? kinds : DEFAULT_KINDS);
    setRecentSongs(initialRecent);
    setChosenTags(tagIds);
    close();
    input.current?.blur();
  };
  useBackToClose(open && matchMedia(FULL_SCREEN).matches, cancel);

  const type = (value: string) => {
    setText(value);
    setTyped(value);
    setActive(-1);
    if (!open) show();
  };

  const submit = (query: string) => {
    // nothing to search for: blank, or only syntax such as "artist:"
    const definition = withKnownTags({ query, kinds: chosen, recent: recentSongs, tags: chosenTags }, tags);
    if (!parseSearchText(query).length && !isLocal(definition)) return;
    countMetric('search.submitted', { via: query === typed ? 'typed' : 'suggestion' });
    setText(query);
    setTyped(query);
    if (query.trim()) rememberSearch(query);
    close();
    input.current?.blur();
    if (onSearch) return onSearch(definition);
    const url = searchUrl(definition);
    // searching for the same thing again mustn't add a page for Back to go through
    navigate(url, url === location.pathname + location.search);
  };

  const openSaved = ({ tab, place, inFavorites, inPlaylist }: SavedSuggestion) => {
    countMetric('search.tab_suggestion.opened', { in_favorites: inFavorites, in_playlist: inPlaylist });
    cancel();
    navigate(place ? playlistTabUrl(tab.id, place) : tabUrl(tab.id));
  };

  const pick = (item: Item) => ('saved' in item ? openSaved(item.saved) : submit(item.search));

  const onTextButton = useTextButtons(input, 'search', type);
  const kindValues = SEARCH_KINDS.map((kind) => ({
    key: kind,
    label: kind,
    picked: chosen.includes(kind),
    onClick: () => {
      if (!chosen.includes(kind)) countMetric('song_filter.picked', { page: 'search', group: 'kind' });
      setChosen(toggleKind(chosen, kind));
    },
  }));

  /** Changes which of the user's own songs it finds, and the kinds with it */
  const filter = (filters: Partial<Pick<SearchDefinition, 'recent' | 'tags'>>) => {
    const next = withFilters({ query: typed, kinds: chosen, recent: recentSongs, tags: chosenTags }, filters);
    setChosen(next.kinds);
    setRecentSongs(next.recent);
    setChosenTags(next.tags);
  };
  const recentValues = RECENTS.map((value) => ({
    key: value,
    label: RECENT_LABELS[value],
    picked: recentSongs === value,
    onClick: () => {
      if (value !== recentSongs) countMetric('song_filter.picked', { page: 'search', group: 'recent' });
      filter({ recent: value === recentSongs ? null : value });
    },
  }));
  const tagValues = tags.map((tag) => ({
    key: tag.id,
    label: tag.name,
    color: tag.color,
    picked: chosenTags.includes(tag.id),
    onClick: () => {
      if (!chosenTags.includes(tag.id)) countMetric('song_filter.picked', { page: 'search', group: 'tags' });
      filter({ tags: chosenTags.includes(tag.id) ? chosenTags.filter((id) => id !== tag.id) : [...chosenTags, tag.id] });
    },
  }));
  const groups: FilterRowGroup[] = [
    ...(tags.length ? [{ label: 'Tags', values: tagValues, action: { label: 'Manage tags', onClick: () => setManagingTags(true) } }] : []),
    // some kind is always picked, so it's only marked when it isn't the usual one
    { label: 'Kind', values: kindValues, active: chosen.join() !== usualKinds({ recent: recentSongs, tags: chosenTags }).join() },
    ...(history.length || recentSongs ? [{ label: 'Recent', values: recentValues }] : []),
  ];

  const highlight = (index: number) => {
    setActive(index);
    setText(index < 0 ? typed : textOf(items[index]));
  };

  const onKeyDown = (e: KeyboardEvent) => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      if (!expanded) {
        show();
        return;
      }
      const step = e.key === 'ArrowDown' ? 1 : -1;
      // -1 is the typed text, between the last and the first entry
      const next = ((active + 1 + step + items.length + 1) % (items.length + 1)) - 1;
      highlight(next);
    } else if (e.key === 'Escape' && expanded) {
      e.preventDefault();
      if (active >= 0) highlight(-1);
      else close();
    }
  };

  return (
    <form
      ref={form}
      // While open, phones show the search full screen, like Google's mobile search (see style.css)
      class={`search-box${large ? ' large' : ''}${open ? ' open' : ''}`}
      role="search"
      onSubmit={(e) => {
        e.preventDefault();
        const highlighted = expanded ? items[active] : undefined;
        if (highlighted) pick(highlighted);
        else submit(text);
      }}
      onFocusOut={(e) => {
        if (!e.currentTarget.contains(e.relatedTarget as Node | null)) close();
      }}
    >
      <button
        type="button"
        class="search-back icon-button"
        aria-label="Close search"
        title="Close search"
        onClick={cancel}
      >
        <Icon path={BACK_ICON} />
      </button>
      <div class={`search-field${open ? ' open' : ''}${expanded ? '' : ' bare'}`}>
        <Icon class="search-icon" path={SEARCH_ICON} />
        <input
          ref={input}
          type="search"
          name="q"
          data-search-field
          // typed right-to-left text (Hebrew, Arabic) lines up from the right
          dir="auto"
          value={text}
          placeholder="Search songs or artists"
          aria-label="Search songs or artists"
          autoComplete="off"
          // iOS would change names it doesn't know
          autoCorrect="off"
          autoFocus={autoFocus}
          role="combobox"
          // Preact's types want a datalist with role="combobox"; the list here is our own listbox
          list={undefined}
          aria-autocomplete="list"
          aria-expanded={expanded}
          aria-controls={listId}
          aria-activedescendant={expanded && active >= 0 ? `${id}-${active}` : undefined}
          onFocus={() => {
            if (skipFocus.current) skipFocus.current = false;
            else show();
          }}
          onClick={() => {
            if (!open) show();
          }}
          onInput={(e) => type(e.currentTarget.value)}
          onKeyDown={onKeyDown}
        />
        {open && (
          <div class="search-suggestions">
            <FilterRow groups={groups} onTextButton={onTextButton} />
            {showingRecent && !local && recent.length > 0 && (
              <div class="search-suggestions-header">
                <span>Recent</span>
                <button
                  type="button"
                  class="link-button"
                  tabIndex={-1}
                  onMouseDown={(e) => e.preventDefault()}
                  onClick={() => {
                    setRecent(clearRecentSearches());
                    setActive(-1);
                  }}
                >
                  Clear
                </button>
              </div>
            )}
            {expanded && (
              <ul id={listId} role="listbox" aria-label={showingRecent ? 'Recent searches' : 'Suggestions'}>
              {items.map((item, i) => (
                <li
                  key={'saved' in item ? `saved:${item.saved.tab.id}` : item.search}
                  id={`${id}-${i}`}
                  role="option"
                  aria-selected={i === active}
                  class={i === active ? 'active' : undefined}
                  // keep focus in the field so the list doesn't close before the click lands
                  onMouseDown={(e) => e.preventDefault()}
                  onClick={() => pick(item)}
                >
                  {'saved' in item ? (
                    <SavedSong suggestion={item.saved} />
                  ) : (
                    <>
                      <Icon class="suggestion-icon" path={showingRecent ? HISTORY_ICON : SEARCH_ICON} />
                      <span class="suggestion-text" dir="auto">
                        {showingRecent
                          ? item.search
                          : highlightMatch(item.search, plain).map((part, j) =>
                              part.match ? <span key={j}>{part.text}</span> : <strong key={j}>{part.text}</strong>,
                            )}
                      </span>
                      {showingRecent ? (
                        <button
                          type="button"
                          class="suggestion-action"
                          tabIndex={-1}
                          aria-label={`Remove ${item.search} from recent searches`}
                          title="Remove"
                          onClick={(e) => {
                            e.stopPropagation();
                            setRecent(forgetSearch(item.search));
                            setActive(-1);
                          }}
                        >
                          <Icon path={REMOVE_ICON} />
                        </button>
                      ) : (
                        <button
                          type="button"
                          class="suggestion-action"
                          tabIndex={-1}
                          aria-label={`Fill in ${item.search}`}
                          title="Fill in"
                          onClick={(e) => {
                            e.stopPropagation();
                            type(`${item.search} `);
                            input.current?.focus();
                          }}
                        >
                          <Icon path={FILL_ICON} />
                        </button>
                      )}
                    </>
                  )}
                </li>
              ))}
            </ul>
            )}
          </div>
        )}
      </div>
      <button type="submit" class={large ? 'primary' : undefined}>
        Search
      </button>
      {managingTags && <ManageTagsDialog onClose={() => setManagingTags(false)} />}
    </form>
  );
}

/** A saved song in the suggestions: its name over its artist, with an icon for where it's saved. */
function SavedSong({ suggestion: { tab, inFavorites, inPlaylist } }: { suggestion: SavedSuggestion }) {
  return (
    <>
      <span class="suggestion-saved">
        <NamedIcon name={inPlaylist ? 'playlist' : inFavorites ? 'heartFilled' : 'chords'} />
      </span>
      <span class="suggestion-song">
        <strong dir="auto">{tab.songName}</strong>
        <small dir="auto">{tab.artistName}</small>
        <span class="visually-hidden">, {inPlaylist ? 'in a playlist' : inFavorites ? 'in your favorites' : 'saved on this device'}. Opens the tab</span>
      </span>
    </>
  );
}
