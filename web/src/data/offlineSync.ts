/**
 * Keeps favorites, playlists and tagged songs readable offline, like the app's background download in
 * `HomeActivity`: whenever the library changes or the connection comes back, tabs that aren't saved
 * yet are downloaded, along with diagrams for their chords on the chosen instrument. Tabs outside the
 * library are trimmed to the most recently used.
 */
import { getAccount, subscribeAccount, whenAccountReady } from '../account/account';
import { transposeContent } from '../model/chord';
import { chordChoice } from '../model/chordInstruments';
import { effectiveProfile, simplifyContent } from '../model/chordSimplify';
import { libraryTabIds, missingTabIds, tabsToEvict } from '../model/offline';
import type { PlaylistLibrary } from '../model/playlists';
import { parseTabContent } from '../model/tabContent';
import { getLibrary, subscribeLibrary } from '../store/library';
import { getTags, subscribeTags } from '../store/tags';
import { deleteSavedTabs, savedChordKeys, savedTabInfo } from '../store/offline';
import { loadPreferences, loadTabSettings, subscribePreferences } from '../store/settings';
import { chordKey, fetchChordShapes } from './chords';
import { lookupName } from '../model/chordLookup';
import { fetchTabs, normalizeTabId } from './tabs';

const DELAY_MS = 2000;

let running = false;
let again = false;
let timer: ReturnType<typeof setTimeout> | undefined;
/** The instrument, tuning and tabs the chord diagrams were last downloaded for (see `chordCheckIsDue`) */
let lastChordCheck = '';
/** Library tabs the server didn't return to `uid` (deleted, or no longer shared), which aren't asked for again until the page reloads */
let unavailable = { uid: null as string | null, ids: new Set<string>() };

export function startOfflineSync() {
  const schedule = () => {
    clearTimeout(timer);
    timer = setTimeout(() => void run(), DELAY_MS);
  };
  subscribeLibrary(schedule);
  subscribeTags(schedule);
  subscribePreferences(schedule); // a different instrument needs other chord diagrams
  subscribeAccount(schedule); // so do Tabs Lite Pro tunings, once the account has loaded
  window.addEventListener('online', schedule);
  schedule();
}

async function run() {
  if (running) {
    again = true;
    return;
  }
  running = true;
  try {
    do {
      again = false;
      await syncOnce();
    } while (again);
  } catch (e) {
    console.warn('Offline sync failed', e);
  } finally {
    running = false;
  }
}

async function syncOnce() {
  const library = getLibrary();
  const tagged = getTags().flatMap((t) => t.entries.map((e) => e.tabId));
  const libraryIds = [...new Set([...libraryTabIds(library), ...tagged].map(normalizeTabId))];
  const saved = await savedTabInfo();
  await deleteSavedTabs(tabsToEvict(saved, libraryIds));
  const uid = (await whenAccountReady()).user?.uid ?? null;
  // another account may be able to read other tabs
  if (unavailable.uid !== uid) unavailable = { uid, ids: new Set() };
  const { ids: gone } = unavailable;
  const ids = libraryIds.filter((id) => !gone.has(id));
  if (!navigator.onLine || ids.length === 0) return;

  // downloads (and saves) only the missing ones; the rest come from IndexedDB
  if (missingTabIds(ids, saved.map((t) => t.id)).length === 0 && !chordCheckIsDue(ids)) return;
  const tabs = await fetchTabs(ids);
  // offline, the ones left out may only be missing from this device
  if (navigator.onLine) ids.filter((id) => !tabs.has(id)).forEach((id) => gone.add(id));
  // try again next time if the connection dropped part way
  if (!(await saveChords(neededChords(tabs, library, tagged)))) lastChordCheck = '';
}

/**
 * Whether the chosen instrument, its tuning, how chords are shown or the library's tabs changed since the chord diagrams
 * were last downloaded, and remembers them as they are now. It doesn't look at what's saved:
 * `saveChords` does, and skips the diagrams that are.
 */
function chordCheckIsDue(ids: string[]): boolean {
  const prefs = loadPreferences();
  const { instrument, tuning } = chordChoice(prefs, getAccount().isPlus);
  const simplify = [prefs.simplifyLevel, prefs.simplifyCustom && getAccount().isPlus ? JSON.stringify(prefs.chordCustomization) : ''];
  const check = `${instrument}|${tuning?.notes}|${prefs.useFlats}|${simplify.join()}|${ids.join(',')}`;
  if (!tuning || check === lastChordCheck) return false;
  lastChordCheck = check;
  return true;
}

/** Chord names as the tab page shows them: transposed per playlist entry and per tab setting, and simplified. */
function neededChords(tabs: Map<string, { content: string }>, library: PlaylistLibrary, tagged: string[]): Set<string> {
  const { useFlats, simplifyLevel, simplifyCustom, chordCustomization } = loadPreferences();
  const simplify = effectiveProfile(simplifyLevel, simplifyCustom && getAccount().isPlus ? chordCustomization : null);
  const chords = new Set<string>();
  const add = (tabId: string, transpose: number) => {
    const tab = tabs.get(normalizeTabId(tabId));
    if (!tab) return;
    const transposed = transposeContent(tab.content, transpose, useFlats);
    parseTabContent(simplify ? simplifyContent(transposed, simplify).content : transposed).chords.forEach((c) => chords.add(c));
  };
  for (const playlist of [library.favorites, ...library.playlists]) {
    for (const entry of playlist.entries) {
      add(entry.tabId, entry.transpose);
      add(entry.tabId, loadTabSettings(normalizeTabId(entry.tabId)).transpose);
    }
  }
  for (const tabId of tagged) add(tabId, loadTabSettings(normalizeTabId(tabId)).transpose);
  return chords;
}

/** Downloads missing chord diagrams. False if it stopped early because the connection dropped. */
async function saveChords(chords: Set<string>): Promise<boolean> {
  const { instrument, tuning } = chordChoice(loadPreferences(), getAccount().isPlus);
  if (instrument === 'piano' || !tuning) return true; // piano voicings are computed, not downloaded
  const saved = await savedChordKeys();
  for (const chord of chords) {
    if (!navigator.onLine) return false;
    if (saved.has(chordKey(lookupName(chord), instrument, tuning.notes))) continue;
    await fetchChordShapes(chord, instrument, tuning.notes).catch(() => {});
  }
  return true;
}
