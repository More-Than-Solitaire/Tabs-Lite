/** A stand-in for Firebase and the backend in app-test.mjs: accounts, Firestore's REST API and the callable functions, as far as the app uses them. */
import { randomBytes } from 'node:crypto';

const DOCUMENTS = 'projects/tabslite/databases/(default)/documents/';
const YEAR_MS = 365 * 24 * 60 * 60 * 1000;

/** An empty project; `answer` handles requests, and the rest is what a test looks at or changes */
export function fakeFirebase() {
  /** Accounts by email: {uid, password} */
  const accounts = new Map();
  /** Documents by path: {fields, updateTime} */
  const documents = new Map();
  /** Transactions linked with linkRokuPurchase */
  const linked = [];
  let clock = 0;

  const write = (path, fields) => documents.set(path, { fields, updateTime: new Date(Date.UTC(2026, 0, 1) + ++clock).toISOString() });
  const uidOf = (headers) => /^Bearer id-(.+)$/.exec(headers.authorization ?? '')?.[1];
  const failure = (status, message, name = message) => ({ status, body: { error: { code: status, message, status: name } } });
  const session = (email, uid) => ({ status: 200, body: { localId: uid, email, idToken: `id-${uid}`, refreshToken: `refresh-${uid}`, expiresIn: '3600' } });

  function auth(method, body) {
    const account = accounts.get(body.email);
    switch (method) {
      case 'signInWithPassword':
        return account?.password === body.password ? session(body.email, account.uid) : failure(400, 'INVALID_LOGIN_CREDENTIALS');
      case 'signUp':
        if (account) return failure(400, 'EMAIL_EXISTS');
        accounts.set(body.email, { uid: `u${accounts.size + 1}`, password: body.password });
        return session(body.email, accounts.get(body.email).uid);
      case 'lookup':
        return { status: 200, body: { users: [...accounts].filter(([, a]) => `id-${a.uid}` === body.idToken).map(([email]) => ({ email })) } };
      default:
        return { status: 200, body: {} };
    }
  }

  /** Whether the rules let `uid` read the document at `path` */
  const mayRead = (uid, path) => path.includes(`/${uid}`) || !documents.has(path) || documents.get(path).fields.ownerUid?.stringValue === uid;
  const isPro = (uid) => documents.get(`entitlements/${uid}`)?.fields.active.booleanValue === true;

  function commit(uid, writes) {
    if (!isPro(uid)) return failure(403, 'Missing or insufficient permissions.', 'PERMISSION_DENIED');
    for (const { update, currentDocument } of writes) {
      if (!update) continue;
      const now = documents.get(update.name.slice(DOCUMENTS.length));
      if (currentDocument?.exists === false && now) return failure(409, 'exists', 'ALREADY_EXISTS');
      if (currentDocument?.exists === true && !now) return failure(404, 'missing', 'NOT_FOUND');
      if (currentDocument?.updateTime && currentDocument.updateTime !== now?.updateTime) return failure(400, 'changed', 'FAILED_PRECONDITION');
    }
    for (const { update, updateMask, transform, delete: deleted } of writes) {
      if (deleted) {
        documents.delete(deleted.slice(DOCUMENTS.length));
        continue;
      }
      if (transform) {
        const path = transform.document.slice(DOCUMENTS.length);
        const fields = { ...documents.get(path).fields };
        for (const { fieldPath, appendMissingElements: add, removeAllFromArray: remove } of transform.fieldTransforms) {
          const text = (values) => (values ?? []).map((v) => v.stringValue);
          const before = text(fields[fieldPath]?.arrayValue?.values);
          const after = add ? [...before, ...text(add.values)] : before.filter((v) => !text(remove?.values).includes(v));
          if (add || remove) fields[fieldPath] = { arrayValue: { values: after.map((stringValue) => ({ stringValue })) } };
        }
        write(path, fields);
        continue;
      }
      const path = update.name.slice(DOCUMENTS.length);
      const fields = updateMask ? { ...documents.get(path)?.fields } : {};
      for (const name of updateMask?.fieldPaths ?? Object.keys(update.fields)) {
        if (!(name in update.fields)) throw new Error(`the write to ${path} doesn't have ${name}`);
        fields[name] = update.fields[name];
      }
      write(path, fields);
    }
    return { status: 200, body: {} };
  }

  function call(name, uid, { data }) {
    if (name === 'linkRokuPurchase') {
      linked.push(data.transactionId);
      write(`entitlements/${uid}`, {
        active: { booleanValue: true },
        expiresAt: { timestampValue: new Date(Date.now() + YEAR_MS).toISOString() },
        sources: { mapValue: { fields: { roku: { mapValue: { fields: {} } } } } },
      });
    } else if (name === 'rateTab') write(`ratings/${uid}/tabs/${data.tabId}`, { stars: { integerValue: String(data.stars) } });
    else if (name === 'deleteAccount') for (const [email, account] of accounts) if (account.uid === uid) accounts.delete(email);
    return { status: 200, body: { result: {} } };
  }

  return {
    accounts,
    linked,
    write,
    /** A new playlist document ID */
    newId: () => randomBytes(16).toString('hex'),
    /** The paths of the documents below `path` */
    below: (path) => [...documents.keys()].filter((p) => p.startsWith(`${path}/`)),
    /** The ID of the playlist titled `title` */
    idOf: (title) => [...documents].find(([path, d]) => path.startsWith('playlists/') && d.fields.title?.stringValue === title)[0].split('/')[1],
    /** The fields of the document at `path`, or undefined */
    fields: (path) => documents.get(path)?.fields,
    /** The entries of the playlist titled `title`, as "tab ID+transposition", or null if there's none */
    playlist(title) {
      const found = [...documents].find(([path, d]) => path.startsWith('playlists/') && d.fields.title?.stringValue === title && !d.fields.deleted.booleanValue);
      return found ? (found[1].fields.entries.arrayValue.values ?? []).map(({ mapValue: { fields: f } }) => `${f.tabId.stringValue}+${f.transpose.integerValue}`) : null;
    },
    /** The answer to a request below /firebase, as {status, body} */
    answer(path, headers, body) {
      const { pathname } = new URL(path, 'http://localhost');
      const uid = uidOf(headers);
      const method = /^\/auth\/accounts:(\w+)$/.exec(pathname)?.[1];
      if (method) return auth(method, JSON.parse(body));
      if (pathname === '/token') {
        const id = new URLSearchParams(body).get('refresh_token').slice('refresh-'.length);
        if (![...accounts.values()].some((a) => a.uid === id)) return failure(400, 'USER_NOT_FOUND');
        return { status: 200, body: { id_token: `id-${id}`, refresh_token: `refresh-${id}`, user_id: id, expires_in: '3600' } };
      }
      if (!uid) return failure(401, 'UNAUTHENTICATED');
      if (pathname.startsWith('/functions/')) return call(pathname.slice('/functions/'.length), uid, JSON.parse(body));
      if (pathname === '/firestore:commit') return commit(uid, JSON.parse(body).writes);
      if (pathname === '/firestore:runQuery') {
        const mine = [...documents].filter(([p, d]) => p.startsWith('playlists/') && d.fields.ownerUid?.stringValue === uid && d.fields.deleted?.booleanValue === false);
        return { status: 200, body: [...mine.map(([p, d]) => ({ document: { name: DOCUMENTS + p, ...d } })), { readTime: 'now' }] };
      }
      const parent = /^\/firestore\/(.+):runQuery$/.exec(pathname)?.[1];
      if (parent) {
        // the app only compares dates here, which compare as text
        const { from, where } = JSON.parse(body).structuredQuery;
        const { field, value } = where.fieldFilter;
        const wanted = Object.values(value)[0];
        const found = [...documents].filter(([p, d]) => {
          const has = d.fields[field.fieldPath] && Object.values(d.fields[field.fieldPath])[0];
          return p.startsWith(`${parent}/${from[0].collectionId}/`) && (where.fieldFilter.op === 'EQUAL' ? has === wanted : has > wanted);
        });
        return { status: 200, body: [...found.map(([p, d]) => ({ document: { name: DOCUMENTS + p, ...d } })), { readTime: 'now' }] };
      }
      const name = pathname.slice('/firestore/'.length);
      if (!mayRead(uid, name)) return failure(403, 'PERMISSION_DENIED');
      const found = documents.get(name);
      return found ? { status: 200, body: { name: DOCUMENTS + name, ...found } } : failure(404, 'NOT_FOUND');
    },
  };
}
