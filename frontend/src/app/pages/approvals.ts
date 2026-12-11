import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { Act, idemKey } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { UrlState } from '../core/url-state';
import { label, tone } from '../core/status';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Badge, Button, Modal, Panel, Tabs, Textarea } from '../ui';

const REQ_COLS: GridCol[] = [
  { key: 'id', label: 'Request', kind: 'mono' }, { key: 'employeeName', label: 'Employee' }, { key: 'courseTitle', label: 'Course / certification' },
  { key: 'costEur', label: 'Cost', kind: 'eur', align: 'end' }, { key: 'requestDate', label: 'Requested', kind: 'date' },
  { key: 'currentStage', label: 'Stage', kind: 'badge' }, { key: 'state', label: 'State', kind: 'badge' },
];

/** Manager / Training / Finance approval queue. The server enforces stage, scope and optimistic version; this only presents it. */
@Component({
  selector: 'app-approvals',
  imports: [Tx, PageFrame, Grid, Tabs, Button, Modal, Textarea, Panel, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Approvals" [subtitle]="subtitle()" [loading]="queue.loading()" [error]="queue.error()" [hasData]="queue.data() !== null" [retryable]="true" (retry)="queue.reload()">
      <ui-tabs [tabs]="tabs" [(active)]="tab" label="Approval views" />
      @if (tab() === 'queue') {
        <ui-panel [flush]="true">
          <app-grid [cols]="cols" [rows]="queueRows()" caption="Requests awaiting my decision" emptyText="No requests are waiting for you." [actionsTpl]="act" [loading]="queue.loading()" [(sort)]="sort"
            [exportRows]="exportQueue" [page]="queue.data()?.page ?? 0" [size]="size()" [total]="queue.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" />
        </ui-panel>
      } @else {
        <ui-panel [flush]="true">
          <app-grid [cols]="histCols" [rows]="hist.data()?.items ?? []" caption="My decisions" emptyText="No decisions yet." [loading]="hist.loading()" />
        </ui-panel>
      }
    </app-page>
    <ng-template #act let-r>
      <div class="row">
        @if (auth.role() === 'FINANCE') { <a ui-button size="sm" variant="ghost" [routerLink]="['/finance/approvals', r['id']]">{{ 'Details' | tx }}</a> }
        <button ui-button size="sm" variant="primary" (click)="open(r, 'APPROVED')">{{ 'Approve' | tx }}</button>
        <button ui-button size="sm" variant="danger" (click)="open(r, 'REJECTED')">{{ 'Reject' | tx }}</button>
      </div>
    </ng-template>
    <ui-modal [(open)]="dlg" [heading]="(decision() === 'APPROVED' ? 'Approve ' : 'Reject ') + (target()?.['id'] ?? '')" description="Your decision is recorded in the audit log.">
      <ui-textarea label="Comment (optional)" [rows]="3" [(value)]="comment" />
      <div footer>
        <button ui-button variant="ghost" (click)="dlg.set(false)">{{ 'Cancel' | tx }}</button>
        <button ui-button [variant]="decision() === 'APPROVED' ? 'primary' : 'danger'" [loading]="busy()" (click)="submit()">Confirm {{ decision() === 'APPROVED' ? 'approval' : 'rejection' }}</button>
      </div>
    </ui-modal>
  `,
})
export class Approvals {
  protected readonly auth = inject(Auth);
  private readonly api = inject(Api);
  private readonly act = inject(Act);
  protected readonly cols = REQ_COLS;
  protected readonly histCols: GridCol[] = [
    { key: 'requestId', label: 'Request', kind: 'mono' }, { key: 'employeeName', label: 'Employee' }, { key: 'role', label: 'Stage', kind: 'badge' },
    { key: 'decision', label: 'Decision', kind: 'badge' }, { key: 'date', label: 'Date', kind: 'date' }, { key: 'costEur', label: 'Cost', kind: 'eur', align: 'end' },
  ];
  protected readonly tabs = [{ id: 'queue', label: 'Awaiting me' }, { id: 'history', label: 'History' }];
  readonly initialTab = input('queue', { alias: 'tab0' });
  protected readonly u = new UrlState({ tab: 'queue', page: 0, size: 25, sort: '' }, { pageKey: 'page', keepPage: ['sort'] });
  protected readonly tab = this.u.v.tab; protected readonly page = this.u.v.page; protected readonly size = this.u.v.size; protected readonly sort = this.u.v.sort;
  protected readonly dlg = signal(false);
  protected readonly busy = signal(false);
  protected readonly target = signal<Row | null>(null);
  protected readonly decision = signal<'APPROVED' | 'REJECTED'>('APPROVED');
  protected readonly comment = signal('');
  protected readonly queue = new Query(() => this.api.get<PageOf<Row>>('/training-requests', { actionable: true, state: 'PENDING', page: this.page(), size: this.size() }));
  protected readonly exportQueue = () => this.api.fetchAll<Row>('/training-requests', { actionable: true, state: 'PENDING' });
  protected readonly hist = new Query(() => this.api.get<PageOf<Row>>('/approvals', { size: 100 }));
  protected readonly queueRows = computed(() => this.queue.data()?.items ?? []);
  protected readonly subtitle = computed(() => ({
    MANAGER: 'Requests from your direct reports, first stage.', TRAINING: 'Requests that passed manager approval.',
    FINANCE: 'Paid requests that passed Manager and Training approval.',
  } as Record<string, string>)[this.auth.role() ?? ''] ?? '');

  protected open(r: Row, d: 'APPROVED' | 'REJECTED'): void { this.target.set(r); this.decision.set(d); this.comment.set(''); this.dlg.set(true); }
  protected submit(): void {
    const r = this.target()!;
    this.busy.set(true);
    this.act.run(this.api.post('/approvals', { requestId: r['id'], decision: this.decision(), version: r['version'], comment: this.comment() || null }, idemKey()),
      this.decision() === 'APPROVED' ? 'Request approved' : 'Request rejected',
      () => { this.busy.set(false); this.dlg.set(false); this.queue.reload(); this.hist.reload(); },
      () => { this.busy.set(false); this.dlg.set(false); this.queue.reload(); });
  }
}

@Component({
  selector: 'app-request-detail',
  imports: [Tx, PageFrame, Panel, Badge, DatePipe, DecimalPipe, RouterLink, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page [title]="'Request ' + id()" subtitle="Cost, justification and prior decisions." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions><a ui-button routerLink="/finance/approvals">{{ 'Back to queue' | tx }}</a></div>
      @if (q.data(); as r) {
        <ui-panel heading="Summary">
          <dl class="dl">
            <dt>Employee</dt><dd>{{ r['employeeName'] }}</dd><dt>Course</dt><dd>{{ r['courseTitle'] }}</dd>
            <dt>Cost</dt><dd>{{ $any(r['costEur']) | number: '1.0-2' }} €</dd><dt>Duration</dt><dd>{{ r['durationHours'] ?? '—' }} h</dd>
            <dt>Requested</dt><dd>{{ $any(r['requestDate']) | date: 'yyyy-MM-dd' }}</dd><dt>State</dt><dd><ui-badge [tone]="tone($any(r['state']))">{{ label($any(r['state'])) }}</ui-badge></dd>
            <dt>Justification</dt><dd>{{ r['justification'] ?? '—' }}</dd><dt>Cost centre</dt><dd>{{ r['costCenter'] ?? '—' }}</dd>
          </dl>
        </ui-panel>
        <ui-panel heading="Decisions so far">
          <ol class="dec">
            @for (d of $any(r['decisions']); track d.sequence) { <li>{{ d.sequence }}. {{ d.role }} — <ui-badge [tone]="tone(d.decision)">{{ label(d.decision) }}</ui-badge> on {{ d.date }}</li> }
            @empty { <li>No decisions yet.</li> }
          </ol>
        </ui-panel>
      }
    </app-page>
  `,
  styles: `.dl { display: grid; grid-template-columns: 140px 1fr; gap: 8px 16px; } dt { color: var(--ink-3); font-weight: 600; } dd { margin: 0; } .dec { padding-left: 18px; display: flex; flex-direction: column; gap: 8px; }`,
})
export class RequestDetail {
  readonly id = input.required<string>();
  private readonly api = inject(Api);
  protected readonly q = new Query<Row>(() => this.api.get<Row>(`/training-requests/${this.id()}`));
  protected readonly tone = tone; protected readonly label = label;
}
