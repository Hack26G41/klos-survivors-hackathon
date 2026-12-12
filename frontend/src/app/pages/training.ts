import { mapServerErrors, validateConfig, validateDateRange, validateIfcamDate } from '../core/validators';
import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { of } from 'rxjs';
import { RouterLink } from '@angular/router';
import { Act } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Badge, Button, Input, Modal, Panel, Select, Switch } from '../ui';
import { Impact } from '../shared/impact';
import { label, tone } from '../core/status';
import { UrlState } from '../core/url-state';

const short = (v: unknown): string => { const s = v == null ? '' : String(v); return s.length > 70 ? s.slice(0, 70) + '…' : s; };

/* ------------------------------------------------------------ Imports */
@Component({
  selector: 'app-imports',
  imports: [Tx, PageFrame, Panel, Grid, Button, Modal, Select, Badge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Imports" subtitle="Load source files in dependency order. Re-importing the same file is a no-op; rejected rows are listed as diagnostics." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions><button ui-button variant="primary" [loading]="running()" (click)="runAll()">{{ 'Run all from data folder' | tx }}</button></div>
      <ui-panel heading="Upload a file" subheading="Choose the source it represents. Files stay on the server; nothing is committed to Git.">
        <div class="row up">
          <ui-select label="Source" [options]="adapterOptions()" [(value)]="adapter" />
          <label class="file"><span class="visually-hidden">File</span><input type="file" (change)="pick($event)" accept=".csv,.xlsx" /></label>
          <button ui-button [disabled]="!file() || !adapter()" [loading]="previewing()" (click)="dryRun()">{{ 'Preview (dry run)' | tx }}</button>
          <button ui-button variant="primary" [disabled]="!file() || !adapter()" [loading]="uploading()" (click)="upload()">{{ 'Upload and import' | tx }}</button>
        </div>
        @if (!file() || !adapter()) { <p class="muted">{{ 'Choose a source and a file to enable the upload.' | tx }}</p> }
        @if (dry(); as r) {
          <section class="dry" aria-live="polite" [attr.aria-label]="'Dry run result'">
            <p><strong>{{ 'Nothing was saved.' | tx }}</strong> {{ r['adapter'] }} · {{ r['fileName'] }}
              <ui-badge [tone]="r['status'] === 'WOULD_FAIL' ? 'danger' : 'success'">{{ r['status'] === 'WOULD_FAIL' ? ('Would fail' | tx) : ('Would complete' | tx) }}</ui-badge></p>
            <p>{{ 'Rows read' | tx }}: <strong>{{ r['rowsRead'] }}</strong> · {{ 'Would load' | tx }}: <strong>{{ r['rowsLoaded'] }}</strong> · {{ 'Would reject' | tx }}: <strong>{{ r['rowsRejected'] }}</strong></p>
            @if (r['alreadyImported']) { <p class="muted">{{ 'This exact file was already imported; uploading it again is a no-op.' | tx }}</p> }
            @if ($any(r['diagnostics']).length) {
              <app-grid [cols]="dryCols" [rows]="$any(r['diagnostics'])" caption="Dry run diagnostics" [tools]="false" [page]="0" [size]="200" [total]="0" />
              @if (+$any(r['diagnosticsTotal']) > $any(r['diagnostics']).length) { <p class="muted">{{ 'Showing the first 200 diagnostics.' | tx }}</p> }
            }
          </section>
        }
      </ui-panel>
      <ui-panel heading="Import runs" [flush]="true">
        <app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Import jobs" [actionsTpl]="act" [loading]="q.loading()" [exportRows]="exportAll" [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r>@if (+(r['rowsRejected'] ?? 0) > 0 || +(r['diagnostics'] ?? 0) > 0) { <button ui-button size="sm" (click)="diag(r)">{{ 'Diagnostics' | tx }}</button> }</ng-template>
    <ui-modal [(open)]="dOpen" [heading]="'Diagnostics: ' + (sel()?.['adapter'] ?? '')" width="760px">
      <app-grid [cols]="dCols" [rows]="d.data()?.items ?? []" caption="Diagnostics" emptyText="No diagnostics." [page]="0" [size]="100" [total]="0" />
    </ui-modal>
  `,
  styles: `.up { align-items: flex-end; flex-wrap: wrap; } .muted { color: var(--ink-3); font-size: 13px; margin-top: 8px; } .dry { margin-top: 14px; padding-top: 12px; border-top: 1px solid var(--line); } .dry p { margin: 4px 0; }`,
})
export class Imports {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly page = signal(0); protected readonly size = signal(25); protected readonly running = signal(false); protected readonly uploading = signal(false);
  protected readonly adapter = signal(''); protected readonly file = signal<File | null>(null);
  protected readonly dOpen = signal(false); protected readonly sel = signal<Row | null>(null);
  protected readonly cols: GridCol[] = [
    { key: 'adapter', label: 'Source', kind: 'mono' }, { key: 'fileName', label: 'File' }, { key: 'status', label: 'Status', kind: 'badge' },
    { key: 'rowsRead', label: 'Read', kind: 'num', align: 'end' }, { key: 'rowsLoaded', label: 'Loaded', kind: 'num', align: 'end' },
    { key: 'rowsRejected', label: 'Rejected', kind: 'num', align: 'end' }, { key: 'startedAt', label: 'Started', kind: 'date' },
  ];
  protected readonly dCols: GridCol[] = [{ key: 'severity', label: 'Severity', kind: 'badge' }, { key: 'code', label: 'Code', kind: 'mono' }, { key: 'rowRef', label: 'Row' }, { key: 'message', label: 'Message' }];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/imports', { page: this.page(), size: this.size() }));
  protected readonly exportAll = () => this.api.fetchAll<Row>('/imports');
  private readonly adapters = new Query(() => this.api.get<{ adapter: string }[]>('/imports/adapters'));
  protected readonly adapterOptions = computed(() => [{ value: '', label: 'Select source…' }, ...(this.adapters.data() ?? []).map((a) => ({ value: a.adapter, label: a.adapter }))]);
  private readonly selId = signal('');
  protected readonly d = new Query<PageOf<Row>>(() => (this.selId() ? this.api.get<PageOf<Row>>(`/imports/${this.selId()}/diagnostics`, { size: 100 }) : of({ items: [], page: 0, size: 100, total: 0 })));
  protected readonly previewing = signal(false); protected readonly dry = signal<Row | null>(null);
  protected readonly dryCols: GridCol[] = [{ key: 'severity', label: 'Severity', kind: 'badge' }, { key: 'code', label: 'Code', kind: 'mono' }, { key: 'row', label: 'Row' }, { key: 'field', label: 'Field' }, { key: 'message', label: 'Message' }];
  protected pick(e: Event): void { this.file.set((e.target as HTMLInputElement).files?.[0] ?? null); this.dry.set(null); }
  /** Runs the real loader in a transaction the server always rolls back; shows loaded vs rejected rows and diagnostics. */
  protected dryRun(): void {
    const fd = new FormData(); fd.append('adapter', this.adapter()); fd.append('file', this.file()!);
    this.previewing.set(true);
    this.acts.run(this.api.upload<Row>('/imports/dry-run', fd), 'Dry run finished: nothing was saved', (r) => { this.previewing.set(false); this.dry.set(r); }, () => this.previewing.set(false));
  }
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
  imports: [Tx, PageFrame, Panel, Grid, Button, RouterLink, Input, Switch, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="IFCAM synchronization" subtitle="Reconcile the previous IFCAM directory with HR. Produces the directory CSV and a Change Report." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <ui-panel heading="Run a synchronization" subheading="The same inputs and reference date return the existing run instead of creating a duplicate.">
        <div class="row up">
          <ui-input label="Reference date (optional)" type="date" [(value)]="refDate" [error]="dateError()" />
          <button ui-button variant="primary" [loading]="busy()" (click)="run()">{{ 'Run synchronization' | tx }}</button>
        </div>
      </ui-panel>
      <ui-panel heading="Scheduled synchronization" subheading="Runs once a day at the chosen time (server time zone). Identical inputs reuse the existing run.">
        @if (sched.data(); as sc) {
          <div class="row up">
            <ui-switch label="Run automatically" [value]="schedOn()" (valueChange)="schedOn.set($event)" />
            <ui-input label="Time of day" type="text" placeholder="02:00" [(value)]="schedTime" [error]="schedError()" [hint]="'Time zone: ' + sc['timeZone']" />
            <button ui-button variant="primary" (click)="saveSchedule()">{{ 'Save schedule' | tx }}</button>
          </div>
          <p class="muted">
            @if (sc['enabled']) { {{ 'Next run' | tx }}: <strong>{{ sc['nextRun'] | date: 'yyyy-MM-dd HH:mm' }}</strong> } @else { {{ 'The schedule is off; no automatic run is planned.' | tx }} }
            @if (sc['lastAttempt']; as la) { · {{ 'Last scheduled attempt' | tx }}: {{ la['at'] | date: 'yyyy-MM-dd HH:mm' }} — {{ la['status'] === 'OK' ? (la['replayed'] ? ('no change since the last run' | tx) : ('new run created' | tx)) : ('failed' | tx) }} }
          </p>
        }
      </ui-panel>
      <ui-panel heading="Runs" [flush]="true"><app-grid [cols]="cols" [rows]="rows()" caption="IFCAM synchronization runs" [actionsTpl]="act" emptyText="No runs yet." [page]="0" [size]="100" [total]="0" /></ui-panel>
    </app-page>
    <ng-template #act let-r>
      <div class="row">
        <a ui-button size="sm" [routerLink]="['/training/ifcam', r['id'], 'changes']">{{ 'Changes' | tx }}</a>
        <button ui-button size="sm" (click)="dl(r, 'directory.csv')">{{ 'Directory CSV' | tx }}</button>
        <button ui-button size="sm" (click)="dl(r, 'changes.csv')">{{ 'Change report' | tx }}</button>
      </div>
    </ng-template>
  `,
  styles: `.up { align-items: flex-end; flex-wrap: wrap; } .muted { color: var(--ink-3); font-size: 13.5px; margin-top: 10px; }`,
})
export class Ifcam {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly refDate = signal(''); protected readonly busy = signal(false);
  protected readonly cols: GridCol[] = [
    { key: 'createdAt', label: 'Run at', kind: 'date' }, { key: 'referenceDate', label: 'Reference date', kind: 'date' }, { key: 'status', label: 'Status', kind: 'badge' },
    { key: 'rows', label: 'Rows', kind: 'num', align: 'end' }, { key: 'added', label: 'Added', kind: 'num', align: 'end' }, { key: 'modified', label: 'Modified', kind: 'num', align: 'end' },
    { key: 'removed', label: 'Removed', kind: 'num', align: 'end' }, { key: 'exceptionCount', label: 'Exceptions', kind: 'num', align: 'end' }, { key: 'trigger', label: 'Trigger', kind: 'badge' },
  ];
  protected readonly q = new Query(() => this.api.get<Row[]>('/ifcam/synchronizations'));
  protected readonly sched = new Query(() => this.api.get<Record<string, any>>('/ifcam/schedule'));
  protected readonly schedOn = signal(false); protected readonly schedTime = signal('02:00'); protected readonly schedError = signal('');
  constructor() { effect(() => { const d = this.sched.data(); if (d) untracked(() => { this.schedOn.set(!!d['enabled']); this.schedTime.set(String(d['time'])); }); }); }
  protected saveSchedule(): void {
    if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(this.schedTime().trim())) { this.schedError.set('Use 24-hour time, for example 02:00.'); return; }
    this.schedError.set('');
    this.acts.run(this.api.put('/ifcam/schedule', { enabled: this.schedOn(), time: this.schedTime().trim() }), 'Schedule saved', () => this.sched.reload(), (_m, p) => this.schedError.set(p.fieldErrors?.['time'] ? 'Use 24-hour time, for example 02:00.' : ''));
  }
  protected readonly rows = computed<Row[]>(() => (this.q.data() ?? []).map((r) => ({ ...r, exceptionCount: ((r['exceptions'] as unknown[]) ?? []).length })));
  protected readonly attempted = signal(false); protected readonly serverError = signal('');
  protected readonly dateError = computed(() => this.serverError() || (this.attempted() ? validateIfcamDate(this.refDate())['referenceDate'] ?? '' : ''));
  protected run(): void {
    this.attempted.set(true); this.serverError.set('');
    if (Object.keys(validateIfcamDate(this.refDate())).length) return;      // blocked until valid
    this.busy.set(true);
    this.acts.run(this.api.post('/ifcam/synchronizations', this.refDate() ? { referenceDate: this.refDate() } : {}), 'Synchronization complete', () => { this.busy.set(false); this.q.reload(); },
      (_m, p) => { this.busy.set(false); this.serverError.set(p.fieldErrors?.['referenceDate'] ?? (p.status === 400 ? 'Enter a valid date.' : '')); });
  }
  protected dl(r: Row, f: string): void { void this.api.download(`/ifcam/synchronizations/${r['id']}/${f}`, `ifcam-${f}`); }
}

