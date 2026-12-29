import { useAccount } from '../../account/account';
import { navigate } from '../../router';
import { tabUrl } from '../routes';
import { Modal } from './Modal';

/** Shown once a fix to the tab `tabId` is submitted, or `published` at once; closing it goes to the tab */
export function FixSubmittedDialog({ tabId, published }: { tabId: string; published: boolean }) {
  const { isAdmin } = useAccount();
  const backToTab = () => navigate(tabUrl(tabId), true);
  return (
    <Modal title={published ? 'Fix published' : 'Fix submitted'} onClose={backToTab}>
      {published ? (
        <p>Thanks! Everyone sees the tab with your fix now.</p>
      ) : isAdmin ? (
        <p>It couldn’t be published right away, so it’s waiting for review.</p>
      ) : (
        <p>Thanks! Moderators will review your fix. Once it’s approved, it replaces this tab.</p>
      )}
      <div class="actions">
        <button type="button" class="primary" onClick={backToTab}>
          Back to the tab
        </button>
      </div>
    </Modal>
  );
}

/** Shown once a new tab is saved, submitted or `published`; closing it goes to the tab */
export function TabCreatedDialog({ tabId, isPrivate, published }: { tabId: string; isPrivate: boolean; published: boolean }) {
  const openTab = () => navigate(tabUrl(tabId), true);
  return (
    <Modal title={published ? 'Tab published!' : 'Tab created!'} onClose={openTab}>
      {published ? (
        <p>Thanks! Everyone can find your tab in search within a few minutes.</p>
      ) : isPrivate ? (
        <p>
          Your private tab has been saved and added to your favorites. Only you can see it until you share it or submit it for
          review. Keep it in your favorites to find it again, since private tabs don’t show up in search.
        </p>
      ) : (
        <p>
          Your tab has been created and added to your favorites. It won’t be visible in search until moderators approve it,
          so don’t remove it from your favorites or you won’t be able to find it again.
        </p>
      )}
      <div class="actions">
        <button type="button" class="primary" onClick={openTab}>
          Check it out
        </button>
      </div>
    </Modal>
  );
}
