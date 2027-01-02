import { beforeEach, describe, expect, it } from 'vitest';
import {
  canPickFolder,
  failedText,
  folderImporter,
  foundText,
  resultText,
  songsOf,
  UNKNOWN_ARTIST,
  type FolderImporter,
  type FolderImportState,
  type PickedFile,
} from '../src/model/folderImport';
import type { NewTabFields } from '../src/model/newTab';

// Ported from the app's FolderImportTest, FolderImporterTest and ImportFolderDialogTest. A browser reads the folder itself, so there's
// no folder that can't be read.

/** A plain text tab with chords */
const CHORDS = 'Am      G\nSome lyrics\n';
/** A plain text tab with tablature */
const TABLATURE = 'e|---0---3---|\nB|---1---0---|\nG|---0---0---|\nD|---2---0---|\nA|---3---2---|\nE|-------3---|\n';

interface FakeSong {
  songId: string;
  songName: string;
  artistName: string;
}

/** What the fake server and library hold */
let uid: string | null;
let online: boolean;
let songs: FakeSong[];
/** Songs search doesn't find, as they wait for review */
let pendingSongs: FakeSong[];
let artists: Map<string, string>;
let tabs: { id: string; songId: string; fields: NewTabFields; form: string }[];
let playlists: { id: string; title: string; tabIds: string[] }[];
let reported: unknown[];
let ended: FolderImportState[];
/** Makes saving a tab fail with this */
let createTabError: Error | null;
/** Called as each file is read */
let onRead: (name: string) => void;
let importer: FolderImporter;

const file = (path: string, text: string): PickedFile => {
  const name = path.split('/').at(-1)!;
  return {
    name,
    size: new TextEncoder().encode(text).length,
    webkitRelativePath: path.includes('/') ? path : '',
    text: async () => {
      onRead(name);
      return text;
    },
  };
};

const connected = <T>(answer: () => T): Promise<T> => (online ? Promise.resolve(answer()) : Promise.reject(new TypeError('Failed to fetch')));
const allSongs = () => [...songs, ...pendingSongs];
const songOf = (tabId: string) => allSongs().find((s) => s.songId === tabs.find((t) => t.id === tabId)?.songId)!;
const songsIn = (title: string) => playlists.find((p) => p.title === title)?.tabIds.map((id) => songOf(id).songName);
const tabsOf = (songName: string) => tabs.filter((t) => songOf(t.id).songName === songName);
const run = async (...files: PickedFile[]) => {
  importer.choose(files);
  expect(importer.state.get().stage).toBe('ready');
  await importer.start();
  return importer.state.get();
};

beforeEach(() => {
  uid = 'me';
  online = true;
  songs = [];
  pendingSongs = [];
  artists = new Map();
  tabs = [];
  playlists = [];
  reported = [];
  ended = [];
  createTabError = null;
  onRead = () => {};
  importer = folderImporter({
    uid: () => uid,
    findSongs: (query) => connected(() => songs.filter((s) => query.toLowerCase().includes(s.songName.toLowerCase()))),
    findSongsNamed: (name) => connected(() => allSongs().filter((s) => s.songName === name)),
    findArtistId: (name) => connected(() => artists.get(name) ?? null),
    createArtist: (name) =>
      connected(() => {
        artists.set(name, `artist${artists.size}`);
        return artists.get(name)!;
      }),
    createSong: (songName, _, artistName) =>
      connected(() => {
        const songId = `new${pendingSongs.length}`;
        pendingSongs.push({ songId, songName, artistName });
        return songId;
      }),
    createTab: (songId, fields, form) =>
      connected(() => {
        if (createTabError) throw createTabError;
        const id = `tab${tabs.length}`;
        tabs.push({ id, songId, fields, form });
        return id;
      }),
    playlistTitles: () => playlists.map((p) => p.title),
    createPlaylist: (title) => {
      playlists.push({ id: `playlist${playlists.length}`, title, tabIds: [] });
      return playlists.at(-1)!.id;
    },
    addToPlaylist: (id, tabId) => void playlists.find((p) => p.id === id)!.tabIds.push(tabId),
    isOffline: () => !online,
    report: (e) => void reported.push(e),
    onFinished: (state) => void ended.push(state),
  });
});

