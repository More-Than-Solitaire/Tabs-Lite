import { useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { publishOwnTab, setOwnTabStatus } from '../../data/create';
import type { Tab } from '../../data/tabs';
import { fixLimitOf } from '../../model/fixLimit';
import { isFavorite, toggleFavorite } from '../../model/playlists';
import { canEditDirectly, isPrivate, statusActions } from '../../model/sharing';
import { APPROVED, PENDING, PRIVATE, REJECTED } from '../../model/tab';
import { reportError } from '../../sentry';
import { updateLibrary, useLibrary } from '../../store/library';
import { createTabUrl, editTabUrl, suggestFixUrl, tabUrl } from '../routes';
import { askToConfirm } from './ConfirmDialog';
import { EditTabDialog } from './EditTabDialog';
import { openFeedback } from './Feedback';
import { useLocalOnlyGuard } from './LocalOnly';
import { PlaylistsDialog } from './PlaylistsDialog';
import { TabShareDialog } from './Sharing';
import { showSnackbar } from './Snackbar';
import { TagsDialog } from './TagsDialog';

/** Shown when submitting a tab for review, or taking it back, failed */
const CHANGE_FAILED = "Couldn't change the tab. Check your connection and try again.";

/** Shown when an admin's tab couldn't be published, so it waits for review like anyone's */
const NOT_PUBLISHED = "Couldn't publish the tab, so it's waiting for review. Try again later.";

/**
 * What the user can do with a tab: favorite, add to a playlist, share, and what its author (edit, submit for review) or
 * its other readers (write a new version, suggest a fix) can. Render `dialogs`.
 */
export function useTabActions({
  tab,
  uid,
  transpose,
  snackbar,
  feedbackTags,
  onTabChange,
}: {
  tab: Tab;
  uid: string | null;
  /** The transpose the tab is shown in, which a favorite or playlist entry made here keeps */
  transpose: number;
  /** Whether to say how it went in a snackbar, rather than in `message` and `error` */
  snackbar: boolean;
  /** What feedback about the tab says besides its ID */
  feedbackTags: Record<string, string | undefined>;
  onTabChange: (tab: Tab | null) => void;
}) {
  const library = useLibrary();
  const localOnly = useLocalOnlyGuard();
  const [choosingPlaylists, setChoosingPlaylists] = useState(false);
  const [choosingTags, setChoosingTags] = useState(false);
  const [sharingPrivately, setSharingPrivately] = useState(false);
  const [choosingEdit, setChoosingEdit] = useState(false);
  const [shareMessage, setShareMessage] = useState('');
  const [statusBusy, setStatusBusy] = useState(false);
  const [statusError, setStatusError] = useState('');
  const favorite = isFavorite(library, tab.id);
  const toggleFavoriteTab = () => updateLibrary((lib) => toggleFavorite(lib, tab.id, transpose));
  const privateTab = isPrivate(tab);
  const editable = canEditDirectly(tab, uid);
  const { isAdmin } = useAccount();
  const publishes = isAdmin;
  /** An admin can open a private tab that isn't shared with them, but not share or leave it */
  const seenAsAdmin = privateTab && isAdmin && !!uid && !tab.readers.includes(uid);
  const canContribute = !!tab.songId && !editable && !privateTab;

  /** Runs a change of the author's tab, showing the tab as it is after it. */
  const change = async (run: () => Promise<Tab>, publishing: boolean) => {
    setStatusBusy(true);
    setStatusError('');
    const fail = (text: string) => (snackbar ? showSnackbar(text) : setStatusError(text));
    try {
      const changed = await run();
      onTabChange(changed);
      if (publishing && changed.status !== APPROVED) fail(NOT_PUBLISHED);
    } catch (e) {
      reportError(e, 'tab.set_status', { tab_id: tab.id });
      fail(CHANGE_FAILED);
    } finally {
      setStatusBusy(false);
    }
  };

  /** Publish the admin's own tab, private or waiting for review. */
  const publish = async () => {
    const sure = await askToConfirm({ title: 'Publish this tab?', text: 'Anyone can find it in search, and it stops being private.', action: 'Publish' });
    if (!sure) return;
    await change(() => (tab.status === PENDING ? publishOwnTab(tab) : setOwnTabStatus(tab, PENDING)), true);
  };

  /** Submit the author's private tab for review, or make a pending or declined one private. */
  const changeStatus = async () => {
    const status = tab.status === PRIVATE ? PENDING : PRIVATE;
    // a declined tab isn't public any more, so there's nothing to warn about
    const question =
      tab.status === REJECTED
        ? null
        : status === PENDING
        ? { title: 'Submit this tab for review?', text: 'Once moderators approve it, anyone can find it in search, and it stops being private.', action: 'Submit for review' }
        : { title: 'Take this tab back from review?', text: 'It becomes private again, so only you and the people you share it with can see it.', action: 'Take it back' };
    if (question && !(await askToConfirm(question))) return;
    await change(() => setOwnTabStatus(tab, status), false);
  };

  const say = (text: string) => {
    if (snackbar) showSnackbar(text);
    else {
      setShareMessage(text);
      setTimeout(() => setShareMessage(''), 4000);
    }
  };

  const share = async () => {
    if (privateTab && !seenAsAdmin) {
      setSharingPrivately(true);
      return;
    }
    const url = location.origin + tabUrl(tab.id);
    const title = `${tab.songName} by ${tab.artistName}`;
    try {
      if (navigator.share) {
        await navigator.share({ title, url });
        return;
      }
      await navigator.clipboard.writeText(url);
      say('Link copied');
    } catch (e) {
      if ((e as DOMException)?.name !== 'AbortError') say(url);
    }
  };

  const dialogs = (
    <>
      {choosingPlaylists && <PlaylistsDialog songs={[{ tabId: tab.id, transpose, isPrivate: privateTab }]} onClose={() => setChoosingPlaylists(false)} />}
      {choosingTags && <TagsDialog tabIds={[tab.id]} from="tab" onClose={() => setChoosingTags(false)} />}
      {sharingPrivately && <TabShareDialog tab={tab} onClose={() => setSharingPrivately(false)} onChange={onTabChange} />}
      {choosingEdit && canContribute && (
        <EditTabDialog
          versionUrl={createTabUrl(tab.songId, tab.id)}
          fixUrl={suggestFixUrl(tab.songId, tab.id)}
          limit={fixLimitOf(tab, uid, publishes)}
          onClose={() => setChoosingEdit(false)}
        />
      )}
      {localOnly.dialog}
    </>
  );

  const editUrl = tab.songId && editable ? editTabUrl(tab.songId, tab.id) : null;

  return {
    favorite,
    toggleFavorite: () => (favorite ? toggleFavoriteTab() : localOnly.guard(toggleFavoriteTab)),
    chooseTags: () => localOnly.guard(() => setChoosingTags(true)),
    choosePlaylists: () => localOnly.guard(() => setChoosingPlaylists(true)),
    share: () => void share(),
    /** Where the author edits the tab, or null for anyone else */
    editUrl,
    /** Submits the author's private tab for review, or makes a pending or declined one private */
    changeStatus: () => void changeStatus(),
    /** What the author can do about the tab's review, for the page to draw a button for each; none for anyone else */
    statusActions: (editUrl ? statusActions(tab, uid, publishes) : []).map((action) => ({ action, run: () => void (action === 'publish' ? publish() : changeStatus()) })),
    statusBusy,
    /** Asks other readers whether to write their own version or fix the tab, or null where they can't */
    contribute: canContribute ? () => setChoosingEdit(true) : null,
    sendFeedback: () => openFeedback({ tabId: tab.id, tags: feedbackTags }),
    message: shareMessage,
    error: statusError,
    dialogs,
  };
}

/** What a tab's page or menu offers to do with it (`useTabActions`) */
export type TabActionsState = ReturnType<typeof useTabActions>;
