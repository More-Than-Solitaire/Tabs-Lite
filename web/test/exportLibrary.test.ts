import { afterEach, beforeEach, expect, it, vi } from 'vitest';

vi.mock('../src/store/library', () => ({ getLibrary: () => ({ favorites: { entries: [] }, playlists: [] }) }));
vi.mock('../src/model/playlists', () => ({ toPlaylistFile: () => ({ playlists: [] }) }));

vi.mock('../src/store/settingsBackup', () => ({ settingsForBackup: () => ({ theme: 'dark' }) }));

const { exportLibrary } = await import('../src/views/components/exportLibrary');

const link = { href: '', download: '', click: vi.fn() };
const share = vi.fn<(data: ShareData) => Promise<void>>();
const canShare = vi.fn(() => true);

beforeEach(() => {
  vi.useFakeTimers();
  link.click.mockReset();
  share.mockReset().mockResolvedValue();
  canShare.mockReset().mockReturnValue(true);
  vi.stubGlobal('document', { createElement: () => link });
  vi.stubGlobal('navigator', { standalone: true, share, canShare });
});
afterEach(() => {
  vi.runAllTimers();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

it('shares the file in the installed iOS app', async () => {
  await exportLibrary(false);
  const [file] = share.mock.calls[0][0].files!;
  expect(file.name).toMatch(/^tabslite-playlists-\d{4}-\d\d-\d\d\.json$/);
  expect(JSON.parse(await file.text())).toEqual({ playlists: [] });
  expect(link.click).not.toHaveBeenCalled();
});

it('has the settings only when asked for', async () => {
  await exportLibrary(true);
  expect(JSON.parse(await share.mock.calls[0][0].files![0].text())).toEqual({ playlists: [], settings: { theme: 'dark' } });
});

it('downloads it in browsers, also ones that can share', async () => {
  vi.stubGlobal('navigator', { share, canShare });
  await exportLibrary(false);
  expect(share).not.toHaveBeenCalled();
  expect(link.click).toHaveBeenCalledOnce();
  expect(link.download).toMatch(/\.json$/);
});

it("downloads it if iOS can't share the file, or sharing fails", async () => {
  canShare.mockReturnValue(false);
  await exportLibrary(false);
  expect(share).not.toHaveBeenCalled();
  expect(link.click).toHaveBeenCalledTimes(1);

  canShare.mockReturnValue(true);
  share.mockRejectedValue(new DOMException('', 'NotAllowedError'));
  await exportLibrary(false);
  expect(link.click).toHaveBeenCalledTimes(2);
});

it('does nothing more when the share sheet is closed', async () => {
  share.mockRejectedValue(new DOMException('', 'AbortError'));
  await exportLibrary(false);
  expect(link.click).not.toHaveBeenCalled();
});