describe('folderImporter', () => {
  it('makes a playlist of private tabs from the folder', async () => {
    const result = await run(
      file('Campfire/2 - Creep - Radiohead.txt', CHORDS),
      file('Campfire/10 - Wonderwall - Oasis.txt', CHORDS),
      file('Campfire/1 - Zombie - The Cranberries.txt', TABLATURE),
    );

    expect(result).toMatchObject({ stage: 'finished', importedCount: 3, failedFiles: [] });
    expect(songsIn('Campfire')).toEqual(['Zombie', 'Creep', 'Wonderwall']);
    const creep = tabsOf('Creep')[0];
    expect(songOf(creep.id).artistName).toBe('Radiohead');
    expect(creep.form).toBe('Chords');
    expect(creep.fields).toMatchObject({ versionDescription: '', difficulty: 'novice', capo: 0 });
    expect(tabsOf('Zombie')[0].form).toBe('Tabs');
    expect(ended).toEqual([result]);
  });

  it('sends nothing before the user confirms', async () => {
    importer.choose([file('Campfire/Creep - Radiohead.txt', CHORDS), file('Campfire/cover.jpg', '')]);
    expect(importer.state.get()).toMatchObject({ fileCount: 1, skippedCount: 1 });

    importer.close();
    await importer.start();

    expect(importer.state.get().stage).toBe('idle');
    expect(allSongs()).toEqual([]);
  });

  it('uses a song in the catalog whichever way round the file names it', async () => {
    songs = [{ songId: 'online', songName: 'Creep', artistName: 'Radiohead' }];

    await run(file('Gig/Radiohead - Creep.txt', CHORDS), file('Gig/creep.cho', `{title: CREEP}\n${CHORDS}`));

    expect(tabs.map((t) => t.songId)).toEqual(['online', 'online']);
    expect(pendingSongs).toEqual([]);
  });

  it('uses a song that waits for review, which search does not find', async () => {
    pendingSongs = [{ songId: 'waiting', songName: 'Creep', artistName: 'Radiohead' }];

    await run(file('Gig/Creep - Radiohead.txt', CHORDS));

    expect(tabs[0].songId).toBe('waiting');
  });

  it('does not guess between songs of the same name', async () => {
    songs = [
      { songId: 'a', songName: 'Hello', artistName: 'Adele' },
      { songId: 'b', songName: 'Hello', artistName: 'Lionel Richie' },
    ];

    await run(file('Gig/Hello.txt', CHORDS));

    expect(songOf(tabs[0].id).artistName).toBe(UNKNOWN_ARTIST);
  });

  it('shares a new song between its versions', async () => {
    await run(file('Gig/Tune.txt', CHORDS), file('Gig/Tune.cho', CHORDS));

    expect(tabsOf('Tune')).toHaveLength(2);
    expect(pendingSongs).toEqual([{ songId: 'new0', songName: 'Tune', artistName: UNKNOWN_ARTIST }]);
  });

  it('includes subfolders after the folder itself', async () => {
    await run(
      file('Gig/Encore/Creep.txt', CHORDS),
      file('Gig/.trash/Deleted.txt', CHORDS),
      file('Gig/Zombie.txt', CHORDS),
      file('Gig/1/2/3/4/5/Deep.txt', CHORDS),
      file('Gig/1/2/3/4/5/6/Deeper.txt', CHORDS),
    );

    expect(songsIn('Gig')).toEqual(['Zombie', 'Deep', 'Creep']);
  });

  it('skips files that are not tabs and lists unreadable ones', async () => {
    const gone: PickedFile = { ...file('Gig/gone.txt', CHORDS), text: () => Promise.reject(new DOMException('', 'NotReadableError')) };
    const result = await run(
      file('Gig/Creep.txt', CHORDS),
      file('Gig/readme.txt', 'Songs for Friday'),
      file('Gig/binary.txt', 'a\0b'),
      file('Gig/empty.txt', ' \n'),
      file('Gig/huge.txt', CHORDS.repeat(30_000)),
      file('Gig/score.pdf', '%PDF'),
      gone,
    );

    expect(result).toMatchObject({ importedCount: 1, skippedCount: 2, failedFiles: ['binary.txt', 'empty.txt', 'gone.txt', 'huge.txt'] });
    expect(result.doneCount).toBe(result.fileCount);
    expect(songsIn('Gig')).toEqual(['Creep']);
    expect(reported).toEqual([]);
  });

  it('makes no playlist from a folder without tabs', async () => {
    const result = await run(file('Photos/a.jpg', ''));

    expect(result).toMatchObject({ stage: 'ready', fileCount: 0 });
    expect(playlists).toEqual([]);
  });

  it('leaves a playlist with the folder’s name alone', async () => {
    playlists = [{ id: 'mine', title: 'Gig', tabIds: [] }];

    const result = await run(file('Gig/Creep.txt', CHORDS));

    expect(result.name).toBe('Gig (2)');
    expect(songsIn('Gig')).toEqual([]);
    expect(songsIn('Gig (2)')).toEqual(['Creep']);
  });

  it('keeps what is imported when stopped', async () => {
    onRead = (name) => name === '2.txt' && importer.cancel();

    const result = await run(file('Gig/1.txt', CHORDS), file('Gig/2.txt', CHORDS), file('Gig/3.txt', CHORDS));

    expect(result).toMatchObject({ stage: 'finished', isCancelled: true, importedCount: 2, fileCount: 3, doneCount: 2 });
    expect(songsIn('Gig')).toHaveLength(2);
  });

  it('ends when the user signs out', async () => {
    onRead = () => (uid = null);

    const result = await run(file('Gig/1.txt', CHORDS), file('Gig/2.txt', CHORDS));

    expect(result).toMatchObject({ stage: 'finished', fileCount: 2, doneCount: 1 });
  });

  it('ends without internet and leaves no playlist', async () => {
    online = false;

    const result = await run(file('Gig/1.txt', CHORDS), file('Gig/2.txt', CHORDS));

    expect(result).toMatchObject({ stage: 'finished', isOffline: true, importedCount: 0, doneCount: 0, failedFiles: [], playlistId: null });
    expect(playlists).toEqual([]);
  });

  it('imports nothing signed out', async () => {
    uid = null;

    const result = await run(file('Gig/Creep.txt', CHORDS));

    expect(result.stage).toBe('ready');
    expect(allSongs()).toEqual([]);
  });

  it('reports what the server refuses, and goes on', async () => {
    createTabError = new Error('refused');
    onRead = (name) => name === '2.txt' && (createTabError = null);

    const result = await run(file('Gig/1.txt', CHORDS), file('Gig/2.txt', CHORDS));

    expect(result).toMatchObject({ importedCount: 1, failedFiles: ['1.txt'] });
    expect(reported).toHaveLength(1);
  });

  it('puts files picked one by one in a playlist of its own', async () => {
    const result = await run(file('10.txt', CHORDS), file('9.txt', CHORDS));

    expect(result).toMatchObject({ name: 'Imported', isFolder: false });
    expect(songsIn('Imported')).toEqual(['9', '10']);
  });

  it('keeps running when other files are chosen or it is closed', async () => {
    onRead = () => {
      importer.choose([]);
      importer.close();
    };

    expect(await run(file('Gig/1.txt', CHORDS))).toMatchObject({ stage: 'finished', importedCount: 1 });
  });
});

