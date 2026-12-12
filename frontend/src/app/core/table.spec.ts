import { describe, expect, it } from 'vitest';
import { nextSort, sortRows } from './table';

describe('result table sorting', () => {
  const rows = [{ n: 10, who: { text: 'Bea' } }, { n: null, who: { text: 'álvaro' } }, { n: 2, who: { text: 'Carl' } }];
  it('sorts numbers by value and keeps empty cells last in both directions', () => {
    expect(sortRows(rows, { key: 'n', dir: 1 }, 'number').map((r) => r.n)).toEqual([2, 10, null]);
    expect(sortRows(rows, { key: 'n', dir: -1 }, 'number').map((r) => r.n)).toEqual([10, 2, null]);
  });
  it('sorts links by their text, ignoring accents, and leaves the input alone', () => {
    expect(sortRows(rows, { key: 'who', dir: 1 }, 'link').map((r) => r.who.text)).toEqual(['álvaro', 'Bea', 'Carl']);
    expect(rows[0].who.text).toBe('Bea');
  });
  it('reverses on the same column and starts ascending on another', () => {
    expect(nextSort(undefined, 'n')).toEqual({ key: 'n', dir: 1 });
    expect(nextSort({ key: 'n', dir: 1 }, 'n').dir).toBe(-1);
    expect(nextSort({ key: 'n', dir: -1 }, 'who')).toEqual({ key: 'who', dir: 1 });
  });
});
