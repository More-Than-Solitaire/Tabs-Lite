import { doc, getDoc, runTransaction, serverTimestamp, type DocumentData } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { errorCode } from '../model/errors';
import { FAVORITES_ID, newPlaylistId } from '../model/playlists';
import {
  changedSince,
  changesLocal,
  contentHash,
  parseSyncState,
  plan,
  switchAccount,
  writtenHash,
  type Action,
  type Content,
  type LocalPlaylist,
  type RemotePlaylist,
  type SyncState,
} from '../model/playlistSync';
import { getAccount, subscribeAccount, type AccountState } from './account';
import { proFeatureInUse } from './proMetrics';

/**
 * Keeps documents in this browser in sync with a signed-in Pro account's, using the same reconciliation as the app's DocumentSyncer: it
 * listens to the account's documents, and syncs when they change and a moment after each local change. `account/sync.ts` has it for
 * playlists, tags and saved searches.
 */

const LOCAL_CHANGE_DEBOUNCE_MS = 1500;
/** How often to try again after the listener or a sync failed, while the page is visible (and when it regains focus). */
const RETRY_MS = 60_000;

/** What's synced, and how it's kept here and in the account. `A` is what `open` finds out about the account. */
export interface SyncedKind<A> {
  /** What messages in the console call it */
  name: string;
  /** Where localStorage keeps what's remembered between syncs */
  stateKey: string;
  /** Finds out what's needed to sync with the account */
  open: (uid: string) => Promise<A>;
  /** The account's collection */
  collection: (uid: string) => string;
  /** The ID here of a document of the account */
  toLocalId: (account: A, documentId: string) => string;
  /** The account's document of an ID here */
  toRemoteId: (account: A, syncId: string) => string;
  /**
   * Calls `onDocs` with the account's live documents by ID, now and whenever one changes, or with null while there's no connection.
   * `onError` means it has stopped. Resolves with a function that stops it.
   */
  listen: (uid: string, onDocs: (docs: Map<string, DocumentData> | null) => void, onError: (e: unknown) => void) => Promise<() => void>;
  /** What's here now */
  local: () => LocalPlaylist[];
  /** Reads what's here from storage again */
  reloadLocal: () => void;
  /** Calls `listener` when what's here changes */
  subscribeLocal: (listener: () => void) => void;
  /**
   * Makes the changes of `actions`, planned from `planned`, to what's here. Returns the ones it left out as what's here had changed, and whether
   * that left something for another sync.
   */
  applyLocal: (actions: Action[], planned: LocalPlaylist[]) => { skipped?: ReadonlySet<Action>; syncAgain?: boolean };
  /** Gives what's here other IDs, by the current ones */
  renameLocal: (ids: Record<string, string>) => void;
  /** Reads a document of the account */
  parse: (syncId: string, data: Record<string, unknown>) => RemotePlaylist;
  /** The fields to merge into the account's document, which is `existing` now, without `updatedAt` */
  document: (uid: string, dateCreated: number, content: Content, existing: Record<string, unknown> | undefined) => Promise<Record<string, unknown>> | Record<string, unknown>;
  /** The fields that delete the account's document, or null for one that can't be deleted */
  tombstone: (uid: string, syncId: string) => Record<string, unknown> | null;
  /** The content as it's compared, for merging, which may leave it in another order */
  normalized?: (content: Content) => Content;
  /**
   * The content, by ID, of what every browser and device starts with. It keeps its ID in every account and counts as synced from the start,
   * so changing or deleting it on one device isn't a conflict on another, and deleting it before signing in deletes it from the account.
   */
  startsWith?: Readonly<Record<string, Content>>;
  /** Called after a sync with the account's live documents as they are then */
  onSynced?: (uid: string, docs: Map<string, DocumentData>) => void;
}

export type SyncStatus = { kind: 'off' } | { kind: 'syncing' } | { kind: 'synced'; at: number } | { kind: 'error'; message: string };

const NO_CONNECTION: SyncStatus = { kind: 'error', message: "Couldn't sync. Check your connection." };

function syncError(e: unknown): SyncStatus {
  return errorCode(e) === 'permission-denied' ? { kind: 'error', message: "This account can't sync right now (is Pro active?)." } : NO_CONNECTION;
}

/** Listening to one account's documents, from when it starts until the account changes or it fails. */
interface Session {
  uid: string;
  /** Stops listening, once it has started */
  stop: Promise<() => void>;
  /** The account's documents as the server has them now, by ID, or null while that isn't known */
  docs: Map<string, DocumentData> | null;
}

/** The account's copy of a document changed since the sync was planned, so it's merged by the next one. */
class ConflictError extends Error {}

