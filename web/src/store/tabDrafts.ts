import { parseDraft, type TabDraft } from '../model/tabDraft';

/**
 * Tab drafts on this browser. A saved draft (the user chose Save draft) is in localStorage and opens
 * the next time the create tab page opens for the same thing. What's being written is also kept in
 * sessionStorage as it changes, so reloading the page doesn't lose it (as the app keeps it across
 * process death); that one takes precedence while it's there.
 */
const SAVED_KEY = 'tabslite:tab-drafts';
const WORKING_KEY = 'tabslite:tab-draft:';

function savedDrafts(): Record<string, unknown> {
  try {
    const value = JSON.parse(localStorage.getItem(SAVED_KEY) ?? '{}');
    return typeof value === 'object' && value !== null && !Array.isArray(value) ? value : {};
  } catch {
    return {};
  }
}

/** The draft the user saved for `key`, if any */
export function savedDraft(key: string): TabDraft | null {
  return parseDraft(savedDrafts()[key]);
}

/** Keep `draft` for `key`. Throws if the browser won't store it (storage full or disabled). */
export function saveDraft(key: string, draft: TabDraft) {
  localStorage.setItem(SAVED_KEY, JSON.stringify({ ...savedDrafts(), [key]: draft }));
}

export function deleteSavedDraft(key: string) {
  try {
    const drafts = savedDrafts();
    if (!(key in drafts)) return;
    delete drafts[key];
    if (Object.keys(drafts).length) localStorage.setItem(SAVED_KEY, JSON.stringify(drafts));
    else localStorage.removeItem(SAVED_KEY);
  } catch {
    // storage disabled: there's nothing saved to delete
  }
}

/** What was being written for `key` in this browser tab before it reloaded, and whether it carried on from a saved draft */
export function workingDraft(key: string): { draft: TabDraft; isSavedDraft: boolean } | null {
  try {
    const value = JSON.parse(sessionStorage.getItem(WORKING_KEY + key) ?? 'null');
    const draft = parseDraft(value?.draft);
    return draft ? { draft, isSavedDraft: value.isSavedDraft === true } : null;
  } catch {
    return null;
  }
}

/** Keep what's being written for `key` until this browser tab closes, or forget it (`null`) */
export function keepWorkingDraft(key: string, working: { draft: TabDraft; isSavedDraft: boolean } | null) {
  try {
    if (working) sessionStorage.setItem(WORKING_KEY + key, JSON.stringify(working));
    else sessionStorage.removeItem(WORKING_KEY + key);
  } catch {
    // storage full or disabled: a reload loses what was written, and the page warns before one
  }
}
