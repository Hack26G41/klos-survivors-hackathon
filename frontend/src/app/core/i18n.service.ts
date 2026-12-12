import { DOCUMENT } from '@angular/common';
import { bindTranslator } from './status';
import { Injectable, computed, effect, inject, signal } from '@angular/core';
import en from '../../i18n/en.json';
import ptPT from '../../i18n/pt-PT.json';
import fr from '../../i18n/fr.json';
import msgPt from '../../i18n/msg.pt-PT.json';
import msgFr from '../../i18n/msg.fr.json';

/**
 * Translations live in src/i18n/*.json. en.json is the reference: every other
 * file must have the same keys (the build fails if one is missing).
 *
 *   protected readonly t = inject(I18n).t;
 *   {{ t('nav.dashboard') }}
 *   {{ t('runs.steps', { n: 3 }) }}        → "3 steps"  (plural forms: { "one": …, "other": … })
 *   {{ t('tools.noMatch', { q: query() }) }}
 *
 * To add a language: copy en.json, translate it, import it below and add it to LANGS.
 */
export type Dict = typeof en;

export const LANGS = [
  { value: 'en', label: 'English', short: 'EN' },
  { value: 'fr', label: 'Français', short: 'FR' },
  { value: 'pt-PT', label: 'Português (Portugal)', short: 'PT' },
] as const;

export type Lang = (typeof LANGS)[number]['value'];

type DeepPartial<T> = { [K in keyof T]?: T[K] extends string ? string : T[K] extends object ? DeepPartial<T[K]> : T[K] };
/** en.json is complete; other languages may be partial and fall back to English key by key. */
const DICTS: Record<Lang, DeepPartial<Dict>> = { en, 'pt-PT': ptPT, fr };
/** Gettext-style catalogues: the English source text is the key. Missing entries show the English text. */
const MSGS: Record<Lang, Record<string, string>> = { en: {}, 'pt-PT': msgPt, fr: msgFr };

type PluralForms = { one: string; other: string };
type Leaf = string | PluralForms;

/** Every dotted key in en.json, e.g. 'nav.dashboard'. */
type Paths<T, P extends string = ''> = {
  [K in keyof T & string]: T[K] extends Leaf ? `${P}${K}` : Paths<T[K], `${P}${K}.`>;
}[keyof T & string];

export type TKey = Paths<Dict>;
export type TParams = Record<string, string | number>;

const KEY = 'klx-hub.lang';

@Injectable({ providedIn: 'root' })
export class I18n {
  private readonly doc = inject(DOCUMENT);
  readonly lang = signal<Lang>(this.initial());
  readonly dict = computed(() => DICTS[this.lang()]);
  private readonly msgs = computed(() => MSGS[this.lang()]);
  private readonly plurals = computed(() => new Intl.PluralRules(this.lang()));

  constructor() {
    bindTranslator((s) => this.tx(s));
    effect(() => {
      const lang = this.lang();
      this.doc.documentElement.lang = lang;
      try {
        localStorage.setItem(KEY, lang);
      } catch {
        /* storage unavailable */
      }
    });
  }

  /**
   * Translate a key. An arrow function, so components can hand it to templates:
   * reading the language signal inside makes every template that calls it update on switch.
   */
  readonly t = (key: TKey, params?: TParams): string => {
    let value = lookup(this.dict(), key) ?? lookup(en, key);
    if (value == null) return key;
    if (typeof value === 'object') {
      const n = Number(params?.['n'] ?? params?.['count'] ?? 0);
      value = this.plurals().select(n) === 'one' ? value.one : value.other;
    }
    return params ? value.replace(/\{(\w+)\}/g, (m, p: string) => (p in params ? String(params[p]) : m)) : value;
  };

  /**
   * Translate an English source string, with optional {placeholders}. Reads the language signal, so templates stay reactive.
   *   {{ tx('Show all {n}', { n: total }) }}
   */
  readonly tx = (text: string, params?: TParams): string => {
    if (!text) return text;
    const out = this.msgs()[text] ?? text;
    return params ? out.replace(/\{(\w+)\}/g, (m, p: string) => (p in params ? String(params[p]) : m)) : out;
  };

  /** {@link tx} in a given language, for content that keeps the language of the question it answers. */
  readonly txIn = (lang: Lang, text: string, params?: TParams): string => {
    const out = MSGS[lang][text] ?? text;
    return params ? out.replace(/\{(\w+)\}/g, (m, p: string) => (p in params ? String(params[p]) : m)) : out;
  };

  set(lang: Lang): void {
    this.lang.set(lang);
  }

  toggle(): void {
    const i = LANGS.findIndex((l) => l.value === this.lang());
    this.lang.set(LANGS[(i + 1) % LANGS.length].value);
  }

  /* Locale-aware formatting. Read lang() so callers in templates stay reactive. */
  number(n: number, opts?: Intl.NumberFormatOptions): string {
    return new Intl.NumberFormat(this.lang(), opts).format(n);
  }

  currency(n: number, currency = 'EUR', maxDigits = 2): string {
    return new Intl.NumberFormat(this.lang(), { style: 'currency', currency, maximumFractionDigits: maxDigits }).format(n);
  }

  date(t: number | Date, opts: Intl.DateTimeFormatOptions = { dateStyle: 'medium', timeStyle: 'short' }): string {
    return new Intl.DateTimeFormat(this.lang(), opts).format(typeof t === 'number' ? new Date(t) : t);
  }

  seconds(ms: number): string {
    return `${this.number(ms / 1000, { minimumFractionDigits: 1, maximumFractionDigits: 1 })} s`;
  }

  private initial(): Lang {
    try {
      const saved = localStorage.getItem(KEY) as Lang | null;
      if (saved && saved in DICTS) return saved;
    } catch {
      /* ignore */
    }
    const nav = (this.doc.defaultView?.navigator.language ?? 'en').toLowerCase();
    return nav.startsWith('pt') ? 'pt-PT' : nav.startsWith('fr') ? 'fr' : 'en';
  }
}

function lookup(dict: unknown, key: string): Leaf | undefined {
  let cur: unknown = dict;
  for (const part of key.split('.')) {
    if (cur == null || typeof cur !== 'object') return undefined;
    cur = (cur as Record<string, unknown>)[part];
  }
  return typeof cur === 'string' || (cur && typeof cur === 'object' && 'other' in cur) ? (cur as Leaf) : undefined;
}
