/** Sorting for result tables. Links sort by their text, numbers by value, and empty cells always go last. */
export interface Sort { key: string; dir: 1 | -1 }

export function sortRows<T extends Record<string, any>>(rows: readonly T[], sort: Sort | undefined, kind: string): T[] {
  if (!sort) return [...rows];
  const value = (r: T): unknown => { const v = r[sort.key]; return v && typeof v === 'object' ? (v as { text?: unknown }).text : v; };
  const empty = (v: unknown) => v === null || v === undefined || v === '' || v === '—';
  const numeric = kind === 'number' || kind === 'eur' || kind === 'hours';
  return [...rows].sort((a, b) => {
    const x = value(a), y = value(b);
    if (empty(x) || empty(y)) return Number(empty(x)) - Number(empty(y));
    const n = numeric ? Number(x) - Number(y) : NaN;
    return sort.dir * (Number.isNaN(n) ? String(x).localeCompare(String(y), undefined, { numeric: true, sensitivity: 'base' }) : n);
  });
}

/** Same column again reverses the order. */
export const nextSort = (current: Sort | undefined, key: string): Sort => ({ key, dir: current?.key === key && current.dir === 1 ? -1 : 1 });
