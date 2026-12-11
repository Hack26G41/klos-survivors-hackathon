import { describe, expect, it } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import msgPt from '../../i18n/msg.pt-PT.json';
import msgFr from '../../i18n/msg.fr.json';
import en from '../../i18n/en.json';
import fr from '../../i18n/fr.json';
import pt from '../../i18n/pt-PT.json';

const ROOT = join(process.cwd(), 'src', 'app');
const files = (dir: string): string[] => readdirSync(dir).flatMap((f) => { const p = join(dir, f); return statSync(p).isDirectory() ? files(p) : p.endsWith('.ts') && !p.endsWith('.spec.ts') ? [p] : []; });

/** Strings an author marks for translation: {{ 'Text' | tx }} and tx('Text'). */
const marked = new Set<string>();
for (const f of files(ROOT)) {
  const src = readFileSync(f, 'utf8');
  for (const m of src.matchAll(/'((?:[^'\\]|\\.)+)'\s*\|\s*tx/g)) marked.add(m[1].replace(/\\'/g, "'"));
  for (const m of src.matchAll(/\btx\('((?:[^'\\]|\\.)+)'/g)) marked.add(m[1].replace(/\\'/g, "'"));
}

describe('item 1.5: i18n layer', () => {
  it('finds the strings marked for translation', () => expect(marked.size).toBeGreaterThan(50));
  it('every marked string has a Portuguese and a French translation', () => {
    const missing = [...marked].filter((s) => !(s in msgPt) || !(s in msgFr));
    expect(missing).toEqual([]);
  });
  it('placeholders survive translation', () => {
    for (const [k, v] of Object.entries(msgPt)) for (const p of k.match(/\{\w+\}/g) ?? []) expect(v as string, k).toContain(p);
    for (const [k, v] of Object.entries(msgFr)) for (const p of k.match(/\{\w+\}/g) ?? []) expect(v as string, k).toContain(p);
  });
  it('kit dictionaries keep the same keys in every language they define', () => {
    const keys = (o: object, pre = ''): string[] => Object.entries(o).flatMap(([k, v]) => (v && typeof v === 'object' && !('other' in v) ? keys(v, pre + k + '.') : [pre + k]));
    const all = new Set(keys(en));
    for (const k of keys(fr)) expect(all.has(k), k).toBe(true);
    for (const k of keys(pt)) expect(all.has(k), k).toBe(true);
  });
  it('the toast dismiss label is translated in every language', () => {
    expect(en.ui.dismiss).toBe('Dismiss notification');
    expect(fr.ui.dismiss).toBe('Fermer la notification');
    expect(pt.ui.dismiss).toBe('Fechar notificação');
  });
});