/** Syncing one kind of document */
export class DocumentSync<A> {
  /** How syncing is going */
  status: SyncStatus = { kind: 'off' };
  private session: Session | null = null;
  /**
   * The content the signed-in account refused to save, as its hash by sync ID (DELETION for a
   * deletion), so it isn't written again until it changes or the page reloads
   */
  private rejected: { uid: string; hashes: Record<string, string> } = { uid: '', hashes: {} };
  private activeUid: string | null = null;
  private running: Promise<void> = Promise.resolve();
  private debounce: ReturnType<typeof setTimeout> | undefined;
  /** Set while sync itself changes what's here, so the change doesn't start another sync */
  private applyingRemote = false;

  constructor(
    private readonly kind: SyncedKind<A>,
    /** Called when `status` changes */
    private readonly onStatus: () => void,
  ) {}

  /** Syncs from now on, whenever a Pro account is signed in */
  start() {
    subscribeAccount((account) => this.onAccount(account));
    this.onAccount(getAccount());

    this.kind.subscribeLocal(() => {
      if (!this.activeUid || this.applyingRemote) return;
      clearTimeout(this.debounce);
      this.debounce = setTimeout(() => this.request(), LOCAL_CHANGE_DEBOUNCE_MS);
    });
    const retry = () => {
      if (!this.session || this.status.kind === 'error') void this.request();
    };
    window.addEventListener('focus', retry);
    setInterval(() => document.visibilityState === 'visible' && retry(), RETRY_MS);
  }

  /** Runs a sync now (queued behind any sync in progress), or starts listening again if that had failed. */
  request(): Promise<void> {
    const uid = this.activeUid;
    if (!uid) return Promise.resolve();
    if (!this.session) this.connect(uid); // syncs once the documents have loaded
    this.running = this.running.then(() => (this.activeUid === uid ? this.syncOnce(uid) : undefined));
    return this.running;
  }

  private setStatus(s: SyncStatus) {
    this.status = s;
    this.onStatus();
  }

  private onAccount(account: AccountState) {
    const uid = account.user && account.isPlus ? account.user.uid : null;
    if (uid === this.activeUid) return;
    this.activeUid = uid;
    this.disconnect();
    if (uid) this.connect(uid);
    else this.setStatus({ kind: 'off' });
  }

  /** Starts listening to the account's documents, which syncs once they've loaded and whenever they change. */
  private connect(uid: string) {
    this.setStatus({ kind: 'syncing' });
    const onDocs = (docs: Map<string, DocumentData> | null) => {
      if (this.session !== started) return;
      started.docs = docs;
      if (docs) void this.request();
      else this.setStatus(NO_CONNECTION);
    };
    const onError = (e: unknown) => {
      if (this.session !== started) return;
      console.warn(`Listening to ${this.kind.name}s failed`, e);
      this.disconnect();
      this.setStatus(syncError(e));
    };
    const stop = this.kind.listen(uid, onDocs, onError);
    const started: Session = { uid, stop, docs: null };
    this.session = started;
    stop.catch(onError);
  }

  private disconnect() {
    const stopping = this.session;
    this.session = null;
    stopping?.stop.then((stop) => stop()).catch(() => {});
  }

  private async syncOnce(uid: string) {
    const { kind } = this;
    const current = this.session;
    if (!current?.docs) return; // not known yet, or offline: it syncs when they arrive
    this.setStatus({ kind: 'syncing' });
    try {
      // in step with the stored sync state: something missing from an outdated copy would look deleted here
      kind.reloadLocal();
      const saved = this.readState();
      const state = saved?.uid === uid ? saved : this.switchToAccount(uid, saved);
      const account = await kind.open(uid);
      const serverDocs = current.docs;
      if (this.session !== current || !serverDocs) return; // signed out or offline meanwhile
      const remoteDocs = new Map([...serverDocs].map(([id, data]) => [kind.toLocalId(account, id), data]));
      const local = kind.local();
      // the listener only has live documents: read the ones here it doesn't list, which are tombstones (deleted on
      // another device) or have no document (not uploaded yet, so they're uploaded)
      const unlisted = await this.readUnlisted(uid, local.map((p) => p.syncId).filter((id) => !remoteDocs.has(id)), account);
      if (this.session !== current) return;
      unlisted.forEach((data, id) => remoteDocs.set(id, data));
      const remote = [...remoteDocs].map(([id, data]) => kind.parse(id, data));
      if (this.rejected.uid !== uid) this.rejected = { uid, hashes: {} };
      const { startsWith = {} } = kind;
      const hashes = { ...Object.fromEntries(Object.entries(startsWith).map(([id, content]) => [id, contentHash(content)])), ...state.hashes };
      const actions = plan(local, remote, hashes, this.rejected.hashes, { ...startsWith, ...state.contents }).map((a) =>
        a.kind === 'merge' && kind.normalized ? { ...a, merged: kind.normalized(a.merged) } : a,
      );

      const { written, failure, syncAgain } = await this.carryOut(actions, local, uid, account, remoteDocs, state);
      state.lastSynced = Date.now();
      this.saveState(state);
      // the listener may take a moment to show this browser's own writes
      if (current.docs === serverDocs) current.docs = new Map([...serverDocs, ...[...written].map(([id, data]) => [id, { ...serverDocs.get(id), ...data }] as const)]);
      const docs = new Map([...serverDocs].map(([id, data]) => [id, { ...data, ...written.get(id) }]));
      written.forEach((data, id) => docs.has(id) || docs.set(id, data));
      kind.onSynced?.(uid, docs);
      if (failure) throw failure.error;
      if (this.session === current) this.setStatus({ kind: 'synced', at: state.lastSynced });
      if (syncAgain) void this.request();
    } catch (e) {
      if (this.session !== current) return; // it failed because it was stopped
      console.warn(`${this.kind.name} sync failed`, e);
      this.setStatus(syncError(e));
    }
  }

