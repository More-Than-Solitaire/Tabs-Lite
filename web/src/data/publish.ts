import { callFunction, getAccount } from '../account/account';
import { countMetric, failureOutcome, reportError } from '../sentry';

/**
 * Publishes what the signed-in user just submitted without waiting for review, if they're a moderator.
 * Returns whether it's public now: if this fails, it's still submitted, and waits for review like anyone's.
 */
export async function publishSubmission(kind: 'tab' | 'fix', tabId: string): Promise<boolean> {
  if (!getAccount().isModerator) return false;
  try {
    const { published } = await callFunction<{ published: boolean }>('publishSubmission', { kind, tabId });
    // a fix to a tab that's waiting for review itself waits with it
    countMetric('tab.publish', { kind, outcome: published ? 'success' : 'waiting' });
    return published;
  } catch (e) {
    reportError(e, 'tab.publish', { tab_id: tabId });
    countMetric('tab.publish', { kind, outcome: failureOutcome(e) });
    return false;
  }
}
