import { useEffect, useState } from 'preact/hooks';
import { discardFixResponse, markResponseSeen, useNewResponses, useReviewResponses } from '../../data/reviewResponses';
import { outcomeMessage, outcomeTitle, type ReviewResponse } from '../../model/reviewResponse';
import { isAuthor } from '../../model/sharing';
import { REJECTED, type Tab } from '../../model/tab';
import { editTabUrl, RESPONSES_PATH, suggestFixUrl, tabUrl } from '../routes';
import { ActionRow } from './ActionRow';
import { askToConfirm } from './ConfirmDialog';
import { Icon } from './Icon';

/** The dot on the account's button or link while moderators have answered and the user hasn't seen it */
export function NewResponseDot() {
  return useNewResponses().length > 0 ? <span class="new-dot" role="img" aria-label="New response from moderators" /> : null;
}

/** The icon on a tab in a list that moderators answered about, until the user has seen the answer */
export function NewResponseIcon({ tabId }: { tabId: string }) {
  return useNewResponses().some((r) => r.tabId === tabId) ? (
    <span class="new-response" role="img" aria-label="New response from moderators" title="New response from moderators">
      <Icon name="unread" />
    </span>
  ) : null;
}

/** The highlighted link above the account's menu to the tab of the only new answer, or to the list of them; nothing without one */
export function NewResponsesLink() {
  const responses = useNewResponses();
  if (responses.length === 0) return null;
  const only = responses.length === 1 ? responses[0] : null;
  return (
    <div class="new-responses">
      <ActionRow
        icon="unread"
        href={only ? tabUrl(only.tabId) : RESPONSES_PATH}
        detail={only ? `${only.songName} · ${only.artistName}` : 'About your tabs and suggested fixes'}
      >
        {only ? outcomeTitle(only) : `${responses.length} new responses from moderators`}
      </ActionRow>
    </div>
  );
}

/** What moderators answered about the tab or the user's fix to it, with what the user can do next; nothing without an answer. */
export function ReviewResponseCard({
  tab,
  uid,
  busy,
  onKeepPrivate,
  showsOwnFix,
}: {
  tab: Tab;
  uid: string | null;
  /** Whether the tab is being made private */
  busy: boolean;
  onKeepPrivate: () => void;
  /** Whether the tab is shown with the declined fix, which the card then says */
  showsOwnFix: boolean;
}) {
  const stored = useReviewResponses().find((r) => r.tabId === tab.id);
  /** An approval the user has seen, which is no longer stored but shows until they close it or leave */
  const [seen, setSeen] = useState<ReviewResponse | null>(null);
  useEffect(() => {
    if (!stored || stored.isRead) return;
    if (stored.isApproved) setSeen(stored);
    markResponseSeen(stored);
  }, [stored]);

  const declinedTab = tab.status === REJECTED && isAuthor(tab, uid);
  const answer = stored ?? seen;
  // a tab declined before moderators gave reasons has no answer, and one submitted again elsewhere isn't declined any more
  const shown = declinedTab
    ? { isFix: false, isApproved: false, reason: answer && !answer.isFix ? answer.reason : '' }
    : answer && (answer.isFix || answer.isApproved)
      ? answer
      : null;
  if (!shown) return null;

  const discard = async () => {
    const sure = await askToConfirm({ title: 'Discard your fix?', text: 'What you wrote will be deleted. The tab stays as it is.', action: 'Discard fix', danger: true });
    if (sure) discardFixResponse(tab.id);
  };
  return (
    <section class={`review-response${shown.isApproved ? ' approved' : ''}`}>
      <Icon name={shown.isApproved ? 'check' : 'info'} />
      <div>
        <h2>{outcomeTitle(shown)}</h2>
        <p>{outcomeMessage(shown)}</p>
        {showsOwnFix && <p>This is still your version of the tab. Only you can see it.</p>}
        <div class="actions">
          {shown.isApproved ? (
            <button type="button" onClick={() => setSeen(null)}>
              Close
            </button>
          ) : (
            <>
              <a class="button primary" href={declinedTab ? editTabUrl(tab.songId, tab.id) : suggestFixUrl(tab.songId, tab.id)}>
                Edit and resubmit
              </a>
              {declinedTab ? (
                <button type="button" disabled={busy} onClick={onKeepPrivate}>
                  Keep private
                </button>
              ) : (
                <button type="button" onClick={() => void discard()}>
                  Discard fix
                </button>
              )}
            </>
          )}
        </div>
      </div>
    </section>
  );
}
