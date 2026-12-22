// Stands in for the Apple TV app, to try casting from a phone on the same Wi-Fi: it advertises itself with Bonjour, takes
// a phone's connection, and answers as if it showed the tab asked for. Everything the phone sends is printed.
//   node scripts/fake-apple-tv.mjs [name] [--ip 192.168.1.5]
// Ctrl+C closes the "app" politely; killing it leaves it advertised, as when tvOS suspends the app.
import dgram from 'node:dgram';
import net from 'node:net';
import os from 'node:os';

const args = process.argv.slice(2);
const ipFlag = args.indexOf('--ip');
/** The address the phone connects to */
const ip = ipFlag >= 0 ? args.splice(ipFlag, 2)[1] : defaultIp();
/** The TV's name in the phone's picker */
const name = args[0] ?? 'Fake Apple TV';
/** The app's install ID; the phone saves TVs by it, so it's the same on every run */
const ID = 'fa4e0000-0000-4000-8000-000000000001';
const SERVICE = '_tabslite._tcp.local';
const HOST = 'tabslite-fake-tv.local';
const MDNS = { address: '224.0.0.251', port: 5353 };
const PREFIX = 'com.gbros.tabslite.data.cast.';

/** The first address outside the virtual networks of WSL and Hyper-V */
function defaultIp() {
  const all = Object.entries(os.networkInterfaces()).filter(([label]) => !label.startsWith('vEthernet')).flatMap(([, addresses]) => addresses);
  return all.find((a) => a.family === 'IPv4' && !a.internal)?.address;
}

/** What the TV shows, as the phone is told */
let state = {};
const send = (socket, line) => socket.writable && socket.write(line + '\n');
const sendState = (socket) => send(socket, JSON.stringify({ v: 1, message: { type: `${PREFIX}CastTvMessage.State`, ...state } }));

const server = net.createServer((socket) => {
  console.log('phone connected from', socket.remoteAddress);
  sendState(socket);
  const heartbeat = setInterval(() => send(socket, ''), 3000);
  let buffer = '';
  socket.setEncoding('utf8');
  socket.on('data', (data) => {
    const lines = (buffer + data).split('\n');
    buffer = lines.pop();
    for (const line of lines.filter((l) => l.trim())) {
      console.log('phone:', line.slice(0, 300));
      const { type, ...command } = JSON.parse(line).message;
      if (type.endsWith('.OpenTab')) state = { tabId: command.tabId, title: 'Shown on the fake TV', transpose: command.transpose, fontSizeSp: 20, autoscrollSpeed: 0.5, chords: ['G', 'C'] };
      else if (type.endsWith('.Stop')) state = {};
      else if (type.endsWith('.Transpose')) state.transpose = command.steps;
      else if (type.endsWith('.Autoscroll')) state.autoscroll = command.running ?? state.autoscroll;
      else if (type.endsWith('.SeekTo')) Object.assign(state, { progress: command.percent, position: command.position });
      sendState(socket);
    }
  });
  socket.on('error', (error) => console.log('connection error:', error.code));
  socket.on('close', () => {
    clearInterval(heartbeat);
    state = {};
    console.log('phone left');
  });
});

/** A DNS name as length-prefixed labels; the TV's name is one label, whatever is in it */
const encodeName = (labels) => Buffer.concat([...labels.map((l) => Buffer.concat([Buffer.from([Buffer.byteLength(l)]), Buffer.from(l)])), Buffer.from([0])]);
const service = encodeName(SERVICE.split('.'));
const instance = encodeName([name, ...SERVICE.split('.')]);
const host = encodeName(HOST.split('.'));

/** One DNS record; `unique` ones replace what the phone has cached */
function record(owner, type, data, ttl, unique = true) {
  const head = Buffer.alloc(10);
  head.writeUInt16BE(type, 0);
  head.writeUInt16BE(unique ? 0x8001 : 1, 2);
  head.writeUInt32BE(ttl, 4);
  head.writeUInt16BE(data.length, 8);
  return Buffer.concat([owner, head, data]);
}

/** The answer that advertises the app, or with a `ttl` of 0 says it's gone */
function announcement(ttl) {
  const header = Buffer.alloc(12);
  header.writeUInt16BE(0x8400, 2);
  header.writeUInt16BE(4, 6);
  const srv = Buffer.alloc(6);
  srv.writeUInt16BE(server.address().port, 4);
  const txt = Buffer.from(`id=${ID}`);
  return Buffer.concat([
    header,
    record(service, 12, instance, ttl, false),
    record(instance, 33, Buffer.concat([srv, host]), ttl),
    record(instance, 16, Buffer.concat([Buffer.from([txt.length]), txt]), ttl),
    record(host, 1, Buffer.from(ip.split('.').map(Number)), ttl),
  ]);
}

const mdns = dgram.createSocket({ type: 'udp4', reuseAddr: true });
const announce = (ttl, done) => mdns.send(announcement(ttl), MDNS.port, MDNS.address, done);
mdns.on('message', (message) => {
  const isQuery = (message.readUInt16BE(2) & 0x8000) === 0;
  if (isQuery && (message.includes(service.subarray(0, 10)) || message.includes(host.subarray(0, 17)))) announce(120);
});

server.listen(0, '0.0.0.0', () => {
  mdns.bind(MDNS.port, () => {
    mdns.addMembership(MDNS.address, ip);
    mdns.setMulticastInterface(ip);
    mdns.setMulticastTTL(255);
    announce(120);
    console.log(`"${name}" is open at ${ip}:${server.address().port}`);
  });
});

process.on('SIGINT', () => announce(0, () => process.exit()));
