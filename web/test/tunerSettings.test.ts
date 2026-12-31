import { beforeEach, expect, it, vi } from 'vitest';
import type { Tuning } from '../src/model/tuner';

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
  storage.set(KEY, JSON.stringify({ a4Hz: 'high', customTunings: 'none', mode: 'Manual' }));
  const tab = await openTab();
  expect(tab((t) => t.getTunerSettings())).toEqual({ tuningId: 'guitar_standard', mode: 'Manual', a4Hz: 440, customTunings: [] });
  storage.set(KEY, 'null');
  expect((await openTab())((t) => t.getTunerSettings())).toMatchObject({ mode: 'Auto' });
});
