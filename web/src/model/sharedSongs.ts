/**
 * The songs of a playlist someone else shared, which has only their names: their tabs are downloaded once the user sorts or filters
 * by something in them, since each is a billed read. As the app's `SharedPlaylistViewModel`; keep them in step.
 */
import { parseSearchText } from './searchText';
import type { SharedEntry } from './sharedPlaylist';
import { groupOf, isTabDetail, type FilteredTab, type SongFilter } from './songFilter';
import type { SortBy } from './sortBy';
import type { Tab } from './tab';

/** Where downloading the tabs stands. After `failed` some may be downloaded. */
export type SongDetailsStatus = 'notDownloaded' | 'downloading' | 'downloaded' | 'failed';

/** What's known of the tabs in a shared playlist */
export interface SongDetails {
  status: SongDetailsStatus;
  /** The tabs that are downloaded, by ID */
  tabs: ReadonlyMap<string, Tab>;
  /** The IDs of private tabs the owner hasn't shared through the playlist, which can't be opened */
  locked: ReadonlySet<string>;
}

/** Before anything is known of the tabs */
export const NO_DETAILS: SongDetails = { status: 'notDownloaded', tabs: new Map(), locked: new Set() };

/** Where the tabs come from */
export interface SongSource {
  /** The ones among `ids` that are on this device */
  saved: (ids: string[]) => Promise<ReadonlyMap<string, Tab>>;
  /** All of `ids` that this account can read, and the ones it can't if that's known. Throws if they couldn't all be asked for. */
  download: (ids: string[]) => Promise<Pick<SongDetails, 'tabs'> & Partial<Pick<SongDetails, 'locked'>>>;
}

/** Downloads the tabs `ids` of one shared playlist, at most once, when `download` is called. */
export class SongDetailsLoader {
  /** What's known now */
  details: SongDetails = NO_DETAILS;
  private stopped = false;
  /** Settles once the saved tabs are known, which never fails */
  readonly ready: Promise<void>;

  constructor(
    private ids: string[],
    private source: SongSource,
    /** Gets what's known each time it changes */
    private onChange: (details: SongDetails) => void,
  ) {
    this.ready = source.saved(ids).then(
      (tabs) => this.set({ tabs, ...(this.hasAll(tabs) && { status: 'downloaded' as const }) }),
      () => undefined,
    );
  }

  /** Downloads the tabs, unless they are downloaded or that's under way */
  async download(): Promise<void> {
    if (this.details.status === 'downloading' || this.details.status === 'downloaded') return;
    this.set({ status: 'downloading' });
    await this.ready;
    if (this.hasAll(this.details.tabs)) return;
    try {
      this.set({ ...(await this.source.download(this.ids)), status: 'downloaded' });
    } catch {
      this.set({ status: 'failed' });
    }
  }

  /** Forgets that the download failed, once nothing needs it any more */
  forgetFailure(): void {
    if (this.details.status === 'failed') this.set({ status: 'notDownloaded' });
  }

  /** The page was left, so nothing is told any more */
  stop(): void {
    this.stopped = true;
  }

  private hasAll(tabs: ReadonlyMap<string, Tab>): boolean {
    return this.ids.every((id) => tabs.has(id));
  }

  private set(change: Partial<SongDetails>) {
    this.details = { ...this.details, ...change };
    if (!this.stopped) this.onChange(this.details);
  }
}

/** What's known of the tab of `entry`, whose ID is `id`: what's in `tabs`, under the names it was shared with, or only those */
export function tabOfEntry(entry: SharedEntry, id: string, tabs: ReadonlyMap<string, Tab>): FilteredTab {
  const tab = tabs.get(id);
  return { ...tab, id, songName: entry.songName || tab?.songName || '', artistName: entry.artistName || tab?.artistName || '' };
}

/** Whether `songs` are sorted or filtered by something that isn't in the shared playlist itself */
export function needsDetails(songs: readonly FilteredTab[], sortBy: SortBy, filter: SongFilter | null, locked: ReadonlySet<string>): boolean {
  const clauses = parseSearchText(filter?.text ?? '');
  if (sortBy === 'popularity' || clauses.some((c) => c.scope === 'lyrics') || filter?.picked.some((v) => isTabDetail(groupOf(v)))) return true;
  const readsNames = clauses.length > 0 || sortBy === 'songName' || sortBy === 'artistName';
  return readsNames && songs.some((song) => !song.songName.trim() && !locked.has(song.id));
}