describe('songsOf', () => {
  it('puts the song a file names before its file name', () => {
    expect(songsOf({ title: 'Creep', artist: 'Radiohead' }, 'Other - Song.cho')).toEqual([{ title: 'Creep', artist: 'Radiohead' }]);
  });

  it('takes the artist a file leaves out from its name', () => {
    expect(songsOf({ title: 'Creep', artist: null }, 'Radiohead - creep.cho')).toEqual([{ title: 'Creep', artist: 'Radiohead' }]);
    expect(songsOf({ title: 'Creep', artist: null }, 'other - name.cho')).toEqual([{ title: 'Creep', artist: null }]);
  });

  it('takes the file name as the song when the file does not say', () => {
    expect(songsOf(null, 'Creep - Radiohead.txt')).toEqual([
      { title: 'Creep', artist: 'Radiohead' },
      { title: 'Radiohead', artist: 'Creep' },
    ]);
  });
});

describe('what the dialog says', () => {
  const state = (changes: Partial<FolderImportState>): FolderImportState => ({ ...importer.state.get(), name: 'Gig', isFolder: true, ...changes });

  it('says the tabs are private before importing', () => {
    const text = foundText(state({ fileCount: 3, skippedCount: 1 }));
    expect(text[0]).toBe('3 tab files in “Gig”.');
    expect(text[1]).toContain('private tabs, which only you can see');
    expect(text[2]).toBe('1 other file isn’t a tab, so it’s skipped.');
  });

  it('names the playlist for files picked one by one', () => {
    const text = foundText(state({ name: 'Imported', isFolder: false, fileCount: 1 }));
    expect(text[0]).toBe('1 tab file.');
    expect(text[1]).toContain('a new playlist called “Imported”.');
  });

  it('says there is nothing to import', () => {
    expect(foundText(state({ name: 'Photos', skippedCount: 9 }))).toEqual([expect.stringContaining('No tab files found in “Photos”.')]);
  });

  it('says how it went', () => {
    expect(resultText(state({ fileCount: 3, doneCount: 3, importedCount: 2, failedFiles: ['Creep.txt'] }))).toEqual(['Imported 2 tabs into the playlist “Gig”.']);
    expect(resultText(state({ fileCount: 3, doneCount: 1, isOffline: true }))).toEqual([
      'No tabs were imported.',
      'The import ended early because the internet connection was lost.',
      '2 files weren’t imported.',
    ]);
    expect(failedText(1)).toBe('1 file couldn’t be imported:');
  });
});

