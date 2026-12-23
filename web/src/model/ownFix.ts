import type { TabFixFields } from './newTab';
import type { ReviewResponse } from './reviewResponse';
import type { Tab } from './tab';

/** The user's own fix to a tab, which the tab is shown with, to them only (the app's `OwnFixStatus`) */
export interface OwnFix {
  fix: TabFixFields;
  /** Whether moderators declined it, rather than it waiting for review */
  declined: boolean;
}

/** The fix to show the tab with: the one waiting for review (`pending`), unless moderators have answered about it; null to show the tab as it is */
export function ownFixOf(pending: TabFixFields | null, answer: ReviewResponse | undefined): OwnFix | null {
  if (answer?.isFix) return !answer.isApproved && answer.fix ? { fix: answer.fix, declined: true } : null;
  return pending && { fix: pending, declined: false };
}

/** `tab` with the fix (the app's `SuggestedFix.applyTo`). Only for showing: saving it would replace the tab everyone else has. */
export function applyFix(tab: Tab, fix: TabFixFields): Tab {
  return {
    ...tab,
    content: fix.content,
    versionDescription: fix.versionDescription,
    difficulty: fix.difficulty || tab.difficulty,
    tuning: fix.tuning || tab.tuning,
    capo: fix.capo,
  };
}
