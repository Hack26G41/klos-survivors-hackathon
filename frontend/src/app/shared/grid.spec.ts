import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, beforeEach } from 'vitest';
import { Grid, GridCol, Row } from './grid';

const cols: GridCol[] = [{ key: 'title', label: 'Title' }, { key: 'hours', label: 'Hours', kind: 'num', align: 'end' }, { key: 'note', label: 'Note', sortable: false }];
const rows: Row[] = [{ title: 'Beta', hours: 2, note: 'x' }, { title: 'alpha', hours: 10, note: 'y' }, { title: 'Gamma', hours: null, note: 'z' }];

function make(inputs: Record<string, unknown>) {
  const f = TestBed.createComponent(Grid);
  f.componentRef.setInput('cols', cols);
  f.componentRef.setInput('caption', 'Things');
  for (const [k, v] of Object.entries(inputs)) f.componentRef.setInput(k, v);
  f.detectChanges();
  return f;
}
const el = (f: ReturnType<typeof make>) => f.nativeElement as HTMLElement;

describe('Grid (2.2 / 2.3 / 2.4)', () => {
  beforeEach(() => { localStorage.clear(); TestBed.configureTestingModule({ providers: [provideRouter([])] }); });

  it('has a caption and column headers with scope', () => {
    const f = make({ rows });
    expect(el(f).querySelector('caption')?.textContent).toContain('Things');
    expect([...el(f).querySelectorAll('thead th')].every((th) => th.getAttribute('scope') === 'col')).toBe(true);
  });

  it('sorts a column and reports it through aria-sort; third click clears it', () => {
    const f = make({ rows });
    const btn = () => el(f).querySelector<HTMLButtonElement>('th button.sort')!;
    btn().click(); f.detectChanges();
    expect(el(f).querySelector('th[aria-sort=ascending]')).not.toBeNull();
    expect([...el(f).querySelectorAll('tbody tr td:first-child')].map((c) => c.textContent?.trim())).toEqual(['alpha', 'Beta', 'Gamma']);
    btn().click(); f.detectChanges();
    expect(el(f).querySelector('th[aria-sort=descending]')).not.toBeNull();
    btn().click(); f.detectChanges();
    expect(el(f).querySelector('th[aria-sort=ascending], th[aria-sort=descending]')).toBeNull();
  });

  it('columns marked sortable:false have no sort button', () => {
    const f = make({ rows });
    expect(el(f).querySelectorAll('th button.sort').length).toBe(2);
  });

  it('shows a skeleton, marked busy, while loading with no rows', () => {
    const f = make({ rows: [], loading: true });
    expect(el(f).querySelectorAll('tr.skel').length).toBeGreaterThanOrEqual(3);
    expect(el(f).querySelector('ui-table')?.getAttribute('aria-busy')).toBe('true');
  });

  it('empty state: plain message, or Clear filters when filters are active', () => {
    const f = make({ rows: [], emptyText: 'No courses yet.' });
    expect(el(f).querySelector('.empty-state')?.textContent).toContain('No courses yet.');
    expect(el(f).querySelector('.empty-state button')).toBeNull();
    let cleared = 0;
    f.componentInstance.clearFilters.subscribe(() => cleared++);
    f.componentRef.setInput('filtered', true); f.detectChanges();
    expect(el(f).querySelector('.empty-state')?.textContent).toContain('No results match your filters');
    el(f).querySelector<HTMLButtonElement>('.empty-state button')!.click();
    expect(cleared).toBe(1);
  });

  it('empty state can offer a next action', () => {
    const f = make({ rows: [], emptyActionLabel: 'Browse the catalogue', emptyActionLink: '/employee/catalogue' });
    expect(el(f).querySelector('.empty-state a')?.textContent).toContain('Browse the catalogue');
  });

  it('pager: rows-per-page only when the page handles it; range text and disabled edges', () => {
    const f = make({ rows, total: 60, size: 25, page: 0 });
    expect(el(f).querySelector('.size')).toBeNull();
    f.componentRef.setInput('sizeable', true); f.detectChanges();
    expect(el(f).querySelector('.size select')).not.toBeNull();
    expect(el(f).querySelector('.pager')?.textContent).toContain('1–25 of 60');
    const [prev, next] = [...el(f).querySelectorAll<HTMLButtonElement>('.pager button')];
    expect(prev.disabled).toBe(true); expect(next.disabled).toBe(false);
  });

  it('hides a column and remembers the choice; never hides the last one', () => {
    const f = make({ rows });
    (f.componentInstance as unknown as { toggle(k: string, on: boolean): void }).toggle('note', false); f.detectChanges();
    expect([...el(f).querySelectorAll('thead th')].map((t) => t.textContent?.trim())).not.toContain('Note');
    expect(JSON.parse(localStorage.getItem('klx-hub.cols.things')!)).toEqual(['note']);
    const g = f.componentInstance as unknown as { toggle(k: string, on: boolean): void };
    g.toggle('title', false); g.toggle('hours', false); f.detectChanges();
    expect(el(f).querySelectorAll('thead th').length).toBe(1);
  });
});
