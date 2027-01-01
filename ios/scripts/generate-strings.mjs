#!/usr/bin/env node
// Builds ios/TabsLite/Resources/Localizable.xcstrings from the Android strings, so the iOS app uses the
// same keys (and, later, the same Crowdin translations) as the Android app.
//
//   node ios/scripts/generate-strings.mjs
//
// It also builds the InfoPlist.xcstrings of the iPhone and Apple TV apps, with what iOS says when it asks for the
// microphone and the local network.
//
// Sources:
//   app/src/main/res/values/strings.xml            English, the source language (and plurals.xml beside each)
//   app/src/main/res/values-<lang>/strings.xml     translations Crowdin syncs (added to the catalog too)
//   ios/scripts/ios-strings.json                   strings only the iOS app has (keys start with ios_), with any
//                                                  translations of them by language code
//
// Android format specifiers are converted to Apple ones (%s -> %@, %d -> %lld, positional ones keep their
// position), escaped quotes are unescaped, <b> becomes ** (shown bold with L.styled), and <annotation> tags are
// dropped (their text is kept). <plurals> become plural variations, which `String.localizedStringWithFormat`
// picks from (`L.plural` in the app).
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
  const plurals = /<plurals\s+([^>]*?)>([\s\S]*?)<\/plurals>/g;
  while ((m = plurals.exec(xml))) {
    const attrs = m[1];
    const name = /name="([^"]+)"/.exec(attrs)?.[1];
    if (!name) continue;
    const forms = {};
    const items = /<item\s+quantity="([a-z]+)"\s*>([\s\S]*?)<\/item>/g;
    let item;
    while ((item = items.exec(m[2]))) forms[item[1]] = decode(item[2]);
    const comment = /translation_description="([^"]*)"/.exec(attrs)?.[1];
    out.set(name, { plural: forms, translatable: !/translatable="false"/.test(attrs), comment: comment ? decode(comment).replace(/%@/g, '%s') : undefined });
  }
  return out;
}

/// A localization: a string, or plural forms
const localization = ({ value, plural }) => plural
  ? { variations: { plural: Object.fromEntries(Object.entries(plural).map(([quantity, v]) => [quantity, { stringUnit: { state: 'translated', value: v } }])) } }
  : { stringUnit: { state: 'translated', value } };

/// The strings of a values folder, with the plurals that have a file of their own
function parseFolder(folder) {
  const plurals = join(res, folder, 'plurals.xml');
  return new Map([...parseStrings(join(res, folder, 'strings.xml')), ...(existsSync(plurals) ? parseStrings(plurals) : [])]);
}

const english = parseFolder('values');
const iosOnly = JSON.parse(readFileSync(join(root, 'ios', 'scripts', 'ios-strings.json'), 'utf8'));

// Android folder qualifiers -> Apple language codes
const languageCode = (folder) => folder.replace(/^values-/, '').replace(/-r([A-Z]{2})$/, '-$1').replace(/^b\+/, '').replace(/\+/g, '-');
const translations = existsSync(res)
  ? readdirSync(res)
      .filter((d) => /^values-[a-z]{2,3}(-r[A-Z]{2})?$/.test(d) && existsSync(join(res, d, 'strings.xml')))
      .map((d) => [languageCode(d), parseFolder(d)])
  : [];

const strings = {};
for (const [key, english_] of english) {
  const { comment, translatable } = english_;
  const localizations = { en: localization(english_) };
  for (const [lang, table] of translatable ? translations : []) {
    const t = table.get(key);
    if (t && (t.value || t.plural)) localizations[lang] = localization(t);
  }
  strings[key] = { ...(comment ? { comment } : {}), extractionState: 'manual', ...(translatable ? {} : { shouldTranslate: false }), localizations };
}
for (const [key, { value, comment, translations = {} }] of Object.entries(iosOnly)) {
  if (strings[key]) throw new Error(`${key} is already an Android string`);
  strings[key] = { ...(comment ? { comment } : {}), extractionState: 'manual', localizations: Object.fromEntries(Object.entries({ en: value, ...translations }).map(([lang, text]) => [lang, localization({ value: text })])) };
}

/// Writes a String Catalog of `strings`, a map by key, to this path in ios/
function writeCatalog(strings, ...path) {
  const sorted = Object.fromEntries(Object.keys(strings).sort().map((k) => [k, strings[k]]));
  const target = join(root, 'ios', ...path);
  writeFileSync(target, JSON.stringify({ sourceLanguage: 'en', strings: sorted, version: '1.0' }, null, 2) + '\n');
  console.log(`Wrote ${Object.keys(sorted).length} strings (${translations.length} translations) to ${target}`);
}

/// Takes the string with this key out of the ones for Localizable.xcstrings
function take(key) {
  const string = strings[key];
  if (!string) throw new Error(`${key} isn't an Android string`);
  delete strings[key];
  return string;
}

// iOS looks for its own questions' texts in a catalog with this name, by their Info.plist keys
writeCatalog({
  NSMicrophoneUsageDescription: take('permission_microphone'),
  NSLocalNetworkUsageDescription: take('permission_local_network'),
}, 'TabsLite', 'Resources', 'InfoPlist.xcstrings');
writeCatalog({ NSLocalNetworkUsageDescription: take('permission_local_network_tv') }, 'TabsLiteTV', 'InfoPlist.xcstrings');
writeCatalog(strings, 'TabsLite', 'Resources', 'Localizable.xcstrings');
