import { useEffect, useMemo, useState } from 'preact/hooks';
import type { Recent } from '../../model/playHistory';
import {
  describeSearch,
  MAX_SAVED_NAME_LENGTH,
  MAX_SAVED_SEARCHES,
  renameSearch,
  restoreSearch,
  saveSearch,
  searchHistory,
  searchName,
  type FoundSong,
  type SavedSearch,
  type SearchDefinition,
} from '../../model/searchDefinition';
import type { Tab } from '../../model/tab';
import type { SongTag } from '../../model/tags';
import { fullTypeOf } from '../../model/versions';
import { navigate, useEntryState } from '../../router';
import { countMetric } from '../../sentry';
import { useDismissed } from '../../store/flags';
import { findSavedTabs } from '../../store/offline';
import { forgetPlayed, usePlayHistory } from '../../store/playHistory';
import { getSavedSearches, updateSavedSearches } from '../../store/savedSearches';
import { usePreferences } from '../../store/settings';
import { getTags, useTags, useTagsByTab } from '../../store/tags';
import { savedSearchUrl, tabUrl } from '../routes';
import { inThisPlace } from '../text';
import { ActionRow } from './ActionRow';
import { askToConfirm } from './ConfirmDialog';
import { Icon } from './Icon';
import { LoadMore } from './LoadMore';
import { Modal } from './Modal';
import { SongTags } from './TagChips';
import { confirmClearHistory, setKeepPlayHistory } from './playHistoryDialogs';
import { showSnackbar } from './Snackbar';

/** How many songs show at first, and are added each time the end is reached */
const PAGE_SIZE = 20;

/** Asks what to call a search */
function NameDialog({ title, initial, action, onSave, onClose }: { title: string; initial: string; action: string; onSave: (name: string) => void; onClose: () => void }) {
  const [name, setName] = useState(initial.slice(0, MAX_SAVED_NAME_LENGTH));
  return (
    <Modal title={title} onClose={onClose}>
      <form
        class="stack"
        onSubmit={(e) => {
          e.preventDefault();
          if (!name.trim()) return;
          onClose();
          onSave(name);
        }}
      >
        <label>
          Name
          <input type="text" value={name} required maxLength={MAX_SAVED_NAME_LENGTH} autoFocus onInput={(e) => setName(e.currentTarget.value)} />
        </label>
        <div class="actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary">
            {action}
          </button>
        </div>
      </form>
    </Modal>
  );
}

/** Asks for a name to save `definition` under, then opens the saved search. */
export function SaveSearchDialog({ definition, onClose }: { definition: SearchDefinition; onClose: () => void }) {
  const save = (name: string) => {
    const saved = saveSearch(getSavedSearches(), name, definition);
    if (!saved) {
      showSnackbar(`You have ${MAX_SAVED_SEARCHES} saved searches, which is the most there can be. Delete one to save another.`);
      return;
    }
    updateSavedSearches(() => saved[0]);
    countMetric('saved_search.created', { text: definition.query.trim() !== '', tags: definition.tags.length > 0, recent: definition.recent ?? 'none' });
    navigate(savedSearchUrl(saved[1].id), true);
    showSnackbar('Search saved to Playlists');
  };
  return <NameDialog title="Save search" initial={describeSearch({ ...definition, kinds: [] }, getTags())} action="Save" onSave={save} onClose={onClose} />;
}

/** The name of a saved search and its menu. The first one ever opened here says what saved searches are. `recent` is what the page shows. */
export function SavedSearchHeader({ saved, recent }: { saved: SavedSearch; recent: Recent | null }) {
  const [dialog, setDialog] = useState<'menu' | 'rename' | 'about' | null>(null);
  const [explained, dismissExplanation] = useDismissed('tabslite:saved-searches-explained');
  const [{ keepPlayHistory }] = usePreferences();
  const close = () => setDialog(null);
  const confirmDelete = async () => {
    close();
    const sure = await askToConfirm({
      title: 'Delete saved search?',
      text: "Only the search is deleted. The songs it finds aren't affected.",
      action: 'Delete',
      cancel: 'Keep it',
      danger: true,
    });
    if (!sure) return;
    updateSavedSearches((all) => all.filter((s) => s.id !== saved.id));
    navigate('/playlists', true, 'back');
    showSnackbar('Saved search deleted', { label: 'Undo', run: () => updateSavedSearches((all) => restoreSearch(all, saved)) });
  };
  return (
    <div class="page-title">
      <h1>{searchName(saved)}</h1>
      <div class="actions">
        <div class="title-actions">
          <button type="button" class="icon-button" aria-label="More" title="More" aria-haspopup="dialog" onClick={() => setDialog('menu')}>
            <Icon name="more" />
          </button>
        </div>
      </div>
      {dialog === 'menu' && (
        <Modal title="Saved search" hideTitle onClose={close}>
          <div class="action-list">
            <ActionRow icon="edit" onClick={() => setDialog('rename')}>
              Rename
            </ActionRow>
            <ActionRow icon="delete" danger onClick={() => void confirmDelete()}>
              Delete saved search
            </ActionRow>
            {recent && (
              <ActionRow
                icon={keepPlayHistory ? 'pause' : 'play'}
                onClick={() => {
                  close();
                  setKeepPlayHistory(!keepPlayHistory);
                }}
              >
                {keepPlayHistory ? 'Stop keeping play history' : 'Keep play history'}
              </ActionRow>
            )}
            {recent && (
              <ActionRow
                icon="close"
                onClick={() => {
                  close();
                  void confirmClearHistory();
                }}
              >
                Clear play history
              </ActionRow>
            )}
            <ActionRow icon="info" onClick={() => setDialog('about')}>
              About saved searches
            </ActionRow>
          </div>
        </Modal>
      )}
      {dialog === 'rename' && (
        <NameDialog title="Rename saved search" initial={searchName(saved)} action="Rename" onSave={(name) => updateSavedSearches((all) => renameSearch(all, saved.id, name))} onClose={close} />
      )}
      {(dialog === 'about' || !explained) && (
        <AboutSavedSearches
          onClose={() => {
            close();
            dismissExplanation();
          }}
        />
      )}
    </div>
  );
}

