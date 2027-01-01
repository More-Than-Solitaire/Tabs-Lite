#!/usr/bin/env node
// Sorts what `xcresulttool export attachments` exported from a run of the UI tests: each picture they kept (`keepScreenshot`) as
// <output>/<its name>.png, and the rest (recordings and snapshots of tries that failed) in <output>/failed-tries/<test> <try>/.
// A test that was tried again keeps its pictures again, so only the newest of each name is used.
//   node ios/scripts/ui-test-screenshots.mjs <exported folder> <output folder>
import { copyFileSync, mkdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

const [exported, output] = process.argv.slice(2);
if (!exported || !output) {
  console.error('Usage: ui-test-screenshots.mjs <exported folder> <output folder>');
  process.exit(1);
}

/** A name given in the tests, which Xcode adds an index and a UUID to */
const KEPT = /^([a-z0-9-]+)_\d+_[0-9A-F-]{36}\.png$/;

/** The newest picture of each name */
const pictures = new Map();
mkdirSync(output, { recursive: true });
for (const { testIdentifier, attachments } of JSON.parse(readFileSync(join(exported, 'manifest.json'), 'utf8'))) {
  const test = testIdentifier.replace(/^.*\//, '').replace(/\W/g, '');
  for (const attachment of attachments) {
    const name = attachment.suggestedHumanReadableName.match(KEPT)?.[1];
    if (name) {
      const other = pictures.get(name);
      if (!other || attachment.timestamp > other.timestamp) pictures.set(name, attachment);
      continue;
    }
    const folder = join(output, 'failed-tries', `${test} ${attachment.repetitionNumber ?? 1}`);
    mkdirSync(folder, { recursive: true });
    // the exported name is unique, and uploading refuses a colon and other characters a name can have
    const readable = attachment.suggestedHumanReadableName.replace(/[^\w .-]/g, '-').slice(0, 80);
    copyFileSync(join(exported, attachment.exportedFileName), join(folder, `${readable} ${attachment.exportedFileName}`));
  }
}
for (const [name, { exportedFileName }] of pictures) copyFileSync(join(exported, exportedFileName), join(output, `${name}.png`));
console.log(`${pictures.size} screenshots: ${[...pictures.keys()].sort().join(', ')}`);
