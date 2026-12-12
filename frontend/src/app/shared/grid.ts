import { ChangeDetectionStrategy, Component, TemplateRef, computed, effect, inject, input, model, output, signal } from '@angular/core';
import { I18n } from '../core/i18n.service';
import { DatePipe, DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { formatDateTime } from '../core/validators';
import { fileSafe, saveCsv, toCsv } from '../core/csv';
import { label, tone } from '../core/status';
import { Badge, Button, Checkbox, Select, Table, TableColumn } from '../ui';

export interface GridCol extends TableColumn<Record<string, unknown>> {
  kind?: 'text' | 'badge' | 'date' | 'num' | 'eur' | 'bool' | 'mono' | 'rate' | 'datetime';
  /** Words shown instead of a dash when an amount is missing. */
  emptyValue?: string;
}
export type Row = Record<string, unknown>;

export const PAGE_SIZES = [10, 25, 50, 100];

function cmp(a: unknown, b: unknown): number {
  const an = a === null || a === undefined || a === '', bn = b === null || b === undefined || b === '';
  if (an || bn) return an === bn ? 0 : an ? 1 : -1;               // empty values sort last in both directions' ascending base
  if (typeof a === 'number' && typeof b === 'number') return a - b;
  if (typeof a === 'boolean' && typeof b === 'boolean') return Number(a) - Number(b);
  return String(a).localeCompare(String(b), undefined, { numeric: true, sensitivity: 'base' });
}
export function sortRows(rows: Row[], sort: string): Row[] {
  const [k, dir] = sort.split(':');
  if (!k) return rows;
  const d = dir === 'desc' ? -1 : 1;
  return [...rows].sort((x, y) => {
    const a = x[k], b = y[k];
    const empty = a === null || a === undefined || a === '' || b === null || b === undefined || b === '';
    return empty ? cmp(a, b) : cmp(a, b) * d;
  });
}

/**
 * Paged, sortable table with the shared tools: column sort (client side, or server side with `serverSort`), show/hide columns
 * (remembered per table), CSV export, rows-per-page, skeleton while loading, and an empty state that explains itself.
 * `rowActions` is an optional template rendered in a trailing column.
 */
@Component({
  selector: 'app-grid',
  imports: [Table, Badge, Button, Checkbox, Select, DecimalPipe, DatePipe, NgTemplateOutlet, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (selectable()) {
      <div class="selbar" role="group" [attr.aria-label]="tx('Row selection')">
        <label class="selall"><input type="checkbox" [checked]="allSelected()" [indeterminate]="someSelected()" (change)="toggleAll($any($event.target).checked)" /> {{ tx('Select all on this page') }}</label>
        <span class="tabular" aria-live="polite">{{ tx('{n} selected', { n: selected().length }) }}</span>
        @if (selected().length > 0) { <button ui-button size="sm" variant="ghost" type="button" (click)="selected.set([])">{{ tx('Clear selection') }}</button> }
        <ng-content select="[bulk]" />
      </div>
    }
    @if (tools()) {
      <div class="tools">
        @if (sortNote()) { <span class="note">{{ tx('Sorted within this page only.') }}</span> }
        <span class="grow"></span>
        <div class="colmenu" (keydown.escape)="colsOpen.set(false)" (focusout)="onFocusOut($event)">
          <button ui-button size="sm" variant="ghost" type="button" [attr.aria-expanded]="colsOpen()" aria-haspopup="true" (click)="colsOpen.set(!colsOpen())">{{ tx('Columns') }}</button>
          @if (colsOpen()) {
            <div class="menu" role="group" [attr.aria-label]="tx('Show or hide columns')">
              @for (c of cols(); track c.key) {
                <ui-checkbox [label]="tx(c.label)" [value]="!hidden().has(c.key)" (valueChange)="toggle(c.key, $event)" />
              }
            </div>
          }
        </div>
        <button ui-button size="sm" variant="ghost" type="button" [loading]="exporting()" (click)="exportCsv()">{{ tx('Export CSV') }}</button>
      </div>
    }
    <ui-table [columns]="tableCols()" [rows]="shown()" [caption]="caption()" [emptyText]="emptyText()" [cellTpl]="cell" [loading]="loading() && rows().length === 0"
      [hasEmptySlot]="true" [(sort)]="sort" [attr.aria-busy]="loading()">
      <div empty class="empty-state">
        @if (filtered()) {
          <p class="t">{{ tx('No results match your filters.') }}</p>
          <button ui-button size="sm" type="button" (click)="clearFilters.emit()">{{ tx('Clear filters') }}</button>
        } @else {
          <p class="t">{{ tx(emptyText()) || tx('Nothing to show.') }}</p>
          @if (emptyActionLabel()) {
            @if (emptyActionLink(); as l) { <a ui-button size="sm" variant="soft" [routerLink]="l">{{ tx(emptyActionLabel()) }}</a> }
            @else { <button ui-button size="sm" variant="soft" type="button" (click)="emptyAction.emit()">{{ tx(emptyActionLabel()) }}</button> }
          }
        }
      </div>
    </ui-table>
    @if (total() > 0) {
      <div class="pager">
        @if (sizeable() && total() > sizes[0]) {
          <ui-select class="size" label="" [options]="sizeOptions()" [value]="'' + size()" (valueChange)="sizeChange.emit(+$event)" [aria-label]="tx('Rows per page')" />
        }
        <span class="tabular" aria-live="polite">{{ tx('{from}–{to} of {total}', { from: from(), to: to(), total: total() }) }}</span>
        <button ui-button size="sm" [disabled]="page() === 0" (click)="pageChange.emit(page() - 1)">{{ tx('Previous') }}</button>
        <button ui-button size="sm" [disabled]="to() >= total()" (click)="pageChange.emit(page() + 1)">{{ tx('Next') }}</button>
      </div>
    }
    <ng-template #cell let-row let-key="key" let-value="value">
      @if (key === '_select') {
        <input type="checkbox" class="rowsel" [checked]="isSelected(row)" [attr.aria-label]="tx('Select row') + ' ' + rowLabel(row)" (change)="toggleRow(row, $any($event.target).checked)" />
      } @else if (key === '_actions') {
        @if (actionsTpl(); as t) { <ng-container *ngTemplateOutlet="t; context: { $implicit: row }" /> }
      } @else {
        @switch (kindOf(key)) {
          @case ('badge') { <ui-badge [tone]="toneOf(value)">{{ tx(labelOf(value)) }}</ui-badge> }
          @case ('date') { {{ value ? (value | date: 'yyyy-MM-dd') : '—' }} }
          @case ('datetime') { <time [attr.datetime]="value" [title]="tzTitle(value)">{{ fmtTime(value) }}</time> }
          @case ('num') { {{ value === null || value === undefined ? '—' : (value | number: '1.0-1') }} }
          @case ('eur') { {{ value === null || value === undefined ? (emptyOf(key) ? tx(emptyOf(key)!) : '—') : (value | number: '1.0-2') + ' €' }} }
          @case ('rate') { {{ value ?? '—' }} }
          @case ('bool') { {{ tx(value ? 'Yes' : 'No') }} }
          @case ('mono') { <code>{{ value ?? '—' }}</code> }
          @default { {{ value === null || value === undefined || value === '' ? '—' : value }} }
        }
      }
    </ng-template>
  `,
  styles: `
    .selbar { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; padding: 10px 16px 0; font-size: 14px; }
    .selall { display: inline-flex; align-items: center; gap: 8px; cursor: pointer; }
    .rowsel, .selall input { width: 18px; height: 18px; accent-color: var(--brand); cursor: pointer; }
    .tools { display: flex; align-items: center; gap: 6px; padding: 8px 12px 0; }
    .grow { flex: 1; } .note { font-size: 12.5px; color: var(--ink-3); }
    .colmenu { position: relative; }
    .menu { position: absolute; right: 0; top: calc(100% + 4px); z-index: 30; min-width: 200px; padding: 10px 12px; display: flex; flex-direction: column; gap: 8px;
      background: var(--paper); border: 1px solid var(--line); border-radius: 12px; box-shadow: var(--shadow-pop); }
    .pager { display: flex; align-items: center; justify-content: flex-end; gap: 8px; padding: 12px 16px 0; color: var(--ink-3); font-size: 13.5px; }
    .size { width: 84px; }
    .empty-state { display: flex; flex-direction: column; align-items: center; gap: 10px; }
    .empty-state .t { color: var(--ink-2); }
    code { font-family: var(--font-mono); font-size: 12.5px; }
  `,
})
export class Grid {
  protected readonly tx = inject(I18n).tx;
  readonly cols = input.required<GridCol[]>();
  readonly rows = input<Row[]>([]);
  readonly caption = input('');
  readonly emptyText = input('Nothing to show.');
  readonly page = input(0);
  readonly size = input(25);
  readonly total = input(0);
  readonly loading = input(false);
  /** True when filters/search are active: an empty list then offers "Clear filters" instead of a generic message. */
  readonly filtered = input(false);
  readonly emptyActionLabel = input('');
  readonly emptyActionLink = input<string | unknown[] | null>(null);
  readonly tools = input(true);
  /** Server sort: the parent re-queries on `sort` changes and the grid shows rows as received. */
  readonly serverSort = input(false);
  readonly sort = model('');
  /** Replace the default (client-side) CSV with a server export, or supply every row of a paged list. */
  readonly exportFn = input<(() => void | Promise<void>) | null>(null);
  readonly exportRows = input<(() => Promise<Row[]>) | null>(null);
  readonly pageChange = output<number>();
  readonly sizeChange = output<number>();
  /** Offer the rows-per-page selector (the page must handle `sizeChange` and re-query). */
  readonly sizeable = input(false);
  readonly clearFilters = output<void>();
  readonly emptyAction = output<void>();
  readonly actionsTpl = input<TemplateRef<{ $implicit: Row }> | null>(null);
  /** Row selection: a checkbox per row and "select all on this page". `selected` holds the `rowKey` values of selected rows. */
  readonly selectable = input(false);
  readonly rowKey = input('id');
  /** Optional row-label column used in each checkbox's accessible name. */
  readonly rowLabelKey = input('');
  readonly selected = model<string[]>([]);
  protected rowId(r: Row): string { return String(r[this.rowKey()] ?? ''); }
  protected rowLabel(r: Row): string { return String(r[this.rowLabelKey() || this.rowKey()] ?? ''); }
  protected isSelected(r: Row): boolean { return this.selected().includes(this.rowId(r)); }
  protected toggleRow(r: Row, on: boolean): void {
    const id = this.rowId(r), cur = this.selected();
    this.selected.set(on ? (cur.includes(id) ? cur : [...cur, id]) : cur.filter((x) => x !== id));
  }
  protected readonly allSelected = computed(() => this.rows().length > 0 && this.rows().every((r) => this.selected().includes(this.rowId(r))));
  protected readonly someSelected = computed(() => !this.allSelected() && this.rows().some((r) => this.selected().includes(this.rowId(r))));
  protected toggleAll(on: boolean): void {
    const ids = this.rows().map((r) => this.rowId(r)), cur = this.selected();
    this.selected.set(on ? [...new Set([...cur, ...ids])] : cur.filter((x) => !ids.includes(x)));
  }
  protected readonly sizes = PAGE_SIZES;
  protected readonly sizeOptions = computed(() => PAGE_SIZES.map((n) => ({ value: '' + n, label: '' + n })));
  protected readonly colsOpen = signal(false);
  protected readonly exporting = signal(false);
  protected readonly hidden = signal<Set<string>>(new Set());

  constructor() {
    // Column choices are remembered per table (caption), not per user account: a display preference only.
    effect(() => {
      const key = this.storeKey();
      try { this.hidden.set(new Set(JSON.parse(localStorage.getItem(key) ?? '[]'))); } catch { this.hidden.set(new Set()); }
    });
  }
  private storeKey(): string { return `klx-hub.cols.${fileSafe(this.caption() || 'table')}`; }
  protected toggle(key: string, on: boolean): void {
    const next = new Set(this.hidden());
    if (on) next.delete(key); else next.add(key);
    if (this.cols().every((c) => next.has(c.key))) return;      // never hide every column
    this.hidden.set(next);
    try { localStorage.setItem(this.storeKey(), JSON.stringify([...next])); } catch { /* storage unavailable: preference not kept */ }
  }
  protected onFocusOut(e: FocusEvent): void {
    const host = e.currentTarget as HTMLElement;
    if (!host.contains(e.relatedTarget as Node | null)) this.colsOpen.set(false);
  }

  protected readonly from = computed(() => (this.total() === 0 ? 0 : this.page() * this.size() + 1));
  protected readonly to = computed(() => Math.min(this.total(), (this.page() + 1) * this.size()));
  protected readonly tableCols = computed<TableColumn<Row>[]>(() => [
    ...(this.selectable() ? [{ key: '_select', label: 'Select', sortable: false }] : []),
    ...this.cols().filter((c) => !this.hidden().has(c.key)).map((c) => ({ ...c, sortable: c.sortable !== false })),
    ...(this.actionsTpl() ? [{ key: '_actions', label: 'Actions', align: 'end' as const }] : []),
  ]);
  protected readonly shown = computed(() => (this.serverSort() ? this.rows() : sortRows(this.rows(), this.sort())));
  protected readonly sortNote = computed(() => !!this.sort() && !this.serverSort() && this.total() > this.size());
  protected emptyOf(key: string): string | undefined { return this.cols().find((c) => c.key === key)?.emptyValue; }
  protected kindOf(key: string): string { return this.cols().find((c) => c.key === key)?.kind ?? 'text'; }
  protected fmtTime(v: unknown): string { return formatDateTime(v as string); }
  /** Full timestamp for the tooltip: the exact instant in UTC plus the viewer's timezone, so audit times are unambiguous. */
  protected tzTitle(v: unknown): string {
    const d = new Date(String(v));
    if (Number.isNaN(d.getTime())) return String(v ?? '');
    const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
    const off = -d.getTimezoneOffset(), sign = off >= 0 ? '+' : '-', hh = String(Math.floor(Math.abs(off) / 60)).padStart(2, '0'), mm = String(Math.abs(off) % 60).padStart(2, '0');
    return `${d.toISOString()} (UTC) · ${tz} (UTC${sign}${hh}:${mm})`;
  }
  protected toneOf(v: unknown) { return tone(String(v)); }
  protected labelOf(v: unknown) { return label(v as string); }

  private cellValue(c: GridCol, r: Row): unknown {
    const v = r[c.key];
    if (v === null || v === undefined) return '';
    switch (c.kind) {
      case 'badge': return label(String(v));
      case 'date': return String(v).slice(0, 10);
      case 'bool': return v ? 'Yes' : 'No';
      default: return v;
    }
  }
  protected async exportCsv(): Promise<void> {
    if (this.exporting()) return;
    this.exporting.set(true);
    try {
      const custom = this.exportFn();
      if (custom) { await custom(); return; }
      const rows = this.exportRows() ? await this.exportRows()!() : this.rows();
      const cols = this.cols().filter((c) => !this.hidden().has(c.key));
      const sorted = this.serverSort() ? rows : sortRows(rows, this.sort());
      saveCsv(`${fileSafe(this.caption() || 'table')}.csv`, toCsv(cols.map((c) => this.tx(c.label)), sorted.map((r) => cols.map((c) => this.cellValue(c, r)))));
    } finally { this.exporting.set(false); }
  }
}