describe('canPickFolder', () => {
  const android = (browser: string) => `Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) ${browser} Mobile Safari/537.36`;
  const iphone = (os: string, browser: string) => `Mozilla/5.0 (iPhone; CPU iPhone OS ${os} like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) ${browser} Mobile/15E148 Safari/604.1`;

  it('can on computers whose browser has the property', () => {
    const chrome = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/100.0.0.0 Safari/537.36';
    expect(canPickFolder(chrome, false, true)).toBe(true);
    expect(canPickFolder(chrome, false, false)).toBe(false);
  });

  it('can on Android from Chrome 132 and Firefox 142', () => {
    expect(canPickFolder(android('Chrome/131.0.0.0'), false, true)).toBe(false);
    expect(canPickFolder(android('Chrome/132.0.0.0'), false, true)).toBe(true);
    expect(canPickFolder(android('SamsungBrowser/29.0 Chrome/136.0.0.0'), false, true)).toBe(false);
    const firefox = (version: number) => `Mozilla/5.0 (Android 15; Mobile; rv:${version}.0) Gecko/${version}.0 Firefox/${version}.0`;
    expect(canPickFolder(firefox(141), false, true)).toBe(false);
    expect(canPickFolder(firefox(142), false, true)).toBe(true);
  });

  it('can on iPhones and iPads from iOS 18.4', () => {
    expect(canPickFolder(iphone('18_3', 'Version/18.3'), true, true)).toBe(false);
    expect(canPickFolder(iphone('18_4', 'Version/18.4'), true, true)).toBe(true);
    // newer versions stop telling the system's
    expect(canPickFolder(iphone('18_3', 'Version/26.0'), true, true)).toBe(true);
    expect(canPickFolder(iphone('17_7', 'CriOS/140.0'), true, true)).toBe(false);
    const ipad = (version: string) => `Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/${version} Safari/605.1.15`;
    expect(canPickFolder(ipad('17.6'), true, true)).toBe(false);
    expect(canPickFolder(ipad('18.5'), true, true)).toBe(true);
  });
});
