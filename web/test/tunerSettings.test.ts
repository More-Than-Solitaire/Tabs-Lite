import { beforeEach, expect, it, vi } from 'vitest';
import { currentTuning, favoriteTunings, GUITAR_STANDARD, isAvailable, presetById, type Tuning } from '../src/model/tuner';

const KEY = 'tabslite:tuner';
type StorageListener = (event: { key: string }) => void;
let storage: Map<string, string>;
/** The `storage` listeners of each open tab */
let tabs: StorageListener[][];
/** The tab whose code is running, which gets no `storage` event for its own changes */
let active: StorageListener[];

beforeEach(() => {
  storage = new Map();
  tabs = [];
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => {
      storage.set(key, value);
      tabs.filter((t) => t !== active).forEach((t) => t.forEach((l) => l({ key })));
    },
  });
});

/** Opens the site in another browser tab. Returns a function that runs something in it, with its own copy of the settings' module. */
async function openTab() {
  const listeners: StorageListener[] = [];
  tabs.push(listeners);
  vi.stubGlobal('window', { addEventListener: (type: string, l: StorageListener) => type === 'storage' && listeners.push(l) });
  vi.resetModules();
  const tuner = await import('../src/store/tuner');
  return <T>(run: (module: typeof tuner) => T): T => {
    active = listeners;
    return run(tuner);
  };
}

const dropC: Tuning = { id: 'custom_1', name: 'Drop C', instrument: 'Guitar', strings: [36, 43, 48, 53, 57, 62], isPlus: true, isCustom: true };

it('keeps a custom tuning added in one tab when another changes a setting', async () => {
  const first = await openTab();
  const second = await openTab();
  first((t) => t.getTunerSettings());
  second((t) => t.getTunerSettings());

  first((t) => t.updateTunerSettings((s) => t.withCustomTuning(s, dropC)));
  second((t) => t.updateTunerSettings((s) => ({ ...s, mode: 'Manual' })));

  for (const tab of [first, second, await openTab()]) {
    expect(tab((t) => t.customTunings(t.getTunerSettings()).map((c) => c.name))).toEqual(['Drop C']);
    expect(tab((t) => t.getTunerSettings())).toMatchObject({ mode: 'Manual', tuningId: 'custom_1' });
  }
});

it('takes the defaults for settings it can’t use', async () => {
  storage.set(KEY, JSON.stringify({ a4Hz: 'high', customTunings: 'none', mode: 'Manual', favoriteTuningIds: 'none', haptics: 'maybe' }));
  const tab = await openTab();
  expect(tab((t) => t.getTunerSettings())).toEqual({
    tuningId: 'guitar_standard',
    mode: 'Manual',
    a4Hz: 440,
    customTunings: [],
    favoriteTuningIds: [],
    haptics: true,
  });
  storage.set(KEY, 'null');
  expect((await openTab())((t) => t.getTunerSettings())).toMatchObject({ mode: 'Auto' });
});

it('keeps settings stored before there were favorites and vibration', async () => {
  const before = { tuningId: 'custom_1', mode: 'Chromatic', a4Hz: 432, customTunings: [{ id: 'custom_1', instrument: 'Guitar', name: 'Drop C', strings: dropC.strings }] };
  storage.set(KEY, JSON.stringify(before));
  const tab = await openTab();
  expect(tab((t) => t.getTunerSettings())).toEqual({ ...before, favoriteTuningIds: [], haptics: true });
});

it('leaves out stars that are not IDs, and repeated ones', async () => {
  storage.set(KEY, JSON.stringify({ favoriteTuningIds: ['bass_drop_d', 3, null, 'bass_drop_d', 'guitar_standard'] }));
  expect((await openTab())((t) => t.getTunerSettings().favoriteTuningIds)).toEqual(['bass_drop_d', 'guitar_standard']);
});

// Ported from the app's TunerTest; keep them in step.

const twelveString = presetById('guitar12_standard')!;

/** The tunings the tuner offers, as `TunerPage` works them out */
const offered = (t: typeof import('../src/store/tuner'), isPlus: boolean) => {
  const settings = t.getTunerSettings();
  return favoriteTunings(settings.favoriteTuningIds, t.customTunings(settings)).filter((f) => isAvailable(f, isPlus));
};

it('offers starred tunings of any instrument, in the order they were starred', async () => {
  const tab = await openTab();
  const star = (id: string) => tab((t) => t.updateTunerSettings((s) => t.withFavoriteToggled(s, id)));
  star(GUITAR_STANDARD.id);
  star(twelveString.id);
  expect(tab((t) => offered(t, false))).toEqual([GUITAR_STANDARD, twelveString]);

  star(GUITAR_STANDARD.id);
  expect(tab((t) => offered(t, false))).toEqual([twelveString]);
});

it('only offers starred Pro tunings with Pro', async () => {
  const tab = await openTab();
  tab((t) => t.updateTunerSettings((s) => t.withFavoriteToggled(s, 'guitar_half_step_down')));
  expect(tab((t) => offered(t, true)).map((f) => f.id)).toEqual(['guitar_half_step_down']);
  expect(tab((t) => offered(t, false))).toEqual([]);
});

it('takes the star from a deleted tuning until it is put back where it was', async () => {
  const tab = await openTab();
  for (const name of ['First', 'Second', 'Third']) {
    tab((t) => t.updateTunerSettings((s) => t.withCustomTuning(s, { ...dropC, id: name, name })));
  }
  const second: Tuning = { ...dropC, id: 'Second', name: 'Second' };
  for (const id of [second.id, twelveString.id]) tab((t) => t.updateTunerSettings((s) => t.withFavoriteToggled(s, id)));
  tab((t) => t.updateTunerSettings((s) => ({ ...s, tuningId: second.id })));
  const before = tab((t) => t.getTunerSettings());

  const deleted = tab((t) => t.updateTunerSettings((s) => t.withoutCustomTuning(s, second)));
  expect(deleted.customTunings.map((c) => c.name)).toEqual(['First', 'Third']);
  expect(deleted.favoriteTuningIds).toEqual([twelveString.id]);
  expect(deleted.tuningId).toBe('guitar_standard');

  const undo = () => tab((t) => t.updateTunerSettings((s) => t.withTuningRestored(s, second, before)));
  expect(undo()).toEqual(before);
  expect(undo()).toEqual(before); // only once
});

it('keeps the instrument when the chosen tuning is deleted after Pro ended', async () => {
  const tab = await openTab();
  const mine: Tuning = { ...presetById('ukulele_low_g')!, id: 'custom_2', name: 'Mine', isCustom: true };
  tab((t) => t.updateTunerSettings((s) => t.withCustomTuning(s, mine)));
  const { tuningId } = tab((t) => t.updateTunerSettings((s) => t.withoutCustomTuning(s, mine)));
  expect(currentTuning(tuningId, [], false).id).toBe('ukulele_standard');
});
