import { describe, expect, it } from 'vitest';
import { fromParams, toParams } from './url-state';
import { csvCell, toCsv } from './csv';
import { sortRows } from '../shared/grid';
import { mmss, sessionPhase, WARN_SECONDS } from './session';

const defs = { q: '', provider: '', free: false, page: 0, size: 25, sort: '' };

describe('2.1 URL state', () => {
  it('omits defaults so a clean view has a clean URL', () => {
    expect(toParams(defs, defs)).toEqual({});
    expect(toParams(defs, { ...defs, q: 'excel', page: 2, free: true })).toEqual({ q: 'excel', page: '2', free: 'true' });
  });
  it('round-trips through the query string, restoring types', () => {
    const view = { ...defs, q: 'sécurité & co', provider: 'IFCAM', free: true, page: 3, size: 50, sort: 'title:desc' };
    const p = toParams(defs, view) as Record<string, string>;
    expect(fromParams(defs, (k) => p[k] ?? null)).toEqual(view);
  });
  it('falls back to the default for hostile or malformed values', () => {
    const bad: Record<string, string> = { page: '-1', size: 'abc' };
    expect(fromParams(defs, (k) => bad[k] ?? null)).toEqual(defs);
    expect(fromParams(defs, (k) => (k === 'page' ? '1.5' : null)).page).toBe(0);
  });
});

describe('2.4 table tools', () => {
  const rows = [{ n: 'b', v: 2 }, { n: 'a', v: 10 }, { n: '', v: null }, { n: 'c', v: 1 }];
  it('sorts text ascending and descending, with empty values last', () => {
    expect(sortRows(rows, 'n:asc').map((r) => r['n'])).toEqual(['a', 'b', 'c', '']);
    expect(sortRows(rows, 'n:desc').map((r) => r['n'])).toEqual(['c', 'b', 'a', '']);
  });
  it('sorts numbers numerically, not as text', () => {
    expect(sortRows(rows, 'v:asc').map((r) => r['v'])).toEqual([1, 2, 10, null]);
  });
  it('leaves order alone with no sort and does not mutate the input', () => {
    const copy = [...rows];
    expect(sortRows(rows, '')).toBe(rows);
    sortRows(rows, 'v:desc');
    expect(rows).toEqual(copy);
  });
  it('csv quotes, escapes and neutralises formulas', () => {
    expect(csvCell('a,b')).toBe('"a,b"');
    expect(csvCell('say "hi"')).toBe('"say ""hi"""');
    expect(csvCell('=SUM(A1)')).toBe("'=SUM(A1)");
    expect(csvCell(null)).toBe('');
    expect(toCsv(['A', 'B'], [[1, 'x'], [2, 'y,z']])).toBe('﻿A,B\r\n1,x\r\n2,"y,z"\r\n');
  });
});

describe('2.6 session safety', () => {
  const t0 = 1_000_000_000_000;
  it('is ok far from the end, warns inside the window and expires at zero', () => {
    expect(sessionPhase(t0 + 3600_000, t0).phase).toBe('ok');
    expect(sessionPhase(t0 + (WARN_SECONDS - 1) * 1000, t0)).toEqual({ phase: 'warn', remaining: WARN_SECONDS - 1 });
    expect(sessionPhase(t0 + 1, t0).phase).toBe('warn');
    expect(sessionPhase(t0, t0).phase).toBe('expired');
    expect(sessionPhase(t0 - 5000, t0).phase).toBe('expired');
  });
  it('never warns when the server gave no expiry', () => { expect(sessionPhase(null, t0).phase).toBe('ok'); });
  it('formats the countdown', () => { expect(mmss(119)).toBe('1:59'); expect(mmss(5)).toBe('0:05'); expect(mmss(-3)).toBe('0:00'); });
});

describe('csv numbers', () => {
  it('negative numbers are not mistaken for formulas, text starting with - is', () => {
    expect(csvCell('-5')).toBe('-5');
    expect(csvCell('-5+cmd')).toBe("'-5+cmd");
  });
});