/** Says what saved searches are and how to make one */
function AboutSavedSearches({ onClose }: { onClose: () => void }) {
  return (
    <Modal title="Saved searches" onClose={onClose}>
      <div class="modal-text">
        <p>
          A saved search looks like a playlist, but it finds its songs again each time you open it, so it's always up to date. Recently played is one: it lists the songs you've
          played {inThisPlace()}.
        </p>
        <p>To make your own, search for songs, pick filters such as Played, and choose Save search.</p>
        <p>Searches of your recent or tagged songs work offline. Others need an internet connection.</p>
      </div>
      <div class="actions">
        <button type="button" class="primary" onClick={onClose}>
          OK
        </button>
      </div>
    </Modal>
  );
}

/** The songs of the play history that a search finds, the last first. Keyed on the search, so another one starts over. */
export function HistoryResults({ definition }: { definition: SearchDefinition }) {
  const history = usePlayHistory();
  const [{ keepPlayHistory }] = usePreferences();
  const [saved, setSaved] = useState<Map<string, Tab> | null>(null);
  const [count, setCount] = useEntryState('historyCount', PAGE_SIZE);
  const { query, recent } = definition;
  const tags = useTags();
  const byTab = useTagsByTab();
  // most lists need nothing from them, and there can be hundreds
  const needsSaved = query.trim() !== '' || history.some((p) => !p.song);
  useEffect(() => {
    if (!needsSaved) return;
    let cancelled = false;
    const ids = new Set(history.map((p) => p.tabId));
    void findSavedTabs((tab) => ids.has(tab.id)).then((tabs) => !cancelled && setSaved(new Map(tabs.map((tab) => [tab.id, tab]))));
    return () => {
      cancelled = true;
    };
  }, [needsSaved, history]);
  const found = useMemo(() => searchHistory(history, definition, saved ?? new Map(), tags), [history, saved, tags, definition]);
  useEffect(() => countMetric('search.performed', { kind: 'recent' }), []);
  if (needsSaved && !saved) return null;
  const played = recent === 'played';
  const isEmpty = !history.some((p) => !played || p.playedAt !== null);
  return (
    <>
      {!keepPlayHistory && (
        <p class="status">
          Play history is off, so new songs aren't added.{' '}
          <button type="button" class="link-button" onClick={() => setKeepPlayHistory(true)}>
            Turn on
          </button>
        </p>
      )}
      {found.length === 0 && (keepPlayHistory || !isEmpty) && (
        <p class="status">{!isEmpty ? 'None of your recent songs match' : played ? 'Songs you play will show up here.' : 'Songs you open will show up here.'}</p>
      )}
      <ul class="song-list entry-list">
        {found.slice(0, count).map((song) => (
          <HistoryRow key={song.tabId} found={song} played={played} tags={byTab.get(song.tabId)} />
        ))}
      </ul>
      {found.length > count && <LoadMore key={count} label="More songs" loading={false} failed={false} onMore={() => setCount(count + PAGE_SIZE)} />}
    </>
  );
}

/** A day like "Dec 28", with its year unless it's this one */
function shortDate(at: number): string {
  const date = new Date(at);
  return date.toLocaleDateString(undefined, { month: 'short', day: 'numeric', ...(date.getFullYear() !== new Date().getFullYear() && { year: 'numeric' }) });
}

/** One song of the play history, which opens the version that was opened or played last */
function HistoryRow({ found: { tabId, song, at }, played, tags }: { found: FoundSong; played: boolean; tags: readonly SongTag[] | undefined }) {
  const remove = () => showSnackbar(`Removed “${song.songName}” from history`, { label: 'Undo', run: forgetPlayed(tabId, song.songId) });
  return (
    <li>
      <a href={tabUrl(tabId)}>
        <span class="song-name">{song.songName}</span>
        <span class="song-artist">{song.artistName}</span>
        <span class="song-meta">
          {fullTypeOf(song)} · {played ? 'Played' : 'Opened'} {shortDate(at)}
        </span>
        <SongTags tags={tags} />
      </a>
      <span class="row-actions">
        <button type="button" class="icon-button" aria-label={`Remove ${song.songName} from history`} title="Remove from history" onClick={remove}>
          ✕
        </button>
      </span>
    </li>
  );
}