@Component({
  selector: 'app-ifcam-changes',
  imports: [Tx, PageFrame, Panel, Grid, Select, Input, Button, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Change report" [subtitle]="'Run ' + id() + ' — what changed against the previous directory.'" [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions><a ui-button routerLink="/training/ifcam">{{ 'Back to runs' | tx }}</a></div>
      <div class="row filters">
        <ui-select label="Action" [options]="actions" [(value)]="action" />
        <ui-input label="Field" [(value)]="field" />
        <ui-input label="ExternalId" [(value)]="externalId" />
      </div>
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Changes" [loading]="q.loading()" [exportRows]="exportAll" [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" /></ui-panel>
    </app-page>
  `,
  styles: `.filters { align-items: flex-end; flex-wrap: wrap; }`,
})
export class IfcamChanges {
  readonly id = input.required<string>();
  private readonly api = inject(Api);
  protected readonly page = signal(0); protected readonly size = signal(25); protected readonly action = signal(''); protected readonly field = signal(''); protected readonly externalId = signal('');
  protected readonly actions = [{ value: '', label: 'All actions' }, { value: 'Added', label: 'Added' }, { value: 'Modified', label: 'Modified' }, { value: 'Removed', label: 'Removed' }];
  protected readonly cols: GridCol[] = [
    { key: 'externalId', label: 'ExternalId', kind: 'mono' }, { key: 'action', label: 'Action', kind: 'badge' }, { key: 'field', label: 'Field' },
    { key: 'beforeShort', label: 'Before' }, { key: 'afterShort', label: 'After' },
    { key: 'hrSourceRow', label: 'HR row', align: 'end' }, { key: 'movementList', label: 'Movement' },
  ];
  private readonly raw = new Query(() => this.api.get<PageOf<Row>>(`/ifcam/synchronizations/${this.id()}/changes`, { action: this.action(), field: this.field(), externalId: this.externalId(), page: this.page(), size: this.size() }));
  protected readonly exportAll = async () => (await this.api.fetchAll<Row>(`/ifcam/synchronizations/${this.id()}/changes`, { action: this.action(), field: this.field(), externalId: this.externalId() })).map((r) => ({ ...r, beforeShort: short(r['before']), afterShort: short(r['after']), movementList: ((r['movements'] ?? []) as string[]).join(', ') }));
  protected readonly q = {
    data: computed<PageOf<Row> | null>(() => { const d = this.raw.data(); return d ? { ...d, items: d.items.map((r) => ({ ...r, beforeShort: short(r['before']), afterShort: short(r['after']), movementList: ((r['movements'] ?? []) as string[]).join(', ') })) } : null; }),
    loading: this.raw.loading, error: this.raw.error, reload: () => this.raw.reload(),
  };
  constructor() { effect(() => { this.action(); this.field(); this.externalId(); untracked(() => this.page.set(0)); }); }
}

/* -------------------------------------------------------- Configuration */
@Component({
  selector: 'app-configuration',
  imports: [Tx, PageFrame, Panel, Input, Button, Grid, Modal, Impact],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Business configuration" subtitle="Changing a value creates a new revision and recalculates compliance. The IFCAM schema and approval stages are fixed." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      @if (q.data(); as c) {
        <ui-panel [heading]="'Active revision ' + c['active'].revision" [subheading]="'Recalculation: ' + (c['recalculation']?.status ?? 'n/a')">
          <form class="grid" novalidate (submit)="$event.preventDefault(); save()">
            @for (k of fields; track k.key) {
              <ui-input [label]="k.label" [type]="k.type" [(value)]="form[k.key]" [error]="shown()[k.key] ?? ''" [hint]="k.hint ?? ''" />
            }
            <div class="full row"><button ui-button variant="primary" type="submit" [loading]="busy()">{{ 'Review changes' | tx }}</button><button ui-button type="button" (click)="reset()">{{ 'Reset form' | tx }}</button></div>
          </form>
        </ui-panel>
        <ui-panel heading="What if the reference date were…" subheading="Read-only preview. Nothing is saved and nobody is notified.">
          <div class="row up">
            <ui-input label="Date" type="date" [(value)]="whatIfDate" />
            <button ui-button [disabled]="!whatIfDate()" [loading]="whatIfBusy()" (click)="runWhatIf()">{{ 'Preview' | tx }}</button>
          </div>
          @if (whatIf(); as w) { <app-impact [data]="w" beforeLabel="Reference date" afterLabel="That date" /> }
        </ui-panel>
        <ui-panel heading="Approval SLA" subheading="Requests waiting longer than this many days show an escalation badge and notify the next approver role.">
          <div class="row up">
            <ui-input label="Days" type="number" [(value)]="slaDays" [error]="slaError()" />
            <button ui-button (click)="saveSla()">{{ 'Save SLA' | tx }}</button>
          </div>
        </ui-panel>
        <ui-panel heading="Fixed contract" subheading="Not editable">
          <p><strong>Approval stages:</strong> {{ c['fixed'].approvalStages.join(' → ') }}</p>
          <p><strong>IFCAM columns ({{ c['fixed'].ifcamColumns.length }}):</strong> <code>{{ c['fixed'].ifcamColumns.join(' ; ') }}</code></p>
        </ui-panel>
        <ui-panel heading="Revision history" [flush]="true"><app-grid [cols]="cols" [rows]="c['revisions']" caption="Configuration revisions" [page]="0" [size]="100" [total]="0" /></ui-panel>
      }
    </app-page>
    <ui-modal [(open)]="reviewOpen" heading="Review configuration change" description="Nothing is saved until you confirm." width="680px">
      @if (preview(); as p) {
        @if (!p['changed']) { <p>{{ 'No values changed.' | tx }}</p> }
        @else {
          <h4>{{ 'Changes' | tx }}</h4>
          <table class="diff"><caption class="visually-hidden">{{ 'Configuration differences' | tx }}</caption>
            <thead><tr><th scope="col">{{ 'Setting' | tx }}</th><th scope="col">{{ 'Current' | tx }}</th><th scope="col">{{ 'New' | tx }}</th></tr></thead>
            <tbody>@for (d of $any(p['diff']); track d.field) { <tr><th scope="row">{{ d.label }}</th><td>{{ d.from || '—' }}</td><td><strong>{{ d.to || '—' }}</strong></td></tr> }</tbody>
          </table>
          <h4>{{ 'Impact on compliance' | tx }}</h4>
          <app-impact [data]="p" beforeLabel="Now" afterLabel="After change" />
        }
      }
      <div footer>
        <button ui-button variant="ghost" (click)="reviewOpen.set(false)">{{ 'Cancel' | tx }}</button>
        <button ui-button variant="primary" [disabled]="!preview()?.['changed']" [loading]="busy()" (click)="confirm()">{{ 'Confirm and save new revision' | tx }}</button>
      </div>
    </ui-modal>
  `,
  styles: `.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 14px; } .full { grid-column: 1 / -1; } code { font-size: 12px; overflow-wrap: anywhere; }
    .up { align-items: flex-end; flex-wrap: wrap; } h4 { margin: 12px 0 6px; font-size: 14px; } .diff { border-collapse: collapse; width: 100%; font-size: 14px; } .diff th, .diff td { text-align: left; padding: 6px 10px; border-bottom: 1px solid var(--line); }`,
})
export class Configuration {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly busy = signal(false); protected readonly fe = signal<Record<string, string>>({});
  protected readonly fields = [
    { key: 'referenceDate', label: 'Reference date', type: 'date' as const }, { key: 'intervalStart', label: 'Interval start', type: 'date' as const }, { key: 'intervalEnd', label: 'Interval end', type: 'date' as const },
    { key: 'shortHours', label: 'Short course threshold (hours)', type: 'number' as const }, { key: 'warningShortDays', label: 'Warning days — short courses', type: 'number' as const },
    { key: 'warningLongDays', label: 'Warning days — long courses', type: 'number' as const }, { key: 'warningCertDays', label: 'Warning days — certifications', type: 'number' as const },
    { key: 'initialDeadlineDays', label: 'Initial deadline (days)', type: 'number' as const }, { key: 'reminderDays', label: 'Reminder interval (days)', type: 'number' as const },
    { key: 'trainingApproverEmail', label: 'Training approver email', hint: 'Empty = any Training user', type: 'email' as const }, { key: 'financeApproverEmail', label: 'Finance approver email', hint: 'Empty = any Finance user', type: 'email' as const },
  ];
  protected readonly attempted = signal(false);
  protected readonly clientErrors = computed(() => { const v: Record<string, string> = {}; for (const f of this.fields) v[f.key] = this.form[f.key](); return validateConfig(v); });
  protected readonly shown = computed(() => ({ ...(this.attempted() ? this.clientErrors() : {}), ...this.fe() }));
  protected readonly form: Record<string, ReturnType<typeof signal<string>>> = Object.fromEntries(this.fields.map((f) => [f.key, signal('')]));
  protected readonly cols: GridCol[] = [
    { key: 'revision', label: 'Rev', kind: 'num', align: 'end' }, { key: 'active', label: 'Active', kind: 'bool' }, { key: 'referenceDate', label: 'Reference date' },
    { key: 'shortHours', label: 'Short h', kind: 'num' }, { key: 'warningShortDays', label: 'Warn short', kind: 'num' }, { key: 'warningLongDays', label: 'Warn long', kind: 'num' },
    { key: 'warningCertDays', label: 'Warn cert', kind: 'num' }, { key: 'changedBy', label: 'Changed by' }, { key: 'changedAt', label: 'At' },
  ];
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/configuration'));
  constructor() { effect(() => { const d = this.q.data(); if (d) untracked(() => this.fill(d['active'])); }); effect(() => { const d = this.sla.data(); if (d) untracked(() => this.slaDays.set(String(d.days))); }); }
  private fill(a: Record<string, unknown>): void { for (const f of this.fields) this.form[f.key].set(a[f.key] == null ? '' : String(a[f.key])); }
  protected reset(): void { const d = this.q.data(); if (d) this.fill(d['active']); }
  protected readonly reviewOpen = signal(false); protected readonly preview = signal<Record<string, unknown> | null>(null); private pending: Record<string, unknown> | null = null;
  protected readonly whatIfDate = signal(''); protected readonly whatIfBusy = signal(false); protected readonly whatIf = signal<Record<string, unknown> | null>(null);
  protected readonly slaDays = signal(''); protected readonly slaError = signal('');
  private readonly sla = new Query(() => this.api.get<{ days: number }>('/approvals/sla'));
  protected runWhatIf(): void {
    this.whatIfBusy.set(true);
    this.api.get<Record<string, unknown>>('/compliance/what-if', { date: this.whatIfDate() }).subscribe({ next: (r) => { this.whatIf.set(r); this.whatIfBusy.set(false); }, error: () => { this.whatIfBusy.set(false); this.whatIf.set(null); this.slaError.set(''); } });
  }
  protected saveSla(): void {
    const n = Number(this.slaDays());
    if (!Number.isInteger(n) || n < 1 || n > 60) { this.slaError.set('Enter a whole number of days between 1 and 60.'); return; }
    this.slaError.set('');
    this.acts.run(this.api.put('/approvals/sla', { days: n }), 'SLA saved', () => this.sla.reload());
  }
  protected save(): void {
    this.attempted.set(true); this.fe.set({});
    if (Object.keys(this.clientErrors()).length) return;      // blocked until valid
    const body: Record<string, unknown> = { expectedRevision: this.q.data()!['active'].revision };
    for (const f of this.fields) {
      const v = this.form[f.key]().trim();
      if (['trainingApproverEmail', 'financeApproverEmail'].includes(f.key)) body[f.key] = v || null;
      else if (/Days$|Hours$/.test(f.key)) body[f.key] = v === '' ? null : Number(v);
      else body[f.key] = v;
    }
    this.busy.set(true); this.fe.set({});
    // Review first: the server computes a diff and how many people and obligations would change status; nothing is saved yet.
    this.acts.run(this.api.post<Record<string, unknown>>('/configuration/preview', body), 'Review the changes below', (p) => { this.busy.set(false); this.preview.set(p); this.pending = body; this.reviewOpen.set(true); },
      (_m, p) => { this.busy.set(false); this.fe.set(mapServerErrors(p.fieldErrors, this.fields.map((f) => f.key))); });
  }
  protected confirm(): void {
    if (!this.pending) return;
    this.busy.set(true);
    this.acts.run(this.api.put('/configuration', this.pending), 'Configuration saved and compliance recalculated', () => { this.busy.set(false); this.reviewOpen.set(false); this.pending = null; this.attempted.set(false); this.q.reload(); },
      (_m, p) => { this.busy.set(false); this.reviewOpen.set(false); this.fe.set(mapServerErrors(p.fieldErrors, this.fields.map((f) => f.key))); });
  }
}

/* --------------------------------------------------------------- Audit */
@Component({
  selector: 'app-audit',
  imports: [Tx, PageFrame, Panel, Grid, Input, Select, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Audit log" subtitle="Who did what, when. Denied attempts, including failed sign-ins, are recorded with the outcome DENIED." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <form class="row filters" (submit)="$event.preventDefault()" [attr.aria-label]="'Audit filters' | tx">
        <ui-input label="Actor" icon="search" type="search" [(value)]="actor" />
        <ui-select label="Role" [options]="roleOptions()" [(value)]="role" />
        <ui-select label="Action" [options]="actionOptions()" [(value)]="action" />
        <ui-select label="Outcome" [options]="outcomes" [(value)]="outcome" />
        <ui-input label="From" type="date" [(value)]="from" [error]="rangeError()['from'] ?? ''" />
        <ui-input label="To" type="date" [(value)]="to" [error]="rangeError()['to'] ?? ''" />
        @if (u.filtered(['page', 'size', 'sort'])) { <button ui-button type="button" variant="ghost" (click)="u.clear(['size', 'sort'])">{{ 'Clear filters' | tx }}</button> }
      </form>
      <ui-panel [flush]="true">
        <app-grid [cols]="cols" [rows]="rows()" caption="Audit events" [loading]="q.loading()" [exportFn]="exportServer" [serverSort]="true" [(sort)]="sort"
          [filtered]="u.filtered(['page', 'size', 'sort'])" (clearFilters)="u.clear(['size', 'sort'])" emptyText="No audit events yet."
          [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" />
      </ui-panel>
    </app-page>
  `,
  styles: `.filters { align-items: flex-end; flex-wrap: wrap; }`,
})
export class Audit {
  private readonly api = inject(Api);
  protected readonly u = new UrlState({ actor: '', role: '', action: '', outcome: '', from: '', to: '', page: 0, size: 25, sort: '' }, { pageKey: 'page', textKeys: ['actor'] });
  protected readonly actor = this.u.v.actor; protected readonly role = this.u.v.role; protected readonly action = this.u.v.action; protected readonly outcome = this.u.v.outcome;
  protected readonly from = this.u.v.from; protected readonly to = this.u.v.to; protected readonly page = this.u.v.page; protected readonly size = this.u.v.size; protected readonly sort = this.u.v.sort;
  protected readonly outcomes = [{ value: '', label: 'All outcomes' }, { value: 'OK', label: 'OK' }, { value: 'DENIED', label: 'Denied' }, { value: 'FAILED', label: 'Failed' }];
  protected readonly cols: GridCol[] = [
    { key: 'at', label: 'When', kind: 'datetime' }, { key: 'actor', label: 'Actor', sortable: false }, { key: 'actorRole', label: 'Role' }, { key: 'action', label: 'Action', kind: 'mono' },
    { key: 'entityType', label: 'Entity' }, { key: 'entityId', label: 'Id', kind: 'mono' }, { key: 'outcome', label: 'Outcome', kind: 'badge' },
  ];
  private readonly facets = new Query(() => this.api.get<{ actions: string[]; roles: string[] }>('/audit/facets'));
  protected readonly roleOptions = computed(() => [{ value: '', label: 'All roles' }, ...(this.facets.data()?.roles ?? []).map((r) => ({ value: r, label: label(r) }))]);
  protected readonly actionOptions = computed(() => [{ value: '', label: 'All actions' }, ...(this.facets.data()?.actions ?? []).map((a) => ({ value: a, label: a }))]);
  protected readonly rangeError = computed(() => validateDateRange(this.from(), this.to()));
  /** An invalid range is never sent; the inline error explains why nothing changed. */
  private params() {
    const bad = Object.keys(this.rangeError()).length > 0;
    const [k, d] = this.sort().split(':');
    return { actor: this.actor(), role: this.role(), action: this.action(), outcome: this.outcome(), from: bad ? '' : this.from(), to: bad ? '' : this.to(), sort: k || undefined, dir: k ? d : undefined };
  }
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/audit', { ...this.params(), page: this.page(), size: this.size() }));
  /** A failed sign-in has no signed-in actor; show the login that was tried so the row is still attributable. */
  protected readonly rows = computed<Row[]>(() => (this.q.data()?.items ?? []).map((r) => ({ ...r, actor: r['actorName'] ?? (r['action'] === 'LOGIN' ? r['entityId'] : null) })));
  /** The export is produced by the server from the same filters as the list, and is itself audited. */
  protected readonly exportServer = () => this.api.download('/audit/export', 'audit-log.csv', this.params());
}

/* ------------------------------------------------------------- Reports */
@Component({
  selector: 'app-reports',
  imports: [Tx, PageFrame, Panel, Button, Input],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Reports" subtitle="CSV exports. Text cells that start with a formula character are neutralised.">
      <ui-panel heading="Learning activity" subheading="Hours, participations and completion per employee in the interval.">
        <div class="row up"><ui-input label="From" type="date" [(value)]="from" [error]="shown()['from'] ?? ''" /><ui-input label="To" type="date" [(value)]="to" [error]="shown()['to'] ?? ''" /><button ui-button variant="primary" (click)="learning()">{{ 'Download CSV' | tx }}</button></div>
      </ui-panel>
      <ui-panel heading="Compliance" subheading="Every obligation with its computed status.">
        <button ui-button variant="primary" (click)="compliance()">{{ 'Download CSV' | tx }}</button>
      </ui-panel>
    </app-page>
  `,
  styles: `.up { align-items: flex-end; flex-wrap: wrap; }`,
})
export class Reports {
  private readonly api = inject(Api);
  protected readonly from = signal(''); protected readonly to = signal('');
  protected readonly attempted = signal(false);
  protected readonly shown = computed(() => (this.attempted() ? validateDateRange(this.from(), this.to()) : {}));
  protected learning(): void {
    this.attempted.set(true);
    if (Object.keys(validateDateRange(this.from(), this.to())).length) return;      // blocked until valid
    void this.api.download('/reports/learning', 'learning.csv', { from: this.from(), to: this.to() });
  }
  protected compliance(): void { void this.api.download('/reports/compliance', 'compliance.csv'); }
}
void [DatePipe, RouterLink, Badge, Modal, Select, tone];
