import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { of } from 'rxjs';
import { RouterLink } from '@angular/router';
import { Act } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Badge, Button, Input, Modal, Panel, Select } from '../ui';
import { tone } from '../core/status';

const short = (v: unknown): string => { const s = v == null ? '' : String(v); return s.length > 70 ? s.slice(0, 70) + '…' : s; };

/* ------------------------------------------------------------ Imports */
@Component({
  selector: 'app-imports',
  imports: [PageFrame, Panel, Grid, Button, Modal, Select],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Imports" subtitle="Load source files in dependency order. Re-importing the same file is a no-op; rejected rows are listed as diagnostics." [loading]="q.loading()" [error]="q.error()">
      <div actions><button ui-button variant="primary" [loading]="running()" (click)="runAll()">Run all from data folder</button></div>
      <ui-panel heading="Upload a file" subheading="Choose the source it represents. Files stay on the server; nothing is committed to Git.">
        <div class="row up">
          <ui-select label="Source" [options]="adapterOptions()" [(value)]="adapter" />
          <label class="file"><span class="visually-hidden">File</span><input type="file" (change)="pick($event)" accept=".csv,.xlsx" /></label>
          <button ui-button [disabled]="!file() || !adapter()" [loading]="uploading()" (click)="upload()">Upload and import</button>
        </div>
      </ui-panel>
      <ui-panel heading="Import runs" [flush]="true">
        <app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Import jobs" [actionsTpl]="act" [page]="page()" [size]="25" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r>@if (+(r['rowsRejected'] ?? 0) > 0 || +(r['diagnostics'] ?? 0) > 0) { <button ui-button size="sm" (click)="diag(r)">Diagnostics</button> }</ng-template>
    <ui-modal [(open)]="dOpen" [heading]="'Diagnostics: ' + (sel()?.['adapter'] ?? '')" width="760px">
      <app-grid [cols]="dCols" [rows]="d.data()?.items ?? []" caption="Diagnostics" emptyText="No diagnostics." [page]="0" [size]="100" [total]="0" />
    </ui-modal>
  `,
  styles: `.up { align-items: flex-end; flex-wrap: wrap; }`,
})
export class Imports {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly page = signal(0); protected readonly running = signal(false); protected readonly uploading = signal(false);
  protected readonly adapter = signal(''); protected readonly file = signal<File | null>(null);
  protected readonly dOpen = signal(false); protected readonly sel = signal<Row | null>(null);
  protected readonly cols: GridCol[] = [
    { key: 'adapter', label: 'Source', kind: 'mono' }, { key: 'fileName', label: 'File' }, { key: 'status', label: 'Status', kind: 'badge' },
    { key: 'rowsRead', label: 'Read', kind: 'num', align: 'end' }, { key: 'rowsLoaded', label: 'Loaded', kind: 'num', align: 'end' },
    { key: 'rowsRejected', label: 'Rejected', kind: 'num', align: 'end' }, { key: 'startedAt', label: 'Started', kind: 'date' },
  ];
  protected readonly dCols: GridCol[] = [{ key: 'severity', label: 'Severity', kind: 'badge' }, { key: 'code', label: 'Code', kind: 'mono' }, { key: 'rowRef', label: 'Row' }, { key: 'message', label: 'Message' }];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/imports', { page: this.page() }));
  private readonly adapters = new Query(() => this.api.get<{ adapter: string }[]>('/imports/adapters'));
  protected readonly adapterOptions = computed(() => [{ value: '', label: 'Select source…' }, ...(this.adapters.data() ?? []).map((a) => ({ value: a.adapter, label: a.adapter }))]);
  private readonly selId = signal('');
  protected readonly d = new Query<PageOf<Row>>(() => (this.selId() ? this.api.get<PageOf<Row>>(`/imports/${this.selId()}/diagnostics`, { size: 100 }) : of({ items: [], page: 0, size: 100, total: 0 })));
  protected pick(e: Event): void { this.file.set((e.target as HTMLInputElement).files?.[0] ?? null); }
  protected runAll(): void { this.running.set(true); this.acts.run(this.api.post('/imports/run'), 'Import run finished', () => { this.running.set(false); this.q.reload(); }, () => this.running.set(false)); }
  protected upload(): void {
    const fd = new FormData(); fd.append('adapter', this.adapter()); fd.append('file', this.file()!);
    this.uploading.set(true);
    this.acts.run(this.api.upload('/imports', fd), 'File imported', () => { this.uploading.set(false); this.q.reload(); }, () => this.uploading.set(false));
  }
  protected diag(r: Row): void { this.sel.set(r); this.selId.set(String(r['id'])); this.dOpen.set(true); }
}

/* -------------------------------------------------------------- IFCAM */
@Component({
  selector: 'app-ifcam',
  imports: [PageFrame, Panel, Grid, Button, RouterLink, Input],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="IFCAM synchronization" subtitle="Reconcile the previous IFCAM directory with HR. Produces the directory CSV and a Change Report." [loading]="q.loading()" [error]="q.error()">
      <ui-panel heading="Run a synchronization" subheading="The same inputs and reference date return the existing run instead of creating a duplicate.">
        <div class="row up">
          <ui-input label="Reference date (optional, YYYY-MM-DD)" [(value)]="refDate" />
          <button ui-button variant="primary" [loading]="busy()" (click)="run()">Run synchronization</button>
        </div>
      </ui-panel>
      <ui-panel heading="Runs" [flush]="true"><app-grid [cols]="cols" [rows]="rows()" caption="IFCAM synchronization runs" [actionsTpl]="act" emptyText="No runs yet." [page]="0" [size]="100" [total]="0" /></ui-panel>
    </app-page>
    <ng-template #act let-r>
      <div class="row">
        <a ui-button size="sm" [routerLink]="['/training/ifcam', r['id'], 'changes']">Changes</a>
        <button ui-button size="sm" (click)="dl(r, 'directory.csv')">Directory CSV</button>
        <button ui-button size="sm" (click)="dl(r, 'changes.csv')">Change report</button>
      </div>
    </ng-template>
  `,
  styles: `.up { align-items: flex-end; flex-wrap: wrap; }`,
})
export class Ifcam {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly refDate = signal(''); protected readonly busy = signal(false);
  protected readonly cols: GridCol[] = [
    { key: 'createdAt', label: 'Run at', kind: 'date' }, { key: 'referenceDate', label: 'Reference date', kind: 'date' }, { key: 'status', label: 'Status', kind: 'badge' },
    { key: 'rows', label: 'Rows', kind: 'num', align: 'end' }, { key: 'added', label: 'Added', kind: 'num', align: 'end' }, { key: 'modified', label: 'Modified', kind: 'num', align: 'end' },
    { key: 'removed', label: 'Removed', kind: 'num', align: 'end' }, { key: 'exceptionCount', label: 'Exceptions', kind: 'num', align: 'end' },
  ];
  protected readonly q = new Query(() => this.api.get<Row[]>('/ifcam/synchronizations'));
  protected readonly rows = computed<Row[]>(() => (this.q.data() ?? []).map((r) => ({ ...r, exceptionCount: ((r['exceptions'] as unknown[]) ?? []).length })));
  protected run(): void {
    this.busy.set(true);
    this.acts.run(this.api.post('/ifcam/synchronizations', this.refDate() ? { referenceDate: this.refDate() } : {}), 'Synchronization complete', () => { this.busy.set(false); this.q.reload(); }, () => this.busy.set(false));
  }
  protected dl(r: Row, f: string): void { void this.api.download(`/ifcam/synchronizations/${r['id']}/${f}`, `ifcam-${f}`); }
}

