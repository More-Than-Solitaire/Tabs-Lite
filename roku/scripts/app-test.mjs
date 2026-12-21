/**
 * Runs the whole app in the simulator against fixtures.mjs, pressing the remote's buttons, and checks what it asks the API
 * for, what it saves and that nothing fails. Saves a screenshot of each step in out/.
 */
import assert from 'node:assert/strict';
import { mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { join } from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import { answer } from './fixtures.mjs';
import { appFiles, brs, DEVICE, ROOT } from './simulator.mjs';

const { createCanvas } = createRequire(createRequire(import.meta.url).resolve('brs-node'))('canvas');
const out = join(ROOT, 'out');
rmSync(out, { recursive: true, force: true });
mkdirSync(out);

/** The remote's buttons, by the simulator's codes */
const KEYS = { back: 0, up: 2, down: 3, left: 4, right: 5, OK: 6, replay: 7, rewind: 8, fastforward: 9, options: 10, play: 13 };
/** What the simulator adds to a button's code when it's let go */
const RELEASED = 100;
/** How long a request or a redraw may take, in ms */
const TIMEOUT_MS = 15_000;

/** Runs the app until `steps` is done, with `deepLink` as its launch parameters */
async function run(name, deepLink, online, steps) {
  const requests = [];
  const problems = [];
  let output = '';
  let frame = null;
  let registry = {};
  const server = createServer((request, response) => {
    requests.push(decodeURIComponent(request.url));
    const { status, body } = online() ? answer(request.url) : { status: 500, body: { error: 'down' } };
    response.writeHead(status, { 'Content-Type': 'application/json' }).end(JSON.stringify(body));
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));

  const api = `http://127.0.0.1:${server.address().port}`;
  const files = appFiles({ 'source/lib/Api.brs': (text) => text.replace('https://tabslite.com/api/v1', api) });
  const payload = await brs.createPayloadFromFileMap(files, { ...DEVICE }, new Map(Object.entries(deepLink)));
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
    /** Presses buttons one after the other */
    async press(...keys) {
      for (const key of keys) {
        for (const mod of [0, RELEASED]) {
          Atomics.store(control, brs.DataType.RID, brs.RemoteType.SIM);
          Atomics.store(control, brs.DataType.MOD, mod);
          Atomics.store(control, brs.DataType.KEY, KEYS[key] + mod);
          await sleep(120);
        }
      }
    },
    /** The screen's pixels now */
    pixels: () => Buffer.from(frame.data),
    /** Saves the screen as out/<file>.png once it has settled */
    async screenshot(file) {
      await sleep(900);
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
    throw error;
  } finally {
    await brs.terminateApp();
    brs.unsubscribeHost(name);
    server.closeAllConnections();
    server.close();
  }
}

await run('browse, play and save', {}, () => true, async (app) => {
  await app.until('Popular', () => app.requests.some((r) => r.startsWith('/top')));
  await app.screenshot('home');
  await app.press('right', 'OK');
  await app.screenshot('versions');
  await app.press('OK');
  await app.until('the tab', () => app.requests.includes('/tabs?ids=1-1'));
  await app.screenshot('tab');

  await app.press('options');
  await app.screenshot('options');
  await app.press('OK');
  await app.until('the favorite', () => app.registry().includes('Amazing Grace'));
  await app.press('down', 'right', 'right');
  await app.until('its transposition', () => /transpose\\*":2/.test(app.registry()));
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
  await app.press('back');
});

await run('search', {}, () => true, async (app) => {
  await app.until('Popular', () => app.requests.some((r) => r.startsWith('/top')));
  await app.press('down', 'down', 'OK');
  await app.screenshot('search');
  // whichever keys these are, two letters are a search
  await app.press('OK', 'right', 'OK');
  await app.until('a search', () => app.requests.some((r) => r.startsWith('/search')));
  await app.screenshot('search-results');
  await app.press('back', 'back');
});

await run('deep link', { contentId: '1-5', mediaType: 'shortFormVideo' }, () => true, async (app) => {
  await app.until('the tab', () => app.requests.includes('/tabs?ids=1-5'));
  await app.screenshot('deep-link');
  await app.press('back');
  await app.screenshot('deep-link-back');
  await app.press('back');
});

let online = false;
await run('offline, then back', {}, () => online, async (app) => {
  await app.until('Popular', () => app.requests.some((r) => r.startsWith('/top')));
  await app.screenshot('offline');
  online = true;
  await app.press('OK');
  await app.until('Popular again', () => app.requests.filter((r) => r.startsWith('/top')).length === 2);
  await app.screenshot('online-again');
  await app.press('back');
});
process.exit(0);
