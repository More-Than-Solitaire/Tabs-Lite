import { describe, expect, it } from 'vitest';
import { plan, contentHash, type Content } from '../src/model/playlistSync';
import { parseRemoteTag, tagDocument } from '../src/model/remoteTags';
import {
  applySyncedTags,
  changeTags,
  cleanTagName,
  deleteTag,
  importTags,
  MAX_TAGGED_SONGS,
  MAX_TAGS,
  parseFileTags,
  parseTags,
  tagKey,
  tagsByTab,
  toFileTags,
  toSynced,
  updateTag,
  type SongTag,
} from '../src/model/tags';

const RED = '#E5484D';
const tag = (id: string, name: string, ...tabIds: string[]): SongTag => ({ id, name, color: RED, dateCreated: 1, entries: tabIds.map((tabId) => ({ tabId, dateAdded: 1 })) });
const none = { add: [], remove: [], create: [] };
const list = (tags: readonly SongTag[]) => tags.map((t) => `${t.id} ${t.name}: ${t.entries.map((e) => e.tabId).join()}`);

describe('names', () => {
  it('are on one line and not too long', () => {
    expect(cleanTagName('  Camp \n fire ')).toBe('Camp fire');
    expect(cleanTagName('x'.repeat(40))).toHaveLength(30);
    expect(cleanTagName('x'.repeat(29) + '🎸')).toBe('x'.repeat(29));
  });

  it("are the same whatever their case and accents, also when there's no letter in them", () => {
    expect(tagKey('Café')).toBe(tagKey(' CAFE '));
    expect(tagKey('🎸')).not.toBe(tagKey('🔥'));
  });

  it('are listed by tab in order', () => {
    const names = [...tagsByTab([tag('1', 'Slow', 'a'), tag('2', 'easy', 'a', 'b')])].map(([tabId, tags]) => [tabId, tags.map((t) => t.name)]);
    expect(names).toEqual([['a', ['easy', 'Slow']], ['b', ['easy']]]);
  });
});

describe('changing tags', () => {
  it('adds, removes and makes them for several songs at once', () => {
    const { tags, hadRoom } = changeTags([tag('1', 'Campfire', 'a'), tag('2', 'Slow', 'a', 'c')], ['a', 'b'], { add: ['1'], remove: ['2'], create: [{ name: 'Easy' }, { name: 'CAMPFIRE' }] }, 5, () => 'n');
    expect(list(tags)).toEqual(['1 Campfire: a,b', '2 Slow: c', 'n Easy: a,b']);
    expect(hadRoom).toBe(true);
  });

  it('changes nothing for a song that has them', () => {
    const tags = [tag('1', 'Campfire', 'a')];
    expect(changeTags(tags, ['a'], { ...none, add: ['1', 'gone'] }).tags).toBe(tags);
  });

  it('says when there was no room', () => {
    const full = Array.from({ length: MAX_TAGS }, (_, i) => tag(`${i}`, `Tag ${i}`));
    expect(changeTags(full, ['a'], { ...none, create: [{ name: 'One more' }] })).toEqual({ tags: full, hadRoom: false });
    const big = tag('1', 'Big', ...Array.from({ length: MAX_TAGGED_SONGS }, (_, i) => `t${i}`));
    expect(changeTags([big], ['a'], { ...none, add: ['1'] }).hadRoom).toBe(false);
  });

  it('gives a new tag its color, or one the others lack', () => {
    const create = [{ name: 'Campfire', color: '#123abc' }, { name: 'Easy' }, { name: 'Sad', color: 'blue' }];
    let id = 0;
    const { tags } = changeTags([tag('t', 'Slow')], ['a'], { ...none, create }, 5, () => `${id++}`);
    expect(tags.map((t) => t.color)).toEqual([RED, '#123ABC', '#F76B15', '#FFC53D']);
  });

  it('changes a color, except when combining tags', () => {
    const tags = [tag('1', 'Campfire', 'a'), tag('2', 'Fire', 'b')];
    expect(updateTag(tags, '1', 'Campfire', '#12A594')[0].color).toBe('#12A594');
    expect(updateTag(tags, '2', 'campfire', '#12A594').map((t) => t.color)).toEqual([RED]);
  });

  it('renames, merging into a tag of the same name', () => {
    const tags = [tag('1', 'Campfire', 'a'), tag('2', 'Fire', 'a', 'b')];
    expect(list(updateTag(tags, '2', 'Bonfire', RED))).toEqual(['1 Campfire: a', '2 Bonfire: a,b']);
    expect(list(updateTag(tags, '2', 'campfire', RED))).toEqual(['1 Campfire: a,b']);
    expect(list(updateTag(tags, '1', 'CAMPFIRE', RED))[0]).toBe('1 CAMPFIRE: a');
    expect(updateTag(tags, '1', ' ', RED)).toBe(tags);
    expect(list(deleteTag(tags, '1'))).toEqual(['2 Fire: a,b']);
  });
});

