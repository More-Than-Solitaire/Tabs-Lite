/**
 * Runs the whole app in the simulator against fixtures.mjs, pressing the remote's buttons, and checks what it asks the API
 * for, what it saves and that nothing fails. Saves a screenshot of each step in out/.
 */
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { availableParallelism } from 'node:os';
import { join } from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';
import { fakeFirebase } from './firebase.mjs';
import { answer } from './fixtures.mjs';
import { appFiles, brs, DEVICE, ROOT } from './simulator.mjs';

const { createCanvas } = createRequire(createRequire(import.meta.url).resolve('brs-node'))('canvas');
const out = join(ROOT, 'out');
mkdirSync(out, { recursive: true });

/** What to run, by the name to run one alone: `node scripts/app-test.mjs search` */
const scenarios = new Map();
const scenario = (name, steps) => scenarios.set(name, steps);

/** The remote's buttons, by the simulator's codes */
const KEYS = { back: 0, up: 2, down: 3, left: 4, right: 5, OK: 6, replay: 7, rewind: 8, fastforward: 9, options: 10, play: 13 };
/** What the simulator adds to a button's code when it's let go */
const RELEASED = 100;
/** How long a request or a redraw may take, in ms */
const TIMEOUT_MS = 30_000;
/** The longest to wait for the screen to stop changing, in ms */
const SETTLE_MS = 2_000;
/** The longest the app may take to read a button, in ms */
const READ_MS = 5_000;

/** What the app is changed to talk to in a test, by file: this computer in place of the internet, and Roku Pay's test mode */
const testVersion = (host) => ({
  'source/lib/Api.brs': (text) => text.replace('https://tabslite.com/api/v1', host),
  'source/lib/Config.brs': (text) =>
    text
      .replace('return ""', 'return "test-key"')
      .replace('https://identitytoolkit.googleapis.com/v1', `${host}/firebase/auth`)
      .replace('https://securetoken.googleapis.com/v1/token', `${host}/firebase/token`)
      .replace('"https://firestore.googleapis.com/v1/" + DatabaseName() + "/documents"', `"${host}/firebase/firestore"`)
      .replace('https://us-central1-tabslite.cloudfunctions.net', `${host}/firebase/functions`),
  // typing with a remote takes long, so dialogs open with something typed
  'source/lib/Dialogs.brs': (text) =>
    text.replace('dialog.text = text', `dialog.text = text\n    if text = "" then dialog.text = "Setlist"\n    if domain = "password" then dialog.text = "${PASSWORD}"`),
  'components/account/AccountManager.brs': (text) => text.replace('m.commands = []', 'm.commands = []\n    m.store.fakeServer = true'),
});
/** The email address Roku Pay's test mode shares */
const EMAIL = 'john.doe@email.com';
/** The password dialogs open with */
const PASSWORD = 'correct horse';

const product = '<code>tabslite_pro_yearly</code><name>Tabs Lite Pro</name><cost>$8.99</cost><productType>YearlySub</productType>';
const order = '<result><status>1</status><order><id>o1</id><items><orderItem><code>tabslite_pro_yearly</code><purchaseId>t1</purchaseId><qty>1</qty></orderItem></items></order></result>';
/** What Roku Pay's test mode sells, and answers to an order */
const ROKU_PAY = {
  'csfake/GetCatalog.xml': `<result><status>1</status><products><product>${product}</product></products></result>`,
  'csfake/GetPurchases.xml': '<result><status>1</status><products></products></result>',
  'csfake/PlaceOrder.xml': order,
  'csfake/CheckOrder.xml': order,
};

