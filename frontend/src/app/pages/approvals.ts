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
import { ROLE_PREFIX } from '../core/auth';

const REQ_COLS: GridCol[] = [
  { key: 'id', label: 'Request', kind: 'mono' }, { key: 'employeeName', label: 'Employee' }, { key: 'courseTitle', label: 'Course / certification' },
  { key: 'costEur', label: 'Cost', kind: 'eur', align: 'end' }, { key: 'requestDate', label: 'Requested', kind: 'date' },
  { key: 'waiting', label: 'Waiting' }, { key: 'sla', label: 'SLA', kind: 'badge' },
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
            [selectable]="true" rowKey="id" rowLabelKey="id" [(selected)]="selected"
            [exportRows]="exportQueue" [page]="queue.data()?.page ?? 0" [size]="size()" [total]="queue.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)">
            <button bulk ui-button size="sm" variant="primary" type="button" [disabled]="selected().length === 0" (click)="bulkOpen.set(true)">{{ 'Approve selected (zero cost)' | tx }}</button>
          </app-grid>
        </ui-panel>
      } @else {
        <ui-panel [flush]="true">
          <app-grid [cols]="histCols" [rows]="hist.data()?.items ?? []" caption="My decisions" emptyText="No decisions yet." [loading]="hist.loading()" />
        </ui-panel>
      }
    </app-page>
    <ng-template #act let-r>
      <div class="row">
        <a ui-button size="sm" variant="ghost" [routerLink]="[base(), r['id']]">{{ 'Details' | tx }}</a>
        <button ui-button size="sm" variant="primary" (click)="open(r, 'APPROVED')">{{ 'Approve' | tx }}</button>
        <button ui-button size="sm" variant="danger" (click)="open(r, 'REJECTED')">{{ 'Reject' | tx }}</button>
      </div>
    </ng-template>
    <ui-modal [(open)]="dlg" [heading]="(decision() === 'APPROVED' ? 'Approve ' : 'Reject ') + (target()?.['id'] ?? '')" description="Your decision is recorded in the audit log.">
      @if (target()?.['delegated']) { <p class="note">{{ 'You are deciding on behalf of' | tx }} {{ target()?.['onBehalfOf'] }}.</p> }
      <ui-textarea [label]="decision() === 'REJECTED' ? 'Reason for rejecting (required, shown to the requester)' : 'Comment (optional)'" [rows]="3" [(value)]="comment" [error]="reasonError()" />
      <div footer>
        <button ui-button variant="ghost" (click)="dlg.set(false)">{{ 'Cancel' | tx }}</button>
        <button ui-button [variant]="decision() === 'APPROVED' ? 'primary' : 'danger'" [loading]="busy()" (click)="submit()">{{ decision() === 'APPROVED' ? ('Confirm approval' | tx) : ('Confirm rejection' | tx) }}</button>
      </div>
    </ui-modal>
    <ui-modal [(open)]="bulkOpen" heading="Approve selected requests" description="Only zero-cost requests at your stage can be approved in bulk. Others are skipped and listed.">
      <p>{{ selected().length }} {{ 'requests selected.' | tx }}</p>
      @if (bulkResult(); as r) {
        <ul class="res">@for (x of r; track x.requestId) { <li>{{ x.requestId }}: {{ x.ok ? ('approved' | tx) : (x.message || x.code) }}</li> }</ul>
      }
      <div footer>
        <button ui-button variant="ghost" (click)="closeBulk()">{{ bulkResult() ? ('Close' | tx) : ('Cancel' | tx) }}</button>
        @if (!bulkResult()) { <button ui-button variant="primary" [loading]="busy()" (click)="bulkApprove()">{{ 'Approve' | tx }}</button> }
      </div>
    </ui-modal>
  `,
  styles: `.note { margin: 0 0 10px; color: var(--ink-2); } .res { padding-left: 18px; display: flex; flex-direction: column; gap: 4px; }`,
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
  protected readonly tried = signal(false);
  protected readonly selected = signal<string[]>([]);
  protected readonly bulkOpen = signal(false);
  protected readonly bulkResult = signal<{ requestId: string; ok: boolean; code?: string; message?: string }[] | null>(null);
  protected readonly reasonError = computed(() => (this.decision() === 'REJECTED' && this.tried() && this.comment().trim().length < 3 ? 'Give a reason of at least 3 characters.' : ''));
  protected readonly queue = new Query(() => this.api.get<PageOf<Row>>('/training-requests', { actionable: true, state: 'PENDING', page: this.page(), size: this.size() }));
  protected readonly exportQueue = () => this.api.fetchAll<Row>('/training-requests', { actionable: true, state: 'PENDING' });
  protected readonly hist = new Query(() => this.api.get<PageOf<Row>>('/approvals', { size: 100 }));
  protected readonly queueRows = computed(() => (this.queue.data()?.items ?? []).map((r) => ({
    ...r, waiting: `${r['waitingDays'] ?? 0} d`, sla: r['escalated'] ? 'ESCALATED' : r['delegated'] ? 'DELEGATED' : 'ON_TIME',
  })));
  protected readonly subtitle = computed(() => ({
    MANAGER: 'Requests from your direct reports, first stage.', TRAINING: 'Requests that passed manager approval, or whose requester has no manager on record.',
    FINANCE: 'Paid requests that passed Manager and Training approval.',
  } as Record<string, string>)[this.auth.role() ?? ''] ?? '');
  protected base(): string { return `/${ROLE_PREFIX[this.auth.role() ?? 'MANAGER']}/approvals`; }

  protected open(r: Row, d: 'APPROVED' | 'REJECTED'): void { this.target.set(r); this.decision.set(d); this.comment.set(''); this.tried.set(false); this.dlg.set(true); }
  protected submit(): void {
    const r = this.target()!;
    this.tried.set(true);
    if (this.decision() === 'REJECTED' && this.comment().trim().length < 3) return;
    this.busy.set(true);
    this.act.run(this.api.post('/approvals', { requestId: r['id'], decision: this.decision(), version: r['version'], comment: this.comment().trim() || null }, idemKey()),
      this.decision() === 'APPROVED' ? 'Request approved' : 'Request rejected',
      () => { this.busy.set(false); this.dlg.set(false); this.queue.reload(); this.hist.reload(); },
      () => { this.busy.set(false); this.dlg.set(false); this.queue.reload(); });
  }
  protected bulkApprove(): void {
    this.busy.set(true);
    this.act.run(this.api.post<{ approved: number; results: { requestId: string; ok: boolean; code?: string; message?: string }[] }>('/approvals/bulk', { requestIds: this.selected() }), 'Bulk approval finished',
      (r) => { this.busy.set(false); this.bulkResult.set(r.results); this.selected.set([]); this.queue.reload(); this.hist.reload(); }, () => this.busy.set(false));
  }
  protected closeBulk(): void { this.bulkOpen.set(false); this.bulkResult.set(null); }
}

interface Comment { id: string; author: string | null; role: string; body: string; createdAt: string; mine: boolean }

/** One request: summary, decisions with reasons, SLA, and the comment thread. Used by every role. */
@Component({
  selector: 'app-request-detail',
  imports: [Tx, PageFrame, Panel, Badge, DatePipe, DecimalPipe, RouterLink, Button, Textarea, Modal],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page [title]="'Request ' + id()" subtitle="Cost, justification, decisions and discussion." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions><a ui-button [routerLink]="back()">{{ 'Back' | tx }}</a>
        <a ui-button variant="soft" [routerLink]="assistantLink()" [queryParams]="{ q: assistantQuestion() }">{{ 'Ask the assistant' | tx }}</a>
        @if (q.data()?.['state'] === 'PENDING' && auth.role() === 'EMPLOYEE') { <button ui-button variant="danger" type="button" (click)="withdrawing.set(true)">{{ 'Withdraw request' | tx }}</button> }</div>
      <ui-modal [(open)]="withdrawing" heading="Withdraw request" description="A withdrawn request cannot be reopened; you can submit a new one.">
        <div class="row"><button ui-button variant="ghost" type="button" (click)="withdrawing.set(false)">{{ 'Cancel' | tx }}</button><button ui-button variant="danger" type="button" (click)="withdraw()">{{ 'Withdraw request' | tx }}</button></div>
      </ui-modal>
      @if (q.data(); as r) {
        <ui-panel heading="Summary">
          <dl class="dl">
            <dt>{{ 'Employee' | tx }}</dt><dd>{{ r['employeeName'] }}</dd><dt>{{ 'Course' | tx }}</dt><dd>{{ r['courseTitle'] ?? r['certificationId'] ?? '—' }}</dd>
            <dt>{{ 'Cost' | tx }}</dt><dd>{{ $any(r['costEur']) | number: '1.0-2' }} €</dd><dt>{{ 'Duration' | tx }}</dt><dd>{{ r['durationHours'] ?? '—' }} h</dd>
            <dt>{{ 'Requested' | tx }}</dt><dd>{{ $any(r['requestDate']) | date: 'yyyy-MM-dd' }}</dd>
            <dt>{{ 'State' | tx }}</dt><dd><ui-badge [tone]="tone($any(r['state']))">{{ label($any(r['state'])) }}</ui-badge>
              @if (r['state'] === 'PENDING') { · {{ 'waiting for' | tx }} {{ label($any(r['currentStage'])) }}, {{ r['waitingDays'] }} {{ 'days' | tx }}
                @if (r['escalated']) { <ui-badge tone="warning">{{ 'Escalated' | tx }}</ui-badge> } }</dd>
            @if (r['managerStageSkipped']) { <dt></dt><dd class="muted">{{ 'No active manager on record, so the Manager stage is skipped and Training decides.' | tx }}</dd> }
            <dt>{{ 'Justification' | tx }}</dt><dd>{{ r['justification'] ?? '—' }}</dd><dt>{{ 'Cost centre' | tx }}</dt><dd>{{ r['costCenter'] ?? '—' }}</dd>
          </dl>
        </ui-panel>
        <ui-panel heading="Decisions so far">
          <ol class="dec">
            @for (d of $any(r['decisions']); track d.sequence) {
              <li>{{ d.sequence }}. {{ label(d.role) }} — <ui-badge [tone]="tone(d.decision)">{{ label(d.decision) }}</ui-badge> {{ 'on' | tx }} {{ d.date }}
                @if (d.actorName) { {{ 'by' | tx }} {{ d.actorName }} }@if (d.onBehalfOf) { ({{ 'on behalf of' | tx }} {{ d.onBehalfOf }}) }
                @if (d.comment) { <blockquote class="why"><span class="visually-hidden">{{ (d.decision === 'REJECTED' ? 'Reason' : 'Comment') | tx }}: </span>{{ d.comment }}</blockquote> }
              </li>
            } @empty { <li>{{ 'No decisions yet.' | tx }}</li> }
          </ol>
        </ui-panel>
        <ui-panel heading="Discussion" [subheading]="'Visible to everyone who can see this request.'">
          <ul class="thread" [attr.aria-label]="'Comments'">
            @for (c of comments.data() ?? []; track c.id) {
              <li [class.mine]="c.mine"><strong>{{ c.author }}</strong> <span class="meta">{{ label(c.role) }} · {{ c.createdAt | date: 'yyyy-MM-dd HH:mm' }}</span><p>{{ c.body }}</p></li>
            } @empty { <li class="meta">{{ 'No comments yet.' | tx }}</li> }
          </ul>
          <form (submit)="$event.preventDefault(); send()">
            <ui-textarea label="Add a comment" [rows]="2" [(value)]="draft" [error]="draftError()" />
            <div class="row"><button ui-button variant="primary" type="submit" [loading]="sending()" [disabled]="!draft().trim()">{{ 'Post comment' | tx }}</button></div>
          </form>
        </ui-panel>
      }
    </app-page>
  `,
  styles: `.dl { display: grid; grid-template-columns: 140px 1fr; gap: 8px 16px; } dt { color: var(--ink-3); font-weight: 600; } dd { margin: 0; } .dec { padding-left: 18px; display: flex; flex-direction: column; gap: 10px; }
    .why { margin: 6px 0 0; padding: 6px 12px; border-left: 3px solid var(--line-strong); color: var(--ink-2); } .thread { list-style: none; padding: 0; margin: 0 0 14px; display: flex; flex-direction: column; gap: 10px; }
    .thread li { padding: 10px 12px; border: 1px solid var(--line); border-radius: 10px; } .thread li.mine { background: var(--brand-softer); } .thread p { margin: 4px 0 0; white-space: pre-wrap; overflow-wrap: anywhere; } .meta { color: var(--ink-3); font-size: 13px; }`,
})
export class RequestDetail {
  readonly id = input.required<string>();
  private readonly api = inject(Api); private readonly act = inject(Act); protected readonly auth = inject(Auth);
  protected readonly q = new Query<Row>(() => this.api.get<Row>(`/training-requests/${this.id()}`));
  protected readonly withdrawing = signal(false);
  protected assistantLink(): string[] { return ['/', ROLE_PREFIX[this.auth.role() ?? 'EMPLOYEE'], 'assistant']; }
  protected assistantQuestion(): string { return `Show request ${this.id()}`; }
  protected withdraw(): void { this.withdrawing.set(false); this.act.run(this.api.post(`/training-requests/${this.id()}/withdraw`), 'Request withdrawn', () => this.q.reload()); }
  protected readonly comments = new Query<Comment[]>(() => this.api.get<Comment[]>(`/training-requests/${this.id()}/comments`));
  protected readonly draft = signal(''); protected readonly sending = signal(false); protected readonly draftError = signal('');
  protected readonly tone = tone; protected readonly label = label;
  protected back(): string { const r = this.auth.role() ?? 'EMPLOYEE'; return `/${ROLE_PREFIX[r]}/${r === 'EMPLOYEE' ? 'requests' : 'approvals'}`; }
  protected send(): void {
    this.sending.set(true); this.draftError.set('');
    this.act.run(this.api.post(`/training-requests/${this.id()}/comments`, { body: this.draft().trim() }), 'Comment posted', () => { this.sending.set(false); this.draft.set(''); this.comments.reload(); },
      (_m, p) => { this.sending.set(false); this.draftError.set(p.fieldErrors?.['body'] === 'too_long' ? 'Comments are limited to 1000 characters.' : ''); });
  }
}