@Component({
  selector: 'app-ifcam-changes',
  imports: [PageFrame, Panel, Grid, Select, Input, Button, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Change report" [subtitle]="'Run ' + id() + ' — what changed against the previous directory.'" [loading]="q.loading()" [error]="q.error()">
      <div actions><a ui-button routerLink="/training/ifcam">Back to runs</a></div>
      <div class="row filters">
        <ui-select label="Action" [options]="actions" [(value)]="action" />
        <ui-input label="Field" [(value)]="field" />
        <ui-input label="ExternalId" [(value)]="externalId" />
      </div>
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Changes" [page]="page()" [size]="25" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" /></ui-panel>
    </app-page>
  `,
  styles: `.filters { align-items: flex-end; flex-wrap: wrap; }`,
})
export class IfcamChanges {
  readonly id = input.required<string>();
  private readonly api = inject(Api);
  protected readonly page = signal(0); protected readonly action = signal(''); protected readonly field = signal(''); protected readonly externalId = signal('');
  protected readonly actions = [{ value: '', label: 'All actions' }, { value: 'Added', label: 'Added' }, { value: 'Modified', label: 'Modified' }, { value: 'Removed', label: 'Removed' }];
  protected readonly cols: GridCol[] = [
    { key: 'externalId', label: 'ExternalId', kind: 'mono' }, { key: 'action', label: 'Action', kind: 'badge' }, { key: 'field', label: 'Field' },
    { key: 'beforeShort', label: 'Before' }, { key: 'afterShort', label: 'After' },
  ];
  private readonly raw = new Query(() => this.api.get<PageOf<Row>>(`/ifcam/synchronizations/${this.id()}/changes`, { action: this.action(), field: this.field(), externalId: this.externalId(), page: this.page() }));
  protected readonly q = {
    data: computed<PageOf<Row> | null>(() => { const d = this.raw.data(); return d ? { ...d, items: d.items.map((r) => ({ ...r, beforeShort: short(r['before']), afterShort: short(r['after']) })) } : null; }),
    loading: this.raw.loading, error: this.raw.error,
  };
  constructor() { effect(() => { this.action(); this.field(); this.externalId(); untracked(() => this.page.set(0)); }); }
}

/* -------------------------------------------------------- Configuration */
@Component({
  selector: 'app-configuration',
  imports: [PageFrame, Panel, Input, Button, Grid],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Business configuration" subtitle="Changing a value creates a new revision and recalculates compliance. The IFCAM schema and approval stages are fixed." [loading]="q.loading()" [error]="q.error()">
      @if (q.data(); as c) {
        <ui-panel [heading]="'Active revision ' + c['active'].revision" [subheading]="'Recalculation: ' + (c['recalculation']?.status ?? 'n/a')">
          <form class="grid" (submit)="$event.preventDefault(); save()">
            @for (k of fields; track k.key) {
              <ui-input [label]="k.label" [(value)]="form[k.key]" [error]="fe()[k.key] ?? ''" [hint]="k.hint ?? ''" />
            }
            <div class="full row"><button ui-button variant="primary" type="submit" [loading]="busy()">Save as new revision</button><button ui-button type="button" (click)="reset()">Reset form</button></div>
          </form>
        </ui-panel>
        <ui-panel heading="Fixed contract" subheading="Not editable">
          <p><strong>Approval stages:</strong> {{ c['fixed'].approvalStages.join(' → ') }}</p>
          <p><strong>IFCAM columns ({{ c['fixed'].ifcamColumns.length }}):</strong> <code>{{ c['fixed'].ifcamColumns.join(' ; ') }}</code></p>
        </ui-panel>
        <ui-panel heading="Revision history" [flush]="true"><app-grid [cols]="cols" [rows]="c['revisions']" caption="Configuration revisions" [page]="0" [size]="100" [total]="0" /></ui-panel>
      }
    </app-page>
  `,
  styles: `.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 14px; } .full { grid-column: 1 / -1; } code { font-size: 12px; overflow-wrap: anywhere; }`,
})
export class Configuration {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly busy = signal(false); protected readonly fe = signal<Record<string, string>>({});
  protected readonly fields = [
    { key: 'referenceDate', label: 'Reference date' }, { key: 'intervalStart', label: 'Interval start' }, { key: 'intervalEnd', label: 'Interval end' },
    { key: 'shortHours', label: 'Short course threshold (hours)' }, { key: 'warningShortDays', label: 'Warning days — short courses' },
    { key: 'warningLongDays', label: 'Warning days — long courses' }, { key: 'warningCertDays', label: 'Warning days — certifications' },
    { key: 'initialDeadlineDays', label: 'Initial deadline (days)' }, { key: 'reminderDays', label: 'Reminder interval (days)' },
    { key: 'trainingApproverEmail', label: 'Training approver email', hint: 'Empty = any Training user' }, { key: 'financeApproverEmail', label: 'Finance approver email', hint: 'Empty = any Finance user' },
  ];
  protected readonly form: Record<string, ReturnType<typeof signal<string>>> = Object.fromEntries(this.fields.map((f) => [f.key, signal('')]));
  protected readonly cols: GridCol[] = [
    { key: 'revision', label: 'Rev', kind: 'num', align: 'end' }, { key: 'active', label: 'Active', kind: 'bool' }, { key: 'referenceDate', label: 'Reference date' },
    { key: 'shortHours', label: 'Short h', kind: 'num' }, { key: 'warningShortDays', label: 'Warn short', kind: 'num' }, { key: 'warningLongDays', label: 'Warn long', kind: 'num' },
    { key: 'warningCertDays', label: 'Warn cert', kind: 'num' }, { key: 'changedBy', label: 'Changed by' }, { key: 'changedAt', label: 'At' },
  ];
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/configuration'));
  constructor() { effect(() => { const d = this.q.data(); if (d) untracked(() => this.fill(d['active'])); }); }
  private fill(a: Record<string, unknown>): void { for (const f of this.fields) this.form[f.key].set(a[f.key] == null ? '' : String(a[f.key])); }
  protected reset(): void { const d = this.q.data(); if (d) this.fill(d['active']); }
  protected save(): void {
    const body: Record<string, unknown> = { expectedRevision: this.q.data()!['active'].revision };
    for (const f of this.fields) {
      const v = this.form[f.key]().trim();
      if (['trainingApproverEmail', 'financeApproverEmail'].includes(f.key)) body[f.key] = v || null;
      else if (/Days$|Hours$/.test(f.key)) body[f.key] = v === '' ? null : Number(v);
      else body[f.key] = v;
    }
    this.busy.set(true); this.fe.set({});
    this.acts.run(this.api.put('/configuration', body), 'Configuration saved and compliance recalculated', () => { this.busy.set(false); this.q.reload(); }, () => { this.busy.set(false); });
  }
}

/* --------------------------------------------------------------- Audit */
@Component({
  selector: 'app-audit',
  imports: [PageFrame, Panel, Grid, Input],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Audit log" subtitle="Who did what, when. Denied attempts are recorded with the outcome DENIED." [loading]="q.loading()" [error]="q.error()">
      <div class="row filters"><ui-input label="Action" [(value)]="action" /><ui-input label="Entity type" [(value)]="entityType" /></div>
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Audit events" [page]="page()" [size]="25" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" /></ui-panel>
    </app-page>
  `,
  styles: `.filters { align-items: flex-end; }`,
})
export class Audit {
  private readonly api = inject(Api);
  protected readonly page = signal(0); protected readonly action = signal(''); protected readonly entityType = signal('');
  protected readonly cols: GridCol[] = [
    { key: 'at', label: 'When', kind: 'datetime' }, { key: 'actorName', label: 'Actor' }, { key: 'actorRole', label: 'Role' }, { key: 'action', label: 'Action', kind: 'mono' },
    { key: 'entityType', label: 'Entity' }, { key: 'entityId', label: 'Id', kind: 'mono' }, { key: 'outcome', label: 'Outcome', kind: 'badge' },
  ];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/audit', { action: this.action(), entityType: this.entityType(), page: this.page() }));
  constructor() { effect(() => { this.action(); this.entityType(); untracked(() => this.page.set(0)); }); }
}

/* ------------------------------------------------------------- Reports */
@Component({
  selector: 'app-reports',
  imports: [PageFrame, Panel, Button, Input],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Reports" subtitle="CSV exports. Text cells that start with a formula character are neutralised.">
      <ui-panel heading="Learning activity" subheading="Hours, participations and completion per employee in the interval.">
        <div class="row up"><ui-input label="From" [(value)]="from" /><ui-input label="To" [(value)]="to" /><button ui-button variant="primary" (click)="learning()">Download CSV</button></div>
      </ui-panel>
      <ui-panel heading="Compliance" subheading="Every obligation with its computed status.">
        <button ui-button variant="primary" (click)="compliance()">Download CSV</button>
      </ui-panel>
    </app-page>
  `,
  styles: `.up { align-items: flex-end; flex-wrap: wrap; }`,
})
export class Reports {
  private readonly api = inject(Api);
  protected readonly from = signal(''); protected readonly to = signal('');
  protected learning(): void { void this.api.download('/reports/learning', 'learning.csv', { from: this.from(), to: this.to() }); }
  protected compliance(): void { void this.api.download('/reports/compliance', 'compliance.csv'); }
}
void [DatePipe, RouterLink, Badge, Modal, Select, tone];