/** Runs the app until `steps` is done, with `deepLink` as its launch parameters */
async function run(name, { deepLink = {}, online = () => true, firebase = fakeFirebase(), startingWith = {} }, steps) {
  const requests = [];
  const problems = [];
  let output = '';
  let frame = null;
  let registry = {};
  const server = createServer(async (request, response) => {
    const sent = Buffer.concat(await request.toArray()).toString('utf8');
    requests.push(decodeURIComponent(request.url));
    const reply = () => (request.url.startsWith('/firebase') ? firebase.answer(request.url.slice('/firebase'.length), request.headers, sent) : answer(request.url));
    const { status, body } = online() ? reply() : { status: 500, body: { error: 'down' } };
    response.writeHead(status, { 'Content-Type': 'application/json' }).end(JSON.stringify(body));
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));

  const api = `http://127.0.0.1:${server.address().port}`;
  const files = appFiles(testVersion(api));
  for (const [path, text] of Object.entries(ROKU_PAY)) files.set(path, new Blob([text]));
  const saved = new Map(Object.entries(startingWith));
  const payload = await brs.createPayloadFromFileMap(files, { ...DEVICE, registry: saved }, new Map(Object.entries(deepLink)));
  payload.extensions = [brs.SupportedExtension.SceneGraph];
  payload.device.extensions = new Map([[brs.SupportedExtension.SceneGraph, 'brs-sg.node.js']]);
  const buffer = new SharedArrayBuffer(Int32Array.BYTES_PER_ELEMENT * (brs.DataBufferIndex + brs.DataBufferSize));
  const control = new Int32Array(buffer).fill(-1);

  brs.subscribeHost(name, (event, data) => {
    if (event === 'frame') frame = data;
    else if (event === 'registry') registry = Object.fromEntries(data.current ?? data);
    else if (event === 'message' && typeof data === 'string') {
      output += `${data}\n`;
      if (/^(error|warning),/.test(data)) problems.push(data);
    } else if (event === 'error' || event === 'stderr') problems.push(String(data));
  });

  const app = {
    requests,
    registry: () => JSON.stringify(registry),
    output: () => output,
    /** Waits until `check` returns something true */
    async until(what, check) {
      for (const end = Date.now() + TIMEOUT_MS; Date.now() < end; await sleep(50)) if (check()) return;
      throw new Error(`Timed out waiting for ${what}\n${output}\n${requests.join('\n')}`);
    },
    /** Waits until Home lists the popular songs */
    async popular() {
      await app.until('Popular', () => requests.some((r) => r.startsWith('/top')));
    },
    /** Waits until the screen stops changing, or a little while if it never does, as with autoscroll or a blinking cursor */
    async settled() {
      let before = null;
      let same = 0;
      for (const end = Date.now() + SETTLE_MS; Date.now() < end && same < 3; await sleep(60)) {
        const now = frame && app.pixels();
        same = before && now.equals(before) ? same + 1 : 0;
        before = now;
      }
    },
    /** Presses `keys`, which open the tab `id`, and waits until it shows with its chords, the last thing it asks for */
    async open(id, ...keys) {
      await app.settled();
      const before = requests.length;
      await app.pressNow(...keys);
      await app.until(`tab ${id}`, () => {
        const since = requests.slice(before);
        return since.includes(`/tabs?ids=${id}`) && since.some((request) => request.startsWith('/chords'));
      });
    },
    /** Presses buttons one after the other, each once the screen shows what the one before did, as a person would */
    async press(...keys) {
      for (const key of keys) {
        await app.settled();
        await app.pressNow(key);
      }
    },
    /** Presses buttons one after the other, each once the app has read the one before: a slow computer would miss some otherwise */
    async pressNow(...keys) {
      for (const key of keys) {
        for (const mod of [0, RELEASED]) {
          Atomics.store(control, brs.DataType.RID, brs.RemoteType.SIM);
          Atomics.store(control, brs.DataType.MOD, mod);
          Atomics.store(control, brs.DataType.KEY, KEYS[key] + mod);
          // the simulator takes the button out once it has read it
          for (const end = Date.now() + READ_MS; Date.now() < end && Atomics.load(control, brs.DataType.KEY) !== -1; ) await sleep(10);
          await sleep(80);
        }
      }
    },
    /** Presses `keys` one after the other, over and over, until `check` returns something true, as the way through a keyboard may change */
    async pressUntil(what, check, ...keys) {
      for (let i = 0; i < 12 && !check(); i++) {
        await app.pressNow(keys[i % keys.length]);
        await sleep(150);
      }
      await app.until(what, check);
    },
    /** The screen's pixels now */
    pixels: () => Buffer.from(frame.data),
    /** Saves the screen as out/<file>.png once it has settled */
    async screenshot(file) {
      await sleep(300);
      await app.settled();
      const canvas = createCanvas(frame.width, frame.height);
      canvas.getContext('2d').putImageData(frame, 0, 0);
      writeFileSync(join(out, `${file}.png`), canvas.toBuffer('image/png'));
    },
  };
  const finished = brs.executeApp(payload, { sharedBuffer: buffer });
  try {
    await steps(app);
    await Promise.race([finished, sleep(TIMEOUT_MS, null, { ref: false }).then(() => assert.fail('the app should have closed'))]);
    assert.deepEqual(problems, []);
    console.log(`ok   ${name}`);
  } catch (error) {
    console.log(`FAIL ${name}\n${output}`);
    // where it got stuck
    if (frame) await app.screenshot(`failed ${name}`);
    throw error;
  } finally {
    await brs.terminateApp();
    brs.unsubscribeHost(name);
    server.closeAllConnections();
    server.close();
  }
}