  /**
   * The account's documents of `syncIds` (IDs here), read one by one: those that exist, by ID here. Usually
   * there are none or a few: new ones, and ones just deleted elsewhere.
   */
  private async readUnlisted(uid: string, syncIds: string[], account: A): Promise<Map<string, DocumentData>> {
    const found = await Promise.all(
      syncIds.map(async (id) => {
        const snapshot = await getDoc(doc(db, this.kind.collection(uid), this.kind.toRemoteId(account, id)));
        return snapshot.exists() ? ([id, snapshot.data()] as const) : null;
      }),
    );
    return new Map(found.filter((entry) => entry !== null));
  }

  /** Writes `fields` to the account's document `id`, unless its content there is no longer `existing`'s (undefined: no document). */
  private async write(uid: string, id: string, fields: DocumentData, existing: DocumentData | undefined): Promise<void> {
    const contentIn = (data: DocumentData | undefined) => {
      const parsed = data && this.kind.parse(id, data);
      return parsed && `${parsed.deleted} ${contentHash(parsed.content)}`;
    };
    const ref = doc(db, this.kind.collection(uid), id);
    await runTransaction(db, async (transaction) => {
      if (contentIn((await transaction.get(ref)).data()) !== contentIn(existing)) throw new ConflictError();
      transaction.set(ref, { ...fields, updatedAt: serverTimestamp() }, { merge: true });
    });
  }

  /**
   * Carries out `actions`, planned from `local`: writes them to the account, applies them here, and
   * records in `state` and `rejected` where that leaves each document. Returns the fields written, by
   * document ID, the first write that failed, and whether another sync is needed.
   */
  private async carryOut(
    actions: Action[],
    local: LocalPlaylist[],
    uid: string,
    account: A,
    remoteDocs: Map<string, DocumentData>,
    state: SyncState,
  ): Promise<{ written: Map<string, DocumentData>; failure?: { error: unknown }; syncAgain: boolean }> {
    const writes: { action: Action; remoteId: string; data: DocumentData; failed: Promise<{ error: unknown } | null> }[] = [];
    for (const action of actions) {
      const data = await this.remoteWrite(uid, action, remoteDocs.get(action.syncId));
      if (!data) continue;
      const remoteId = this.kind.toRemoteId(account, action.syncId);
      // caught at once, so a refusal isn't reported as unhandled while the other writes are started
      const failed = this.write(uid, remoteId, data, remoteDocs.get(action.syncId)).then(
        () => null,
        (error: unknown) => ({ error }),
      );
      writes.push({ action, remoteId, data, failed });
    }
    // A refused write (Pro may have just ended) leaves the sync state as it was, so the
    // next sync sees this browser's change as unsent, and still has the base to merge against.
    const written = new Map<string, DocumentData>();
    const unsynced = new Set<Action>();
    const notApplied = new Set<Action>();
    let failure: { error: unknown } | undefined;
    for (const { action, remoteId, data, failed } of writes) {
      const refusal = await failed;
      if (!refusal) {
        delete this.rejected.hashes[action.syncId];
        written.set(remoteId, data);
        continue;
      }
      unsynced.add(action);
      const denied = errorCode(refusal.error) === 'permission-denied';
      // unless it was only denied, what it was planned from may be out of date
      if (!denied) notApplied.add(action);
      // after a conflict, the listener brings the new copy, which starts the next sync
      if (!(refusal.error instanceof ConflictError)) failure ??= refusal;
      const hash = writtenHash(action);
      if (hash !== null && denied) this.rejected.hashes[action.syncId] = hash;
    }

    // Something edited while the network work above was awaited is left as it is, and so is its sync
    // state: the edit starts another sync, which merges it.
    const edited = changedSince(local, this.kind.local());
    for (const action of actions) if (changesLocal(action) && edited.has(action.syncId)) notApplied.add(action);
    const { skipped, syncAgain = false } = this.fromSync(() => this.kind.applyLocal(actions.filter((a) => !notApplied.has(a)), local));
    skipped?.forEach((action) => notApplied.add(action));
    if (actions.some((a) => changesLocal(a) && !notApplied.has(a))) proFeatureInUse('sync');
    for (const action of actions) if (!notApplied.has(action) && !unsynced.has(action)) updateHashes(state, action);
    return { written, failure, syncAgain };
  }

