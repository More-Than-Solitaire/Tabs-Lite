/**
 * Imports the tab files in a folder, or several picked files, as the user's private tabs, into a new playlist named after the folder.
 * They're never submitted for review. Ported from the app's `FolderImporter.kt`: test/folderImport.test.ts has the same cases as
 * `FolderImportTest` and `FolderImporterTest`.
 */
import { MAX_CAPO, STANDARD_TUNING, type NewTabFields } from './newTab';
import { EmptyTabFileError, formOfTab, readTabFile, songOfTabFile, type TabFileSong } from './tabFile';
import { compareNames, isTabFile, songsNamedBy, unusedName } from './tabFileNames';
import { createStore, type Store } from '../store/state';

/** Where importing a folder of tab files stands */
export interface FolderImportState {
  /** Nothing is being imported; the files are counted, and the user hasn't confirmed yet; importing them; done, or ended early */
  stage: 'idle' | 'ready' | 'running' | 'finished';
  /** The folder's name, or once there's a playlist, the playlist's title */
  name: string;
  /** Whether `name` is a folder's, rather than made up for files picked one by one */
  isFolder: boolean;
  /** How many tab files there are */
  fileCount: number;
  /** How many of the files aren't tabs: other kinds of files, and text without chords or tablature */
  skippedCount: number;
  /** How many of `fileCount` have been read, whether or not they could be imported */
  doneCount: number;
  /** How many tabs were added to the playlist */
  importedCount: number;
  /** The names of the tab files that couldn't be imported */
  failedFiles: string[];
  /** The user stopped the import, which ends after the file it's on */
  isCancelled: boolean;
  /** The import ended early because the server couldn't be reached */
  isOffline: boolean;
  /** The new playlist, or null while no tab has been added */
  playlistId: string | null;
}

const IDLE: FolderImportState = {
  stage: 'idle',
  name: '',
  isFolder: false,
  fileCount: 0,
  skippedCount: 0,
  doneCount: 0,
  importedCount: 0,
  failedFiles: [],
  isCancelled: false,
  isOffline: false,
  playlistId: null,
};

/** A file the user picked; the browser's `File` is one */
export type PickedFile = Pick<File, 'name' | 'size' | 'text'> & { webkitRelativePath?: string };

/** A song found in the catalog */
interface FoundSong {
  songId: string;
  songName: string;
  artistName: string;
}

/** What an import reads and writes besides the files */
export interface FolderImportServices {
  /** The account the tabs are saved in, or null while signed out */
  uid: () => string | null;
  /** The first page of songs a search for `query` finds */
  findSongs: (query: string) => Promise<FoundSong[]>;
  /** Songs named exactly `songName`, also ones waiting for review, which search leaves out */
  findSongsNamed: (songName: string) => Promise<FoundSong[]>;
  /** The ID of the artist with exactly this name, or null if there isn't one */
  findArtistId: (name: string) => Promise<string | null>;
  /** Adds an artist, and returns their ID */
  createArtist: (name: string) => Promise<string>;
  /** Adds a song without a genre, or finds the one with the same name and artist, and returns its ID */
  createSong: (name: string, artistId: string, artistName: string) => Promise<string>;
  /** Saves a private tab and returns its ID */
  createTab: (songId: string, fields: NewTabFields, form: 'Chords' | 'Tabs') => Promise<string>;
  /** The titles of the user's playlists */
  playlistTitles: () => string[];
  /** Makes a playlist and returns its ID */
  createPlaylist: (title: string) => string;
  /** Adds a tab to the end of a playlist */
  addToPlaylist: (playlistId: string, tabId: string) => void;
  /** Whether a failure is for lack of a connection */
  isOffline: (error: unknown) => boolean;
  /** Reports an unexpected failure */
  report: (error: unknown) => void;
  /** Called when an import ends, with how it went */
  onFinished: (ended: FolderImportState) => void;
}

/** How deep subfolders are looked in */
const MAX_DEPTH = 5;
/** A bigger file isn't a tab, and wouldn't fit in a server document, which holds 1 MiB */
const MAX_FILE_BYTES = 500_000;
/** The longest song or artist name the server takes */
const MAX_NAME_LENGTH = 300;
/** The artist of a new song whose file doesn't name one, since a song needs an artist */
export const UNKNOWN_ARTIST = 'Unknown Artist';
/** The playlist's title if the folder's name isn't known */
const UNNAMED_FOLDER = 'Imported';

