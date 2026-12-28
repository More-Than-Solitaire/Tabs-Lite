import { useEffect } from 'preact/hooks';
import { fetchTab } from '../data/tabs';
import { draftKindText, editedAgo, type DraftSummary } from '../model/tabDraft';
import { reportError } from '../sentry';
import { deleteSavedDraft, noteDraftSong, useDrafts } from '../store/tabDrafts';
import { Icon } from './components/Icon';
import { showSnackbar } from './components/Snackbar';
import { useTitle } from './components/useTitle';
import { draftUrl } from './routes';
import { inThisPlace } from './text';

/** The unfinished tabs saved on this browser, last edited first, each opening the editor where the user left off (`/drafts`). */
export function DraftsPage() {
  const drafts = useDrafts();
  useTitle('Drafts');
  useSongsOfOlderDrafts(drafts);
  return (
    <section>
      <h1>Drafts</h1>
      {drafts.length > 0 ? (
        <>
          <p class="status">Only you can see these. They stay {inThisPlace()}.</p>
          <ul class="song-list draft-list">
            {drafts.map((draft) => (
              <DraftRow key={draft.key} draft={draft} />
            ))}
          </ul>
        </>
      ) : (
        <p class="status">You have no drafts. When you leave a tab before it’s finished, you can save it as a draft.</p>
      )}
    </section>
  );
}

/** A draft's song, what it is and when it was last edited, and a button that deletes it */
function DraftRow({ draft }: { draft: DraftSummary }) {
  // a fix or a version always has a song, though an older draft doesn't say which
  const name = draft.songName ? [draft.songName, draft.artistName].filter(Boolean).join(' · ') : draft.tabId || draft.songId ? 'Song not loaded' : 'No song picked yet';
  const remove = () => {
    const restore = deleteSavedDraft(draft.key);
    if (!restore) return;
    showSnackbar('Draft deleted', {
      label: 'Undo',
      run: () => {
        try {
          restore();
        } catch (e) {
          reportError(e, 'drafts.restore');
          showSnackbar('Couldn’t restore the draft');
        }
      },
    });
  };
  return (
    <li>
      <a href={draftUrl(draft)}>
        <span class="song-name">{name}</span>
        <span class="draft-details">{[draftKindText(draft.kind), draft.editedAt !== null && editedAgo(draft.editedAt)].filter(Boolean).join(' · ')}</span>
        {!draft.songName && draft.firstLine && <span class="draft-details draft-line">{draft.firstLine}</span>}
      </a>
      <button type="button" class="icon-button" aria-label={`Delete draft: ${name}`} title="Delete draft" onClick={remove}>
        <Icon name="delete" />
      </button>
    </li>
  );
}

/** Looks up the song of drafts from before it was kept with them, and keeps it */
function useSongsOfOlderDrafts(drafts: DraftSummary[]) {
  useEffect(() => {
    for (const { key, tabId, songName } of drafts) {
      if (!tabId || songName) continue;
      fetchTab(tabId).then(
        (tab) => tab && noteDraftSong(key, { songId: tab.songId, songName: tab.songName, artistName: tab.artistName }),
        (e: unknown) => reportError(e, 'drafts.song'),
      );
    }
  }, []);
}
