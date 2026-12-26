/** What's remembered about one history entry, to show its page as it was when the user comes back to it */
interface Entry {
  /** How far down the page was scrolled when it was left, in CSS px; undefined until then */
  scroll?: number;
  /** What the page had loaded, by the names its components gave it */
  data: Map<string, unknown>;
}

/** The scroll position and loaded data of the history entries visited last, by entry ID. */
export class EntryStore {
  private entries = new Map<string, Entry>();

  /** `limit` is how many entries are kept; the ones used longest ago are forgotten first. */
  constructor(private limit: number) {}

  /** The entry's scroll position in CSS px, or null if it isn't known. */
  scrollOf(id: string): number | null {
    return this.entries.get(id)?.scroll ?? null;
  }

  setScroll(id: string, scroll: number) {
    this.use(id).scroll = scroll;
  }

  /** What was kept as `key` for the entry, or undefined. */
  dataOf(id: string, key: string): unknown {
    return this.entries.get(id)?.data.get(key);
  }

  setData(id: string, key: string, value: unknown) {
    this.use(id).data.set(key, value);
  }

  /** Gives the entry `to` what's kept for `from`, for a page opened again. */
  copy(from: string, to: string) {
    const entry = this.entries.get(from);
    if (entry) Object.assign(this.use(to), { scroll: entry.scroll, data: new Map(entry.data) });
  }

  /** The scroll positions as JSON, for `restoreScrolls` after a reload. The data isn't included. */
  scrollsJson(): string {
    return JSON.stringify([...this.entries].flatMap(([id, { scroll }]) => (scroll === undefined ? [] : [[id, scroll]])));
  }

  /** Takes back the scroll positions from `scrollsJson`; anything else is ignored. */
  restoreScrolls(json: string | null) {
    try {
      const saved: unknown = JSON.parse(json ?? '[]');
      if (!Array.isArray(saved)) return;
      for (const item of saved) {
        if (Array.isArray(item) && typeof item[0] === 'string' && Number.isFinite(item[1])) this.setScroll(item[0], item[1]);
      }
    } catch {
      // not ours, or cut short: pages open at the top
    }
  }

  private use(id: string): Entry {
    const entry = this.entries.get(id) ?? { data: new Map() };
    this.entries.delete(id);
    this.entries.set(id, entry);
    for (const oldest of this.entries.keys()) {
      if (this.entries.size <= this.limit) break;
      this.entries.delete(oldest);
    }
    return entry;
  }
}
