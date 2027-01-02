import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { saveFile } from '../src/views/components/saveFile';

const link = { href: '', download: '', click: vi.fn() };
const share = vi.fn<(data: ShareData) => Promise<void>>();
const canShare = vi.fn(() => true);
const file = new File(['{title: Song}'], 'Song.cho');
/** Whether the device is used by touch */
let touch = true;

beforeEach(() => {
  vi.useFakeTimers();
  touch = true;
  link.click.mockReset();
  share.mockReset().mockResolvedValue();
  canShare.mockReset().mockReturnValue(true);
  vi.stubGlobal('document', { createElement: () => link });
  vi.stubGlobal('navigator', { share, canShare });
  vi.stubGlobal('matchMedia', () => ({ matches: touch }));
});
afterEach(() => {
  vi.runAllTimers();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

it('shares a file on phones and tablets', async () => {
  expect(await saveFile(file)).toBe('shared');
  expect(share).toHaveBeenCalledWith({ files: [file] });
  expect(link.click).not.toHaveBeenCalled();
});

it('downloads it on computers', async () => {
  touch = false;
  expect(await saveFile(file)).toBe('downloaded');
  expect(share).not.toHaveBeenCalled();
  expect(link.download).toBe('Song.cho');
});

it("downloads it if it can't be shared", async () => {
  canShare.mockReturnValue(false);
  expect(await saveFile(file)).toBe('downloaded');
  canShare.mockReturnValue(true);
  share.mockRejectedValue(new DOMException('', 'NotAllowedError'));
  expect(await saveFile(file)).toBe('downloaded');
  expect(link.click).toHaveBeenCalledTimes(2);
});

it('does nothing more when the share sheet is closed', async () => {
  share.mockRejectedValue(new DOMException('', 'AbortError'));
  expect(await saveFile(file)).toBe('cancelled');
  expect(link.click).not.toHaveBeenCalled();
});
