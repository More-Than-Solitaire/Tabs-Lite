import { isIosApp } from '../../store/install';

/** What became of a file given to the user */
export type SaveResult = 'shared' | 'downloaded' | 'cancelled';

/** Gives the user `file`: with the share sheet on phones and tablets that can share it, otherwise as a download. */
export async function saveFile(file: File): Promise<SaveResult> {
  // computers can share files too, but there a download is what's expected
  const sharesFirst = isIosApp() || matchMedia('(pointer: coarse)').matches;
  if (sharesFirst && navigator.canShare?.({ files: [file] })) {
    try {
      await navigator.share({ files: [file] });
      return 'shared';
    } catch (e) {
      if ((e as { name?: string }).name === 'AbortError') return 'cancelled';
      // Chrome only shares the kinds of file it knows, which ChordPro isn't, and says so only now
    }
  }
  const url = URL.createObjectURL(file);
  const link = document.createElement('a');
  link.href = url;
  link.download = file.name;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  return 'downloaded';
}
