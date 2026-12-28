import { useEffect, useState } from 'preact/hooks';
import { draftSummary, freeKey, lastEditedFirst, parseDraft, withoutNumber, type DraftSong, type DraftSummary, type TabDraft } from '../model/tabDraft';
import { runsAsApp } from './install';

/**
 * Tab drafts on this browser. The drafts the user saved (they chose Save draft) are in localStorage until they
 * finish or delete them. What's being written is also kept as it changes, so reloading the page doesn't
 * lose it (as the app keeps it across process death); that one takes precedence while it's there.
 */
const SAVED_KEY = 'tabslite:tab-drafts';
const WORKING_KEY = 'tabslite:tab-draft:';

/** What's being written in a page, and the key of the saved draft it carries on from, or null if it isn't saved */
export interface WorkingDraft {
  draft: TabDraft;
  savedAs: string | null;
}

/** Called when the saved drafts change in this browser tab */
const listeners = new Set<() => void>();

/** Where what's being written is kept: per browser tab, or for good in the installed app, whose sessionStorage goes when the phone closes it */
const workingStorage = (): Storage => (runsAsApp() ? localStorage : sessionStorage);

/** The saved drafts by their keys, as they were stored */
function savedDrafts(): Record<string, unknown> {
  try {
    const value = JSON.parse(localStorage.getItem(SAVED_KEY) ?? '{}');
    return typeof value === 'object' && value !== null && !Array.isArray(value) ? value : {};
  } catch {
    return {};
  }
}

/** Store `drafts` as the saved ones. Throws if the browser won't. */
function store(drafts: Record<string, unknown>) {
  if (Object.keys(drafts).length) localStorage.setItem(SAVED_KEY, JSON.stringify(drafts));
  else localStorage.removeItem(SAVED_KEY);
  listeners.forEach((listener) => listener());
}

/** The draft the user saved under `key`, if any */
export function savedDraft(key: string): TabDraft | null {
  return parseDraft(savedDrafts()[key]);
}

/** Keep `draft`, of `song` if it's known, under `key`. Throws if the browser won't store it (storage full or disabled). */
export function saveDraft(key: string, draft: TabDraft, song?: DraftSong) {
  store({ ...savedDrafts(), [key]: { ...draft, song, editedAt: Date.now() } });
}

/** Keep `draft` beside any others for `base` (what the page is open for), and return its key. Throws like [saveDraft]. */
export function saveAnotherDraft(base: string, draft: TabDraft, song?: DraftSong): string {
  const key = freeKey(base, Object.keys(savedDrafts()));
  saveDraft(key, draft, song);
  return key;
}

/** Note that the draft under `key` was sent, or wasn't, without counting that as an edit. Throws like [saveDraft]. */
export function updateDraftUnanswered(key: string, unanswered: TabDraft['unanswered']) {
  update(key, { unanswered });
}

/** Note the song of the draft under `key`, for one from before it was kept */
export function noteDraftSong(key: string, song: DraftSong) {
  try {
    update(key, { song });
  } catch {
    // storage full or disabled: it's looked up again next time
  }
}

/** Change `fields` of the draft under `key`, if it's still there. Throws like [saveDraft]. */
function update(key: string, fields: Record<string, unknown>) {
  const drafts = savedDrafts();
  const draft = drafts[key];
  if (typeof draft === 'object' && draft !== null) store({ ...drafts, [key]: { ...draft, ...fields } });
}

/** Delete the draft under `key`, and return a function that puts it back as it was, or null if it couldn't be deleted */
export function deleteSavedDraft(key: string): (() => void) | null {
  try {
    const { [key]: deleted, ...others } = savedDrafts();
    if (deleted === undefined) return null;
    store(others);
    return () => {
      const drafts = savedDrafts();
      // another may have been saved under its key since
      store({ ...drafts, [key in drafts ? freeKey(withoutNumber(key), Object.keys(drafts)) : key]: deleted });
    };
  } catch {
    return null; // storage disabled: there's nothing saved to delete
  }
}

/** Every saved draft that can be opened, last edited first */
export function listDrafts(): DraftSummary[] {
  return lastEditedFirst(
    Object.entries(savedDrafts())
      .map(([key, value]) => draftSummary(key, value))
      .filter((draft) => draft !== null),
  );
}

/** [listDrafts], kept up to date, also when another browser tab changes them */
export function useDrafts(): DraftSummary[] {
  const [drafts, setDrafts] = useState(listDrafts);
  useEffect(() => {
    const update = () => setDrafts(listDrafts());
    const onStorage = (e: StorageEvent) => (e.key === SAVED_KEY || e.key === null) && update();
    listeners.add(update);
    window.addEventListener('storage', onStorage);
    update();
    return () => {
      listeners.delete(update);
      window.removeEventListener('storage', onStorage);
    };
  }, []);
  return drafts;
}

/** What was being written for `key` before this browser tab reloaded or the installed app was closed */
export function workingDraft(key: string): WorkingDraft | null {
  try {
    const value = JSON.parse(workingStorage().getItem(WORKING_KEY + key) ?? 'null');
    const draft = parseDraft(value?.draft);
    if (!draft) return null;
    // before there could be several drafts, one that was saved was under the page's own key
    return { draft, savedAs: typeof value.savedAs === 'string' ? value.savedAs : value.isSavedDraft === true ? key : null };
  } catch {
    return null;
  }
}

/** Keep what's being written for `key` until this browser tab closes (in the installed app, until it's forgotten), or forget it (`null`) */
export function keepWorkingDraft(key: string, working: WorkingDraft | null) {
  try {
    if (working) workingStorage().setItem(WORKING_KEY + key, JSON.stringify(working));
    else workingStorage().removeItem(WORKING_KEY + key);
  } catch {
    // storage full or disabled: a reload loses what was written, and the page warns before one
  }
}