scenario('browse', () => run('browse, play and save', {}, async (app) => {
  await app.popular();
  await app.screenshot('home');
  await app.press('right', 'OK');
  await app.screenshot('versions');
  await app.open('1-1', 'OK');
  await app.until('the view', () => app.requests.includes('/views'));
  await app.screenshot('tab');

  await app.press('options');
  await app.screenshot('options');
  await app.press('OK');
  await app.until('the favorite', () => app.registry().includes('Amazing Grace'));
  await app.press('down', 'down', 'right', 'right');
  await app.until('its transposition', () => /transpose\\*":2/.test(app.registry()));
  await app.press('down', 'left', 'left', 'left', 'down', 'down', 'right');
  await app.until('the settings', () => /simplify\\*":1/.test(app.registry()) && /german/.test(app.registry()));
  await app.press('back');
  await app.screenshot('transposed');

  await app.press('play');
  await sleep(500);
  const before = app.pixels();
  await sleep(1500);
  assert.notDeepEqual(app.pixels(), before, 'autoscroll should move the tab');
  await app.press('play');
  await sleep(500);
  const stopped = app.pixels();
  await sleep(1000);
  assert.deepEqual(app.pixels(), stopped, 'play should stop autoscroll');
  await app.press('fastforward');
  await app.screenshot('scrolled');

  await app.press('back', 'back', 'left', 'down');
  await app.screenshot('favorites');
  await app.press('down', 'down', 'down', 'down', 'OK');
  await app.screenshot('settings');
  await app.press('back', 'back');
}));

scenario('playlists', () => run('playlists on this Roku', {}, async (app) => {
  await app.popular();
  const addToPlaylist = async (id, ...pick) => {
    await app.open(id, 'OK');
    await app.press('options', 'down', 'OK');
    await app.press(...pick);
  };
  // Greensleeves, in a new playlist, which the dialog has a name for
  await app.press('right', 'down');
  await addToPlaylist('1-4', 'OK');
  await app.screenshot('new-playlist');
  await app.press('up', 'up');
  await app.pressUntil('Setlist', () => app.registry().includes('Setlist'), 'down', 'OK');
  await app.press('back', 'down');
  await addToPlaylist('1-5', 'down');
  await app.screenshot('add-to-playlist');
  await app.press('OK');
  await app.until('the second song', () => app.registry().includes('1-5'));
  await app.press('back', 'back', 'down', 'down', 'right', 'OK');
  await app.screenshot('playlist');
  await app.press('down', 'options');
  await app.screenshot('playlist-options');
  // Move up
  await app.press('OK');
  await app.until('the new order', () => app.registry().indexOf('1-5') < app.registry().indexOf('1-4'));
  await app.open('1-5', 'OK');
  await app.press('options', 'down', 'down');
  await app.screenshot('next-in-playlist');
  await app.open('1-4', 'OK');
  await app.press('back', 'back', 'back', 'back');
}));

scenario('account', async () => {
  const firebase = fakeFirebase();
  firebase.accounts.set(EMAIL, { uid: 'u1', password: PASSWORD });
  // another device's playlist, from the website, which leaves names out
  const entry = (tabId) => ({ mapValue: { fields: { tabId: { stringValue: tabId }, transpose: { integerValue: '0' }, dateAdded: { doubleValue: 1.7e12 }, songName: { stringValue: '' } } } });
  firebase.write(`playlists/${firebase.newId()}`, {
    ownerUid: { stringValue: 'u1' },
    title: { stringValue: 'Campfire' },
    description: { stringValue: 'Songs everyone knows' },
    dateCreated: { integerValue: '1700000000000' },
    deleted: { booleanValue: false },
    entries: { arrayValue: { values: ['1-7', '1-8'].map(entry) } },
  });
  let session = '';
  await run('sign in, buy Pro and sync', { firebase }, async (app) => {
    await app.popular();
    // a favorite from before signing in
    await app.press('right', 'down');
    await app.open('1-4', 'OK');
    await app.press('options', 'OK');
    await app.until('the favorite', () => app.registry().includes('Greensleeves'));
    await app.press('back', 'back', 'back', 'down', 'down', 'down', 'down', 'OK');
    await app.screenshot('account-signed-out');
    await app.press('OK');
    await app.screenshot('password');
    await app.pressUntil('signing in', () => app.requests.some((r) => r.includes('signInWithPassword')), 'down', 'OK');
    await app.until('the entitlement', () => app.requests.includes('/firebase/firestore/entitlements/u1'));
    await app.until('the session', () => app.registry().includes('refresh-u1'));
    await app.screenshot('account-free');
    assert.equal(firebase.playlist(''), null, 'nothing is synced without Pro');

    await app.press('OK');
    await app.until('the purchase', () => firebase.linked.length === 1);
    assert.deepEqual(firebase.linked, ['t1']);
    await app.until('the favorite in the account', () => firebase.playlist('')?.[0] === '1-4+0');
    await app.screenshot('thank-you');
    await app.press('OK');
    await app.screenshot('account-pro');
    assert.doesNotMatch(app.registry(), /Greensleeves/, 'the favorite moved to the account');

    await app.press('back', 'up', 'up');
    await app.until('names', () => app.requests.includes('/tabs?ids=1-7,1-8'));
    await app.screenshot('playlists-synced');
    await app.press('right', 'OK', 'options');
    // Move down
    await app.press('OK');
    await app.until('the new order in the account', () => firebase.playlist('Campfire')?.join() === '1-8+0,1-7+0');
    await app.open('1-7', 'OK');
    await app.press('options', 'down', 'down', 'down', 'right');
    await app.until('the transposition in the account', () => firebase.playlist('Campfire')?.join() === '1-8+0,1-7+1');
    session = app.registry();
    await app.press('back', 'back', 'back', 'back', 'back');
  });

  // opened again, it's still signed in, and signing out leaves nothing of the account behind
  await run('stay signed in, then sign out', { firebase, startingWith: JSON.parse(session) }, async (app) => {
    await app.until('the playlists', () => app.requests.some((r) => r.endsWith(':runQuery')));
    await app.press('down');
    await app.screenshot('favorites-synced');
    await app.press('down', 'down', 'down', 'OK', 'down', 'OK');
    await app.screenshot('sign-out');
    await app.press('OK');
    await app.until('signing out', () => !app.registry().includes('refresh-u1'));
    await app.press('back', 'up', 'up', 'up');
    await app.screenshot('favorites-signed-out');
    assert.deepEqual(firebase.playlist('Campfire'), ['1-8+0', '1-7+1']);
    await app.press('back');
  });
});

scenario('search', () => run('search', {}, async (app) => {
  await app.popular();
  await app.press('down', 'down', 'down', 'OK');
  await app.screenshot('search');
  // whichever keys these are, two letters are a search
  await app.press('OK', 'right', 'OK');
  await app.until('a search', () => app.requests.some((r) => r.startsWith('/search')));
  await app.screenshot('search-results');
  await app.press('options');
  await app.until('a search for chords only', () => app.requests.some((r) => r.startsWith('/search') && r.includes('kinds=Chords&')));
  await app.press('back', 'back');
}));

scenario('deep-link', () => run('deep link', { deepLink: { contentId: '1-5', mediaType: 'shortFormVideo' } }, async (app) => {
  await app.until('the tab', () => app.requests.includes('/tabs?ids=1-5'));
  await app.screenshot('deep-link');
  await app.press('back');
  await app.screenshot('deep-link-back');
  await app.press('back');
}));

let online = false;
scenario('offline', () => run('offline, then back', { online: () => online }, async (app) => {
  await app.until('an answer', () => app.requests.some((r) => r.startsWith('/top')));
  await app.screenshot('offline');
  online = true;
  await app.press('OK');
  await app.until('Popular again', () => app.requests.filter((r) => r.startsWith('/top')).length === 2);
  await app.screenshot('online-again');
  await app.press('back');
}));
/** How many scenarios run at once: each keeps about two cores busy and takes over a gigabyte */
const AT_ONCE = Math.max(1, Math.min(3, Math.floor(availableParallelism() / 2)));
const [only] = process.argv.slice(2);
if (only) {
  await scenarios.get(only)();
  process.exit(0);
}
// each in a process of its own, since the simulator runs one app at a time
rmSync(out, { recursive: true, force: true });
mkdirSync(out);
const waiting = [...scenarios.keys()];
let failed = false;
const worker = async () => {
  for (let name = waiting.shift(); name; name = waiting.shift()) {
    const child = spawn(process.execPath, [fileURLToPath(import.meta.url), name], { stdio: 'inherit' });
    const [code] = await once(child, 'exit');
    if (code !== 0) failed = true;
  }
};
await Promise.all(Array.from({ length: AT_ONCE }, worker));
process.exit(failed ? 1 : 0);