/** A file that can't be read as a tab */
class UnreadableFileError extends Error {}

/** A file's path as its folders and name, from inside the folder picked; just its name if it was picked itself */
function pathInFolder(file: PickedFile): string[] {
  const path = (file.webkitRelativePath ?? '').split('/').filter(Boolean);
  return path.length > 1 ? path.slice(1) : [file.name];
}

/** The files of each folder by name, and then those in each of its subfolders; hidden files and folders are left out */
function inOrder(files: readonly PickedFile[]): PickedFile[] {
  return files
    .map((file) => ({ file, path: pathInFolder(file) }))
    .filter(({ path }) => path.length <= MAX_DEPTH + 1 && !path.some((name) => name.startsWith('.')))
    .sort((a, b) => comparePaths(a.path, b.path))
    .map(({ file }) => file);
}

function comparePaths(a: string[], b: string[]): number {
  for (let i = 0; ; i++) {
    const aIsFile = i === a.length - 1;
    const bIsFile = i === b.length - 1;
    if (aIsFile !== bIsFile) return aIsFile ? -1 : 1;
    const order = compareNames(a[i], b[i]);
    if (order || aIsFile) return order;
  }
}

/** `name` for comparing names that differ only in case, spaces or the kind of apostrophe */
const normalize = (name: string): string => name.trim().toLowerCase().replaceAll('’', "'");

/** The same for names of the same song */
const songKey = (song: TabFileSong): string => `${normalize(song.title)}\n${normalize(song.artist ?? '')}`;

/**
 * The songs a file may be of, likeliest first: the one it names itself (`song`), with the artist from the file's name if it doesn't
 * say, or else what `fileName` says
 */
export function songsOf(song: TabFileSong | null, fileName: string): TabFileSong[] {
  const named = songsNamedBy(fileName);
  if (!song) return named.length ? named : [{ title: fileName, artist: null }];
  if (song.artist !== null) return [song];
  return [{ ...song, artist: named.find((n) => normalize(n.title) === normalize(song.title))?.artist ?? null }];
}

/** The ID of the only song in `found` that `song` names, or null if there's none or it could be several */
function match(song: TabFileSong, found: readonly FoundSong[]): string | null {
  const ids = new Set(
    found
      .filter((f) => normalize(f.songName) === normalize(song.title) && (song.artist === null || normalize(f.artistName) === normalize(song.artist)))
      .map((f) => f.songId),
  );
  return ids.size === 1 ? [...ids][0] : null;
}

/** An import the page starts, stops and shows. There's one, which carries on when the page that started it is left. */
export interface FolderImporter {
  state: Store<FolderImportState>;
  /** Counts the tab files among `picked`, for the user to confirm; does nothing during an import */
  choose: (picked: readonly PickedFile[]) => void;
  /** Imports the files last chosen, if there are any and someone is signed in. Resolves when it ends. */
  start: () => Promise<void>;
  /** Ends the import after the file it's on, keeping what's imported so far */
  cancel: () => void;
  /** The user closed what was found or how the import went, so it isn't shown again; does nothing during an import */
  close: () => void;
}

