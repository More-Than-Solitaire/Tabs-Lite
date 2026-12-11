#!/usr/bin/env node
// Builds ios/TabsLite/Resources/Localizable.xcstrings from the Android strings, so the iOS app uses the
// same keys (and, later, the same Crowdin translations) as the Android app.
//
//   node ios/scripts/generate-strings.mjs
//
// Sources:
//   app/src/main/res/values/strings.xml            English, the source language
//   app/src/main/res/values-<lang>/strings.xml     translations Crowdin syncs (added to the catalog too)
//   ios/scripts/ios-strings.json                   strings only the iOS app has (keys start with ios_)
//
// Android format specifiers are converted to Apple ones (%s -> %@, %d -> %lld, positional ones keep their
// position), escaped quotes are unescaped, <b> and <i> become Markdown (shown with L.styled), and <annotation>
// tags are dropped (their text is kept).
import { readFileSync, writeFileSync, readdirSync, existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const res = join(root, 'app', 'src', 'main', 'res');

function decode(raw) {
  let s = raw
    .replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1')
    .replace(/<annotation[^>]*>/g, '')
    .replace(/<\/annotation>/g, '')
    .replace(/<xliff:g[^>]*>/g, '')
    .replace(/<\/xliff:g>/g, '')
    .replace(/<\/?b>/g, '**')
    .replace(/<\/?i>/g, '_')
    .replace(/<[^>]+>/g, '');
  if (s.startsWith('"') && s.endsWith('"') && s.length >= 2) s = s.slice(1, -1);
  s = s
    .replace(/\\n/g, '\n')
    .replace(/\\t/g, '\t')
    .replace(/\\'/g, "'")
    .replace(/\\"/g, '"')
    .replace(/\\@/g, '@')
    .replace(/\\\?/g, '?')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&amp;/g, '&');
  // Android -> Apple format specifiers
  s = s.replace(/%(\d+\$)?([sd])/g, (_, pos, type) => `%${pos ?? ''}${type === 's' ? '@' : 'lld'}`);
  return s;
}

function parseStrings(file) {
  const xml = readFileSync(file, 'utf8');
  const out = new Map();
  const re = /<string\s+([^>]*?)>([\s\S]*?)<\/string>/g;
  let m;
  while ((m = re.exec(xml))) {
    const attrs = m[1];
    const name = /name="([^"]+)"/.exec(attrs)?.[1];
    if (!name) continue;
    // names and the like (`translatable="false"`, e.g. DADGAD) are kept, marked not to translate
    const translatable = !/translatable="false"/.test(attrs);
    const comment = /translation_description="([^"]*)"/.exec(attrs)?.[1];
    out.set(name, { value: decode(m[2]), translatable, comment: comment ? decode(comment).replace(/%@/g, '%s') : undefined });
  }
  return out;
}

const english = parseStrings(join(res, 'values', 'strings.xml'));
const iosOnly = JSON.parse(readFileSync(join(root, 'ios', 'scripts', 'ios-strings.json'), 'utf8'));

// Android folder qualifiers -> Apple language codes
const languageCode = (folder) => folder.replace(/^values-/, '').replace(/-r([A-Z]{2})$/, '-$1').replace(/^b\+/, '').replace(/\+/g, '-');
const translations = existsSync(res)
  ? readdirSync(res)
      .filter((d) => /^values-[a-z]{2,3}(-r[A-Z]{2})?$/.test(d) && existsSync(join(res, d, 'strings.xml')))
      .map((d) => [languageCode(d), parseStrings(join(res, d, 'strings.xml'))])
  : [];

const strings = {};
for (const [key, { value, comment, translatable }] of english) {
  const localizations = { en: { stringUnit: { state: 'translated', value } } };
  for (const [lang, table] of translatable ? translations : []) {
    const t = table.get(key);
    if (t && t.value) localizations[lang] = { stringUnit: { state: 'translated', value: t.value } };
  }
  strings[key] = { ...(comment ? { comment } : {}), extractionState: 'manual', ...(translatable ? {} : { shouldTranslate: false }), localizations };
}
for (const [key, { value, comment }] of Object.entries(iosOnly)) {
  if (strings[key]) throw new Error(`${key} is already an Android string`);
  strings[key] = { ...(comment ? { comment } : {}), extractionState: 'manual', localizations: { en: { stringUnit: { state: 'translated', value } } } };
}

const sorted = Object.fromEntries(Object.keys(strings).sort().map((k) => [k, strings[k]]));
const catalog = { sourceLanguage: 'en', strings: sorted, version: '1.0' };
const target = join(root, 'ios', 'TabsLite', 'Resources', 'Localizable.xcstrings');
writeFileSync(target, JSON.stringify(catalog, null, 2) + '\n');
console.log(`Wrote ${Object.keys(sorted).length} strings (${translations.length} translations) to ${target}`);
