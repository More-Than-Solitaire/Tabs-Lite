// Stands in for a phone casting to the Apple TV or Fire TV app, to check the app's end: it opens a tab the TV can't download, sends
// it the tab, scrolls and plays it, and stops, and fails if the TV doesn't say it did each.
//   node scripts/fake-phone.mjs <host> <port> [--shown "<command to run while the tab is shown, with $NAME for what's shown>"]
import { execSync } from 'node:child_process';
import net from 'node:net';

const [host, port] = process.argv.slice(2);
const flag = process.argv.indexOf('--shown');
/** Run with guitar and then piano chords beside the tab, for screenshots */
const onShown = flag > 0 ? process.argv[flag + 1] : null;
const COMMAND = 'com.gbros.tabslite.data.cast.CastCommand.';
/** Not a tab on tabslite.com, so the TV has to ask the phone for it */
const TAB_ID = 'fake-phone-tab';
const markup = Array.from({ length: 80 }, (_, i) => `[tab]{ch:G}Line ${i + 1} of {ch:C}the phone's tab[/tab]`).join('\n\n');

/** The TV's last state, and what waits for it to change */
let state = null;
let waiting = null;

/** Connects, retrying while the app starts */
function connect(triesLeft = 30) {
  return new Promise((resolve, reject) => {
    const socket = net.connect(Number(port), host, () => resolve(socket));
    socket.once('error', (error) => {
      if (triesLeft === 0) reject(error);
      else setTimeout(() => connect(triesLeft - 1).then(resolve, reject), 1000);
    });
  });
}

const socket = await connect();
const send = (type, fields = {}) => socket.write(JSON.stringify({ v: 1, message: { type: COMMAND + type, ...fields } }) + '\n');

/** Waits until the TV's state passes `test`; fails after 30 seconds */
async function expect(what, test) {
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error(`The TV didn't say: ${what}. Its last state: ${JSON.stringify(state)}`)), 30_000);
    waiting = () => {
      if (!state || !test(state)) return;
      clearTimeout(timer);
      waiting = null;
      resolve();
    };
    waiting();
  });
  console.log('ok:', what);
}

let buffer = '';
let heartbeats = 0;
socket.setEncoding('utf8');
socket.on('data', (data) => {
  const lines = (buffer + data).split('\n');
  buffer = lines.pop();
  for (const line of lines) {
    if (!line.trim()) {
      heartbeats++;
      continue;
    }
    const { type, ...message } = JSON.parse(line).message;
    if (type.endsWith('.State')) {
      state = message;
      waiting?.();
    } else if (type.endsWith('.NeedsContent')) {
      console.log('the TV asks for', message.tabId);
      send('ContentFallback', { tabId: message.tabId, markup, songName: 'Cast from the fake phone', artistName: 'Tabs Lite', tabType: 'Chords' });
    }
  }
});

try {
  await expect('it shows no tab at first', (s) => !s.tabId);
  // without an instrument the phone is set to piano, and the TV remembers it
  send('OpenTab', { tabId: TAB_ID, transpose: 2, instrument: 'guitar', tuning: 'E A D G B E' });
  await expect('it shows the tab, transposed', (s) => s.tabId === TAB_ID && s.transpose === 2);
  await expect('where the tab is scrolled', (s) => typeof s.position === 'number');
  if (onShown) execSync(onShown, { stdio: 'inherit', env: { ...process.env, NAME: 'cast-tab' } });
  // a slow TV scrolls to the music once it has laid the tab out, which would undo a scroll before that
  await new Promise((resolve) => setTimeout(resolve, 3000));
  const top = state.position;
  send('ScrollBy', { pages: 0.8 });
  await expect('it scrolled a page', (s) => s.position > top + 1);
  send('SeekTo', { percent: 0.5, position: 40 });
  await expect('it went to block 40', (s) => Math.abs(s.position - 40) < 1.5);
  send('Autoscroll', { running: true });
  await expect('it autoscrolls', (s) => s.autoscroll);
  const from = state.position;
  await expect('the tab moves by itself', (s) => s.position > from + 0.1);
  send('Autoscroll', { running: false });
  await expect('it paused', (s) => !s.autoscroll);
  await new Promise((resolve) => setTimeout(resolve, 7000));
  if (heartbeats < 2) throw new Error(`The TV sent ${heartbeats} empty lines to say it's still there`);
  if (onShown) {
    // no instrument is piano
    send('OpenTab', { tabId: TAB_ID, transpose: 2 });
    execSync(onShown, { stdio: 'inherit', env: { ...process.env, NAME: 'cast-piano' } });
    send('OpenTab', { tabId: TAB_ID, transpose: 2, instrument: 'guitar', tuning: 'E A D G B E' });
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
  send('Stop');
  await expect('it closed the tab', (s) => !s.tabId);
  process.exit(0);
} catch (error) {
  console.error(String(error.message));
  process.exit(1);
}
