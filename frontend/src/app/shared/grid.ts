import { ChangeDetectionStrategy, Component, TemplateRef, computed, contentChild, inject, input, output } from '@angular/core';
import { I18n } from '../core/i18n.service';
import { DatePipe, DecimalPipe, NgTemplateOutlet } from '@angular/common';
import { formatDateTime } from '../core/validators';
import { label, tone } from '../core/status';
import { Badge, Button, Table, TableColumn } from '../ui';

export interface GridCol extends TableColumn<Record<string, unknown>> {
  kind?: 'text' | 'badge' | 'date' | 'num' | 'eur' | 'bool' | 'mono' | 'rate' | 'datetime';
}
export type Row = Record<string, unknown>;

/** Paged, sortable, accessible table. `rowActions` is an optional template rendered in a trailing column. */
@Component({
  selector: 'app-grid',
  imports: [Table, Badge, Button, DecimalPipe, DatePipe, NgTemplateOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-table [columns]="tableCols()" [rows]="rows()" [caption]="caption()" [emptyText]="emptyText()" [cellTpl]="cell" />
    @if (total() > size()) {
      <div class="pager">
        <span class="tabular">{{ tx('{from}–{to} of {total}', { from: from(), to: to(), total: total() }) }}</span>
        <button ui-button size="sm" [disabled]="page() === 0" (click)="pageChange.emit(page() - 1)">{{ tx('Previous') }}</button>
        <button ui-button size="sm" [disabled]="to() >= total()" (click)="pageChange.emit(page() + 1)">{{ tx('Next') }}</button>
      </div>
    }
    <ng-template #cell let-row let-key="key" let-value="value">
      @if (key === '_actions') {
        @if (actionsTpl(); as t) { <ng-container *ngTemplateOutlet="t; context: { $implicit: row }" /> }
      } @else {
        @switch (kindOf(key)) {
          @case ('badge') { <ui-badge [tone]="toneOf(value)">{{ tx(labelOf(value)) }}</ui-badge> }
          @case ('date') { {{ value ? (value | date: 'yyyy-MM-dd') : '—' }} }
          @case ('datetime') { <time [attr.datetime]="value" [title]="value">{{ fmtTime(value) }}</time> }
          @case ('num') { {{ value === null || value === undefined ? '—' : (value | number: '1.0-1') }} }
          @case ('eur') { {{ value === null || value === undefined ? '—' : (value | number: '1.0-2') + ' €' }} }
          @case ('rate') { {{ value ?? '—' }} }
          @case ('bool') { {{ tx(value ? 'Yes' : 'No') }} }
          @case ('mono') { <code>{{ value ?? '—' }}</code> }
          @default { {{ value === null || value === undefined || value === '' ? '—' : value }} }
        }
      }
    </ng-template>
  `,
  styles: `
    .pager { display: flex; align-items: center; justify-content: flex-end; gap: 8px; padding: 12px 16px 0; color: var(--ink-3); font-size: 13.5px; }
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
  readonly pageChange = output<number>();
  readonly actionsTpl = input<TemplateRef<{ $implicit: Row }> | null>(null);

  protected readonly from = computed(() => (this.total() === 0 ? 0 : this.page() * this.size() + 1));
  protected readonly to = computed(() => Math.min(this.total(), (this.page() + 1) * this.size()));
  protected readonly tableCols = computed<TableColumn<Row>[]>(() => [
    ...this.cols(),
    ...(this.actionsTpl() ? [{ key: '_actions', label: 'Actions', align: 'end' as const }] : []),
  ]);
  protected kindOf(key: string): string { return this.cols().find((c) => c.key === key)?.kind ?? 'text'; }
  protected fmtTime(v: unknown): string { return formatDateTime(v as string); }
  protected toneOf(v: unknown) { return tone(String(v)); }
  protected labelOf(v: unknown) { return label(v as string); }
}