export function folderImporter(services: FolderImportServices): FolderImporter {
  const state = createStore(IDLE);
  /** The files `state` counts, in the order they're imported */
  let files: PickedFile[] = [];
  const change = (changes: Partial<FolderImportState>) => state.set({ ...state.get(), ...changes });

  const choose = (picked: readonly PickedFile[]) => {
    if (state.get().stage === 'running') return;
    const found = inOrder(picked);
    files = found.filter((f) => isTabFile(f.name));
    const folder = picked.map((f) => (f.webkitRelativePath ?? '').split('/').filter(Boolean)).find((path) => path.length > 1)?.[0].trim();
    state.set({ ...IDLE, stage: 'ready', name: folder || UNNAMED_FOLDER, isFolder: !!folder, fileCount: files.length, skippedCount: found.length - files.length });
  };

  const start = async () => {
    const uid = services.uid();
    if (!uid || !files.length || state.get().stage !== 'ready') return;
    change({ stage: 'running' });
    await importAll(uid);
    files = [];
    change({ stage: 'finished' });
    services.onFinished(state.get());
  };

  /** One file at a time, so the playlist has them in order and the server isn't flooded */
  const importAll = async (uid: string) => {
    /** The IDs of the songs found or created so far, by `songKey`, so versions of a song share it */
    const songIds = new Map<string, string>();
    for (const file of files) {
      // signing out ends it too: the rest would go to no account, or to someone else's
      if (services.uid() !== uid) change({ isCancelled: true });
      if (state.get().isCancelled) return;
      try {
        const tabId = await importFile(file, songIds);
        const { doneCount, importedCount, skippedCount } = state.get();
        if (tabId === null) change({ doneCount: doneCount + 1, skippedCount: skippedCount + 1 });
        else {
          services.addToPlaylist(playlist(), tabId);
          change({ doneCount: doneCount + 1, importedCount: importedCount + 1 });
        }
      } catch (e) {
        if (!(e instanceof UnreadableFileError)) {
          if (services.isOffline(e)) return change({ isOffline: true });
          services.report(e);
        }
        const { doneCount, failedFiles } = state.get();
        change({ doneCount: doneCount + 1, failedFiles: [...failedFiles, file.name] });
      }
    }
  };

  /** The playlist's ID. It's made with the first tab, so an import that fails leaves no empty one. */
  const playlist = (): string => {
    const { playlistId, name } = state.get();
    if (playlistId) return playlistId;
    const title = unusedName(name, services.playlistTitles());
    const created = services.createPlaylist(title);
    change({ name: title, playlistId: created });
    return created;
  };

  /** Saves `file`'s tab and returns its ID, or null if the file isn't a tab after all */
  const importFile = async (file: PickedFile, songIds: Map<string, string>): Promise<string | null> => {
    if (file.size > MAX_FILE_BYTES) throw new UnreadableFileError('too big');
    const text = await file.text().catch(() => {
      throw new UnreadableFileError("couldn't be opened");
    });
    // a binary file with a text file's name
    if (text.includes('\0')) throw new UnreadableFileError('not text');
    const song = songOfTabFile(text);
    const imported = read(text);
    // a text file with neither chords nor tablature is a readme, say, unless it names a song (lyrics in ChordPro)
    const form = formOfTab(imported.content) ?? (song ? 'Chords' : null);
    if (!form) return null;
    const songId = await findOrCreateSong(songsOf(song, file.name), songIds);
    const { capo } = imported;
    // what a file doesn't say is left as the app's defaults
    const fields: NewTabFields = {
      content: imported.content,
      versionDescription: '',
      difficulty: 'novice',
      tuning: STANDARD_TUNING,
      capo: capo !== null && capo >= 0 && capo <= MAX_CAPO ? capo : 0,
    };
    return services.createTab(songId, fields, form);
  };

  /** The ID of the song that's one of `candidates` (likeliest first), created as the first of them if there's none */
  const findOrCreateSong = async (candidates: TabFileSong[], songIds: Map<string, string>): Promise<string> => {
    for (const song of candidates) {
      const known = songIds.get(songKey(song));
      if (known) return known;
    }
    const id = (await findSong(candidates)) ?? (await createSong(candidates[0]));
    songIds.set(songKey(candidates[0]), id);
    return id;
  };

  /** The ID of the song in the catalog that's one of `candidates`, or null */
  const findSong = async (candidates: TabFileSong[]): Promise<string | null> => {
    // the candidates have the same words, so one search finds them all
    const { title, artist } = candidates[0];
    const found = await services.findSongs([title, artist].filter(Boolean).join(' '));
    for (const song of candidates) {
      const id = match(song, found);
      if (id) return id;
    }
    for (const song of candidates) {
      const id = match(song, await services.findSongsNamed(song.title));
      if (id) return id;
    }
    return null;
  };

  /** Adds `song` to the catalog, where it waits for review and search doesn't show it, and returns its ID */
  const createSong = async (song: TabFileSong): Promise<string> => {
    const artist = (song.artist ?? UNKNOWN_ARTIST).slice(0, MAX_NAME_LENGTH);
    const artistId = (await services.findArtistId(artist)) ?? (await services.createArtist(artist));
    return services.createSong(song.title.slice(0, MAX_NAME_LENGTH), artistId, artist);
  };

  return {
    state,
    choose,
    start,
    cancel: () => state.get().stage === 'running' && change({ isCancelled: true }),
    close: () => {
      if (state.get().stage === 'running') return;
      files = [];
      state.set(IDLE);
    },
  };
}

