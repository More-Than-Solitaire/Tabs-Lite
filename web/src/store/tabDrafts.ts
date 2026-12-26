import { parseDraft, type TabDraft } from '../model/tabDraft';
import { runsAsApp } from './install';

/**
 * Tab drafts on this browser. A saved draft (the user chose Save draft) is in localStorage and opens
 * the next time the create tab page opens for the same thing. What's being written is also kept in
 * as it changes, so reloading the page doesn't lose it (as the app keeps it across process death); that
 * one takes precedence while it's there.
 */
const SAVED_KEY = 'tabslite:tab-drafts';
const WORKING_KEY = 'tabslite:tab-draft:';

/** Where what's being written is kept: per browser tab, or for good in the installed app, whose sessionStorage goes when the phone closes it */
const workingStorage = (): Storage => (runsAsApp() ? localStorage : sessionStorage);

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

/** What was being written for `key` before this browser tab reloaded or the installed app was closed, and whether it carried on from a saved draft */
export function workingDraft(key: string): { draft: TabDraft; isSavedDraft: boolean } | null {
  try {
    const value = JSON.parse(workingStorage().getItem(WORKING_KEY + key) ?? 'null');
    const draft = parseDraft(value?.draft);
    return draft ? { draft, isSavedDraft: value.isSavedDraft === true } : null;
  } catch {
    return null;
  }
}

/** Keep what's being written for `key` until this browser tab closes (in the installed app, until it's forgotten), or forget it (`null`) */
export function keepWorkingDraft(key: string, working: { draft: TabDraft; isSavedDraft: boolean } | null) {
  try {
    if (working) workingStorage().setItem(WORKING_KEY + key, JSON.stringify(working));
    else workingStorage().removeItem(WORKING_KEY + key);
  } catch {
    // storage full or disabled: a reload loses what was written, and the page warns before one
  }
}
