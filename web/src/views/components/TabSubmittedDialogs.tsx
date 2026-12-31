import type { ComponentChildren } from 'preact';
import { useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { pushStatus, turnOnReviewNotifications, useReviewEmails } from '../../data/reviewNotifications';
import { navigate } from '../../router';
import { tabUrl } from '../routes';
import { inThisPlace } from '../text';
import { Modal } from './Modal';
import { sayHowOptInWent } from './reviewNotificationMessages';

/** Shown once a fix to the tab `tabId` is submitted, or `published` at once; closing it goes to the tab */
export function FixSubmittedDialog({ tabId, published }: { tabId: string; published: boolean }) {
  const { isAdmin } = useAccount();
  const backToTab = () => navigate(tabUrl(tabId), true);
  if (published) {
    return (
      <SubmittedDialog title="Fix published" closeLabel="Back to the tab" onClose={backToTab}>
        Thanks! Everyone sees the tab with your fix now.
      </SubmittedDialog>
    );
  }
  const notPublished = 'It couldn’t be published right away, so it’s waiting for review.';
  return (
    <InReviewDialog title="Fix submitted" thanks={isAdmin ? notPublished : 'Thanks, your fix is submitted.'} closeLabel="Back to the tab" onClose={backToTab}>
      {isAdmin ? notPublished : 'Thanks! Moderators will review your fix. Once it’s approved, it replaces this tab.'}
    </InReviewDialog>
  );
}

/** Shown once a new tab is saved, submitted or `published`; closing it goes to the tab */
export function TabCreatedDialog({ tabId, isPrivate, published }: { tabId: string; isPrivate: boolean; published: boolean }) {
  const openTab = () => navigate(tabUrl(tabId), true);
  if (published || isPrivate) {
    return (
      <SubmittedDialog title={published ? 'Tab published!' : 'Tab created!'} closeLabel="Check it out" onClose={openTab}>
        {published
          ? 'Thanks! Everyone can find your tab in search within a few minutes.'
          : 'Your private tab has been saved and added to your favorites. Only you can see it until you share it or submit it for review. Keep it in your favorites to find it again, since private tabs don’t show up in search.'}
      </SubmittedDialog>
    );
  }
  return (
    <InReviewDialog
      title="Tab created!"
      thanks="Thanks, your tab is submitted. Keep it in your favorites to find it until it’s approved."
      closeLabel="Check it out"
      onClose={openTab}
    >
      Your tab has been created and added to your favorites. It won’t be visible in search until moderators approve it, so don’t
      remove it from your favorites or you won’t be able to find it again.
    </InReviewDialog>
  );
}

/** Says what happened to what the user submitted, with one button. */
function SubmittedDialog({ title, closeLabel, onClose, children }: { title: string; closeLabel: string; onClose: () => void; children: ComponentChildren }) {
  return (
    <Modal title={title} onClose={onClose}>
      <p>{children}</p>
      <div class="actions">
        <button type="button" class="primary" onClick={onClose}>
          {closeLabel}
        </button>
      </div>
    </Modal>
  );
}

/**
 * For what waits for moderators: asks to turn on notifications about their answer, after `thanks`. Where they're on already or can't
 * be, it's a [SubmittedDialog] with `title` and `children`.
 */
function InReviewDialog({ title, thanks, closeLabel, onClose, children }: { title: string; thanks: string; closeLabel: string; onClose: () => void; children: ComponentChildren }) {
  const { user } = useAccount();
  const getsEmail = useReviewEmails() === true && !!user?.email;
  // as it was at first: turning them on mustn't change the dialog while it closes
  const [asks] = useState(() => pushStatus() === 'off');
  const [asking, setAsking] = useState(false);
  const emailNote = getsEmail && ' We’ll email you the moderators’ answer.';
  if (!asks) {
    return (
      <SubmittedDialog title={title} closeLabel={closeLabel} onClose={onClose}>
        {children}
        {emailNote}
      </SubmittedDialog>
    );
  }
  const notify = async () => {
    setAsking(true);
    sayHowOptInWent(await turnOnReviewNotifications());
    onClose();
  };
  return (
    <Modal title="Get notified when it’s reviewed?" onClose={onClose}>
      <p>
        {thanks}
        {emailNote} Turn on notifications to hear {getsEmail ? `${inThisPlace()} too` : `the moderators’ answer ${inThisPlace()}`}.
      </p>
      <div class="actions">
        <button type="button" onClick={onClose}>
          Not now
        </button>
        <button type="button" class="primary" disabled={asking} onClick={() => void notify()}>
          {asking ? 'Turning on…' : 'Notify me'}
        </button>
      </div>
    </Modal>
  );
}