/** The tab in `text`; throws `UnreadableFileError` if it's empty */
function read(text: string) {
  try {
    return readTabFile(text);
  } catch (e) {
    throw e instanceof EmptyTabFileError ? new UnreadableFileError('empty') : e;
  }
}

const plural = (count: number, one: string, many: string): string => (count === 1 ? one : many);

/** What files can be imported, for someone who picked none */
const FORMATS = 'You can import ChordPro (.cho, .pro, .crd), Ultimate Guitar and plain text (.txt) files.';

/** How many files were or will be left out because they aren't tabs, or nothing for none */
const skippedText = (count: number): string[] =>
  count ? [plural(count, `${count} other file isn’t a tab, so it’s skipped.`, `${count} other files aren’t tabs, so they’re skipped.`)] : [];

/** What was found and what importing it does, as paragraphs, or that there's nothing to import */
export function foundText({ name, isFolder, fileCount, skippedCount }: FolderImportState): string[] {
  if (!fileCount) return [`No tab files found${isFolder ? ` in “${name}”` : ''}. ${FORMATS}`];
  return [
    `${fileCount} tab ${plural(fileCount, 'file', 'files')}${isFolder ? ` in “${name}”` : ''}.`,
    `They’ll be saved to your account as private tabs, which only you can see, and added to a new playlist ${isFolder ? 'named after the folder' : `called “${name}”`}. If Tabs Lite doesn’t have a song yet, its title and artist are added to the song catalog, but not your tab.`,
    ...skippedText(skippedCount),
  ];
}

/** How the import went, as paragraphs, apart from the files that failed */
export function resultText({ name, importedCount, isOffline, fileCount, doneCount, skippedCount }: FolderImportState): string[] {
  const notRead = fileCount - doneCount;
  return [
    importedCount ? `Imported ${importedCount} ${plural(importedCount, 'tab', 'tabs')} into the playlist “${name}”.` : 'No tabs were imported.',
    ...(isOffline ? ['The import ended early because the internet connection was lost.'] : []),
    ...(notRead ? [plural(notRead, `${notRead} file wasn’t imported.`, `${notRead} files weren’t imported.`)] : []),
    ...skippedText(skippedCount),
  ];
}

/** What's above the names of the files that couldn't be imported */
export const failedText = (count: number): string => `${count} ${plural(count, 'file', 'files')} couldn’t be imported:`;

/** The first versions of phone browsers whose picker can choose a folder; older ones have the property, but pick files or crash */
const CHROME_ANDROID = 132;
const FIREFOX_ANDROID = 142;
const IOS = 18.4;

/**
 * Whether a file input with `webkitdirectory` picks a folder in this browser. `hasProperty` is whether inputs have it, which is
 * enough to know on computers. A phone's browser that isn't known to pick folders counts as one that doesn't.
 */
export function canPickFolder(userAgent: string, isIos: boolean, hasProperty: boolean): boolean {
  if (!hasProperty) return false;
  const version = (pattern: RegExp): number => {
    const found = pattern.exec(userAgent);
    return found ? Number(found[1]) + Number(found[2] ?? 0) / 10 : 0;
  };
  // Safari no longer tells the system's real version, but its own, which is the same. iPads only tell that.
  if (isIos) return Math.max(version(/ OS (\d+)_(\d)/), version(/Version\/(\d+)\.(\d)/)) >= IOS;
  if (!/Android/.test(userAgent)) return true;
  // Samsung's browser isn't known to
  if (/SamsungBrowser/.test(userAgent)) return false;
  return version(/Chrome\/(\d+)/) >= CHROME_ANDROID || version(/Firefox\/(\d+)/) >= FIREFOX_ANDROID;
}
