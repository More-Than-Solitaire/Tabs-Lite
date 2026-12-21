/** Runs the BrightScript unit tests in test/: every sub of theirs named Test… */
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { appFiles, brs, DEVICE, ROOT } from './simulator.mjs';

const files = appFiles();
for (const path of [...files.keys()]) if (path === 'source/main.brs' || path.startsWith('components/')) files.delete(path);
const calls = [];
for (const name of readdirSync(join(ROOT, 'test')).filter((n) => n.endsWith('.brs'))) {
  const text = readFileSync(join(ROOT, 'test', name), 'utf8');
  files.set(`source/${name}`, new Blob([text]));
  for (const [, test] of text.matchAll(/^sub (Test\w+)\(\)/gm)) calls.push(`    m.test = "${test}"\n    ${test}()`);
}
files.set('source/main.brs', new Blob([`sub Main()\n    m.failures = 0\n${calls.join('\n')}\n    print "DONE "; m.failures\nend sub\n`]));

let output = '';
brs.registerCallback((message) => {
  if (typeof message !== 'string') return;
  const kind = message.split(',', 1)[0];
  if (['print', 'error', 'warning'].includes(kind)) output += message.slice(kind.length + 1);
});
await brs.executeFile(await brs.createPayloadFromFileMap(files, DEVICE));
console.log(output);
// a crash ends the run before DONE is printed
const done = /DONE\s+(\d+)/.exec(output);
console.log(`${calls.length} tests, ${done ? `${done[1]} failed checks` : 'stopped by a crash'}`);
process.exit(done?.[1] === '0' ? 0 : 1);