describe('the backup file', () => {
  it('is read back into the tags of the same names', () => {
    const file = JSON.parse(JSON.stringify(toFileTags([tag('1', 'Campfire', 'a', 'b'), tag('2', 'Slow')])));
    expect(file).toEqual([{ name: 'Campfire', color: RED, tabIds: ['a', 'b'] }, { name: 'Slow', color: RED, tabIds: [] }]);
    expect(list(importTags([tag('9', 'campfire', 'c')], parseFileTags(file), 5, () => 'n'))).toEqual(['9 campfire: c,a,b', 'n Slow: ']);
  });

  it('has the color of new tags, but leaves those of the ones here', () => {
    const file = parseFileTags([{ name: 'campfire', color: '#123ABC', tabIds: [] }, { name: 'Sad', color: '#123ABC', tabIds: [] }, { name: 'Easy', color: 'blue', tabIds: [] }]);
    expect(importTags([tag('9', 'Campfire')], file, 5, () => 'n').map((t) => t.color)).toEqual([RED, '#123ABC', '#F76B15']);
  });

  it("skips what it can't read", () => {
    expect(parseFileTags(undefined)).toEqual([]);
    expect(parseFileTags([{ name: ' ', tabIds: [] }, { name: 'x' }, 3, { name: 'Easy', tabIds: ['a', 1] }])).toEqual([{ name: 'Easy', tabIds: ['a'] }]);
  });
});

it('reads stored tags, whatever is there', () => {
  const tags = [tag('1', 'Campfire', 'a')];
  expect(parseTags(JSON.parse(JSON.stringify(tags)))).toEqual(tags);
  expect(parseTags({})).toEqual([]);
  expect(parseTags([null, { id: 1 }, { id: '1', name: 'x', entries: [{}] }])).toEqual([{ id: '1', name: 'x', color: '#0090FF', dateCreated: 0, entries: [] }]);
});

/** Browsers that sync with one account, as documentSync.ts does it */
class Device {
  hashes: Record<string, string> = {};
  contents: Record<string, Content> = {};
  constructor(
    readonly account: Map<string, Record<string, unknown>>,
    public tags: readonly SongTag[] = [],
  ) {}

  /** Syncs until there's nothing left to do; `during` runs between planning and applying the first time */
  sync(during?: () => void) {
    for (let round = 0; round < 10; round++) {
      const planned = this.tags.map(toSynced);
      const actions = plan(planned, [...this.account].map(([id, data]) => parseRemoteTag(id, data)), this.hashes, {}, this.contents);
      if (!actions.length) return;
      for (const a of actions) {
        if (a.kind === 'upload') this.account.set(a.syncId, tagDocument(a.playlist.dateCreated, a.playlist.content));
        if (a.kind === 'merge') this.account.set(a.syncId, tagDocument(a.dateCreated, a.merged));
        if (a.kind === 'uploadDeletion') this.account.set(a.syncId, { deleted: true });
      }
      during?.();
      during = undefined;
      const { tags, skipped } = applySyncedTags(this.tags, actions, planned);
      this.tags = tags;
      for (const a of actions) {
        if (skipped.has(a)) continue;
        const content = a.kind === 'merge' ? a.merged : a.kind === 'markSynced' ? a.content : a.kind === 'upload' || a.kind === 'applyRemote' ? a.playlist.content : null;
        if (content) {
          this.hashes[a.syncId] = contentHash(content);
          this.contents[a.syncId] = content;
        } else if (a.kind !== 'uploadDeletion') delete this.hashes[a.syncId];
      }
    }
    throw new Error('never finished syncing');
  }
  get list() {
    return this.tags.map((t) => `${t.name}: ${t.entries.map((e) => e.tabId).sort().join()}`).sort();
  }
}

describe('syncing', () => {
  it('brings tags, songs and deletions to another device', () => {
    const account = new Map();
    const phone = new Device(account, [tag('1', 'Campfire', 'b', 'a'), tag('2', 'Slow', 'a')]);
    const laptop = new Device(account);
    phone.sync();
    laptop.sync();
    expect(laptop.list).toEqual(['Campfire: a,b', 'Slow: a']);

    laptop.tags = deleteTag(changeTags(laptop.tags, ['c'], { ...none, add: ['1'] }).tags, '2');
    phone.tags = changeTags(phone.tags, ['a'], { ...none, remove: ['1'] }).tags;
    laptop.sync();
    phone.sync();
    laptop.sync();
    expect(phone.list).toEqual(['Campfire: b,c']);
    expect(laptop.list).toEqual(phone.list);
  });

  it.each([['1', '2'], ['2', '1']])('makes tags of the same name into one on every device (%s, %s)', (first, second) => {
    const account = new Map();
    const phone = new Device(account, [tag(first, 'Campfire', 'a')]);
    const laptop = new Device(account, [tag(second, 'campfire', 'b')]);
    phone.sync();
    laptop.sync();
    phone.sync();
    laptop.sync();
    for (const device of [phone, laptop]) {
      expect(device.tags.map((t) => t.id)).toEqual(['1']);
      expect(device.tags[0].entries.map((e) => e.tabId).sort()).toEqual(['a', 'b']);
    }
    expect([...account].filter(([, data]) => !data.deleted).map(([id]) => id)).toEqual(['1']);
  });

  it('brings a changed color to another device', () => {
    const account = new Map();
    const phone = new Device(account, [tag('1', 'Campfire', 'a')]);
    const laptop = new Device(account);
    phone.sync();
    laptop.sync();
    expect(laptop.tags[0].color).toBe(RED);
    laptop.tags = updateTag(laptop.tags, '1', 'Campfire', '#123ABC');
    laptop.sync();
    phone.sync();
    expect(phone.tags[0].color).toBe('#123ABC');
  });

  it('keeps an edit made while it was syncing', () => {
    const account = new Map();
    const phone = new Device(account, [tag('1', 'Campfire', 'a')]);
    const laptop = new Device(account);
    phone.sync();
    laptop.sync();
    laptop.tags = changeTags(laptop.tags, ['b'], { ...none, add: ['1'] }).tags;
    laptop.sync();
    phone.sync(() => (phone.tags = changeTags(phone.tags, ['c'], { ...none, add: ['1'] }).tags));
    expect(phone.list).toEqual(['Campfire: a,b,c']);
  });
});