  /** Changes what's here without it counting as a local edit, which would start another sync. */
  private fromSync<T>(change: () => T): T {
    this.applyingRemote = true;
    try {
      return change();
    } finally {
      this.applyingRemote = false;
    }
  }

  /** The fields to merge into the account's document for an action, or null if none. `existing` is the document as it is now. */
  private async remoteWrite(uid: string, action: Action, existing: Record<string, unknown> | undefined): Promise<Record<string, unknown> | null> {
    switch (action.kind) {
      case 'upload':
        return this.kind.document(uid, action.playlist.dateCreated, action.playlist.content, existing);
      case 'merge':
        return this.kind.document(uid, action.dateCreated, action.merged, existing);
      case 'uploadDeletion':
        return this.kind.tombstone(uid, action.syncId);
      case 'applyRemote':
      case 'deleteLocal':
      case 'markSynced':
      case 'forget':
        return null;
    }
  }

  private readState(): SyncState | null {
    try {
      return parseSyncState(JSON.parse(localStorage.getItem(this.kind.stateKey) ?? 'null'));
    } catch {
      return null; // corrupt or disabled storage
    }
  }

  private saveState(state: SyncState) {
    try {
      localStorage.setItem(this.kind.stateKey, JSON.stringify(state));
    } catch {
      // storage full or disabled
    }
  }

  /**
   * Starts syncing with `uid` where `previous`, another account's sync state (or none), was the last
   * here, and returns the state to sync from. What's here is merged into this account as the
   * app does it (see switchAccount in model/playlistSync.ts): it gets this account's IDs (the old
   * IDs are the previous account's documents, which this account can't write), the ones it had when
   * it last synced here or new ones, and the previous account's sync state is kept for when it
   * returns, so switching accounts and back doesn't duplicate anything.
   */
  private switchToAccount(uid: string, previous: SyncState | null): SyncState {
    if (!previous) {
      const fresh = { uid, hashes: {} };
      this.saveState(fresh);
      return fresh;
    }

    const current = Object.entries(previous.hashes).map(([syncId, hash]) => ({ syncId, hash, content: previous.contents?.[syncId] }));
    const others = { ...previous.saved };
    const returning = others[uid] ?? [];
    delete others[uid];
    const change = switchAccount(
      this.kind
        .local()
        .map((p) => p.syncId)
        .filter((id) => id !== FAVORITES_ID && !this.kind.startsWith?.[id]),
      current,
      returning,
      newPlaylistId,
    );
    const renamed = (id: string | null) => (id !== null ? (change.renames[id] ?? id) : null);
    for (const [account, states] of Object.entries(others)) others[account] = states.map((s) => ({ ...s, localSyncId: renamed(s.localSyncId) }));
    others[previous.uid] = change.saved;

    this.fromSync(() => this.kind.renameLocal(change.renames));
    const state: SyncState = {
      uid,
      hashes: Object.fromEntries(change.syncStates.map((s) => [s.syncId, s.hash])),
      contents: Object.fromEntries(change.syncStates.flatMap((s) => (s.content ? [[s.syncId, s.content]] : []))),
      saved: others,
    };
    this.saveState(state);
    return state;
  }
}

/** Records in `state` where a carried out action leaves its document */
function updateHashes(state: SyncState, action: Action) {
  const synced = (content: Content) => {
    state.hashes[action.syncId] = contentHash(content);
    state.contents = { ...state.contents, [action.syncId]: content };
  };
  switch (action.kind) {
    case 'upload':
    case 'applyRemote':
      synced(action.playlist.content);
      break;
    case 'merge':
      synced(action.merged);
      break;
    case 'markSynced':
      synced(action.content);
      break;
    case 'uploadDeletion':
      // kept until the account has the tombstone, then forgotten
      break;
    case 'deleteLocal':
    case 'forget':
      delete state.hashes[action.syncId];
      if (state.contents) delete state.contents[action.syncId];
      break;
  }
}
