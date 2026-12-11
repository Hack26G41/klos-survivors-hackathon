import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Api, PageOf } from '../core/api';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Panel } from '../ui';

@Component({
  selector: 'app-finance-history',
  imports: [PageFrame, Panel, Grid],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Finance history" subtitle="Paid requests you have decided." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Finance decisions" emptyText="No decisions yet." [page]="0" [size]="100" [total]="0" /></ui-panel>
    </app-page>
  `,
})
export class FinanceHistory {
  private readonly api = inject(Api);
  protected readonly cols: GridCol[] = [
    { key: 'requestId', label: 'Request', kind: 'mono' }, { key: 'employeeName', label: 'Employee' }, { key: 'costEur', label: 'Cost', kind: 'eur', align: 'end' },
    { key: 'decision', label: 'Decision', kind: 'badge' }, { key: 'date', label: 'Date', kind: 'date' },
  ];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/approvals', { size: 100 }));
}
