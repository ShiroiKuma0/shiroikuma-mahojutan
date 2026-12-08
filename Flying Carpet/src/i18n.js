// 白い熊 魔法絨毯 — the desktop app's languages: English and Japanese.
//
// The English text is the key. A call such as t(text, name) looks the English sentence up in the
// Japanese table (i18n-ja.js) while the app is in Japanese, and fills {0}, {1}, … from the
// arguments either way. A text that has to be written down before the language is known — a
// section title in a table, a role's label — is marked with N_, which returns it unchanged, and
// is passed through t where it is drawn. Every literal given to t or N_, and every data-i18n
// text of index.html, must have its line in the Japanese table.
//
// Which language: the choice made on the UI page (“App language”), stored as `app.language` in
// the `shiroikuma_ui` store — "ja", "en", or absent for “System default”, which follows the
// webview's language (Japanese when it starts with “ja”, else English). customize.js owns that
// store and writes the choice; this module only reads it at start and is told of every change.
//
// Static texts of index.html carry `data-i18n` and their English text; `applyStatic()` fills them.
// The Rust side prints into the output box in the language the `set_language` command gives it.

import { JA } from './i18n-ja.js';

export const LANGUAGE_KEY = 'app.language';
const STORE_KEY = 'shiroikuma_ui';

/** The two languages the app has, as the picker lists them. */
export const LANGUAGES = [
  { tag: 'ja', name: '日本語', country: '日本', shown: 'ja-JP', flag: 'assets/sk_flag_jp.png' },
  { tag: 'en', name: 'English', country: 'United States', shown: 'en-US', flag: 'assets/sk_flag_us.png' },
];

function systemLanguage() {
  const tags = (navigator.languages && navigator.languages.length) ? navigator.languages : [navigator.language || 'en'];
  return String(tags[0] || 'en').toLowerCase().startsWith('ja') ? 'ja' : 'en';
}

function storedChoice() {
  try {
    const value = (JSON.parse(localStorage.getItem(STORE_KEY)) || {})[LANGUAGE_KEY];
    return value === 'ja' || value === 'en' ? value : '';
  } catch (e) {
    return '';
  }
}

let choice = storedChoice();
let current = choice || systemLanguage();
const listeners = [];

/** "ja", "en", or "" for System default. */
export function languageChoice() { return choice; }

/** The language in force: "ja" or "en". */
export function language() { return current; }

/** The locale for dates and numbers. */
export function locale() { return current === 'ja' ? 'ja-JP' : 'en-US'; }

/** A text in the language in force, with {0}, {1}, … filled from `args`. */
export function t(text, ...args) {
  let out = text;
  if (current === 'ja' && Object.prototype.hasOwnProperty.call(JA, text)) out = JA[text];
  if (args.length) out = out.replace(/\{(\d+)\}/g, (all, i) => (args[i] === undefined ? all : String(args[i])));
  return out;
}

/** Marks a text for translation where it is written down; translated where it is drawn. */
export function N_(text) { return text; }

/** Fills every `data-i18n` element (its English text is kept in the attribute). */
export function applyStatic(root = document) {
  for (const node of root.querySelectorAll('[data-i18n]')) {
    if (!node.dataset.i18n) node.dataset.i18n = node.textContent.trim();
    node.textContent = t(node.dataset.i18n);
  }
  for (const node of root.querySelectorAll('[data-i18n-label]')) {
    node.setAttribute('aria-label', t(node.dataset.i18nLabel));
  }
  document.documentElement.lang = current;
}

/** Tells the Rust side which language to print in. A missing command is not an error here. */
export async function tellBackend() {
  try {
    await window.__TAURI__.core.invoke('set_language', { lang: current });
  } catch (e) {
    // An older backend without the command: its messages stay English.
  }
}

/** Runs `fn(language)` after every change of language. */
export function onLanguageChange(fn) { listeners.push(fn); }

/** Puts a new choice ("ja", "en" or "") in force. The caller has already stored it. */
export function setLanguageChoice(value) {
  choice = value === 'ja' || value === 'en' ? value : '';
  current = choice || systemLanguage();
  applyStatic();
  tellBackend();
  for (const fn of listeners) {
    try { fn(current); } catch (e) { console.warn('language listener failed', e); }
  }
}

document.documentElement.lang = current;
