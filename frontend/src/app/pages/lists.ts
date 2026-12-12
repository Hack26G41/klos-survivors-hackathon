import { validateDateRange } from '../core/validators';
import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Act } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { UrlState } from '../core/url-state';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Button, Input, Panel, Segmented, Select } from '../ui';
import { DecimalPipe } from '@angular/common';
import { Bars, Kpi, KpiGrid, STATUS_COLOR } from '../shared/ui-bits';

/* ------------------------------------------------------------ Compliance */
@Component({
  selector: 'app-compliance',
  imports: [Tx, PageFrame, Grid, Panel, Segmented, Select, Button, Bars],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Compliance" subtitle="Obligations are computed at request time from PIFOR, assignments and activity." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      @if (q.data(); as d) {
        <ui-panel heading="Obligation status" [subheading]="'Reference date ' + d['referenceDate'] + ' · configuration revision ' + d['configRevision']">
          <app-bars label="Obligations by status" [items]="bars()" />
        </ui-panel>
      }
      <div class="row">
        <ui-segmented label="Status" [options]="statuses" [(value)]="status" />
        <ui-select label="" [options]="kinds" [(value)]="kind" aria-label="Kind" />
      </div>
      <ui-panel [flush]="true">
        <app-grid [cols]="cols" [rows]="rows()" caption="Obligations" [actionsTpl]="remind() ? act : null" [loading]="q.loading()" [exportRows]="exportAll" [(sort)]="sort"
          [filtered]="u.filtered(['page', 'size', 'sort'])" (clearFilters)="u.clear(['size', 'sort'])" emptyText="No obligations match."
          [page]="page()" [size]="size()" [total]="q.data()?.['total'] ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r><button ui-button size="sm" variant="soft" (click)="send(r)">{{ 'Send reminder' | tx }}</button></ng-template>
  `,
})
export class Compliance {
  private readonly api = inject(Api); private readonly auth = inject(Auth); private readonly acts = inject(Act);
  protected readonly u = new UrlState({ status: '', kind: '', page: 0, size: 25, sort: '' }, { pageKey: 'page', keepPage: ['sort'] });
  protected readonly status = this.u.v.status; protected readonly kind = this.u.v.kind; protected readonly page = this.u.v.page; protected readonly size = this.u.v.size; protected readonly sort = this.u.v.sort;
  protected readonly statuses = [{ value: '', label: 'All' }, { value: 'NON_COMPLIANT', label: 'Non-compliant' }, { value: 'AT_RISK', label: 'At risk' }, { value: 'COMPLIANT', label: 'Compliant' }];
  protected readonly kinds = [{ value: '', label: 'All kinds' }, { value: 'TRAINING', label: 'Training' }, { value: 'CERTIFICATION', label: 'Certification' }];
  protected readonly cols: GridCol[] = [
    { key: 'employeeName', label: 'Employee', sortable: true }, { key: 'title', label: 'Obligation' }, { key: 'kind', label: 'Kind' },
    { key: 'deadline', label: 'Deadline', kind: 'date', sortable: true }, { key: 'trainingStatus', label: 'Training', kind: 'badge' },
    { key: 'compliance', label: 'Compliance', kind: 'badge' },
  ];
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/compliance', { status: this.status(), kind: this.kind(), page: this.page(), size: this.size() }));
  protected readonly exportAll = () => this.api.fetchAll<Row>('/compliance', { status: this.status(), kind: this.kind() });
  protected readonly rows = computed<Row[]>(() => this.q.data()?.['items'] ?? []);
  protected readonly remind = computed(() => this.auth.role() !== 'EMPLOYEE');
  protected readonly bars = computed(() => Object.entries((this.q.data()?.['obligationStatusCounts'] ?? {}) as Record<string, number>)
    .map(([k, v]) => ({ label: k.replace('_', ' ').toLowerCase(), value: v, color: STATUS_COLOR[k] })));
  protected send(r: Row): void {
    this.acts.run(this.api.post('/notifications/reminders', { employeeId: r['employeeId'], obligationKey: r['key'] }), 'Reminder sent');
  }
}

/* ------------------------------------------------------------- Analytics */
@Component({
  selector: 'app-analytics',
  imports: [Tx, PageFrame, Panel, Kpi, KpiGrid, Bars, Grid, Input, Select, Button, DecimalPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page [title]="title()" subtitle="Rates count 'at risk' as compliant, as defined in the spec, and show the split. Unavailable values are N/A, never zero." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions><button ui-button (click)="download()">{{ 'Export learning CSV' | tx }}</button></div>
      <div class="row">
        <ui-input label="From" type="date" [(value)]="from" [error]="rangeError()['from'] ?? ''" />
        <ui-input label="To" type="date" [(value)]="to" [error]="rangeError()['to'] ?? ''" />
        <ui-select label="Business unit" [options]="buOptions()" [(value)]="bu" />
        <ui-select label="Internal or external" [options]="categoryOptions" [(value)]="category" />
        <ui-input label="Find an employee" type="search" icon="search" [(value)]="term" />
        <ui-select label="Employee" [options]="peopleOptions()" [(value)]="employee" />
        <button ui-button variant="primary" (click)="apply()">{{ 'Apply' | tx }}</button>
      </div>
      @if (q.data(); as k) {
        <app-kpi-grid>
          <app-kpi label="Employees compliant or at risk" [value]="rate(k['compliance']?.employeeRate)" [caption]="split(k['compliance']?.employeeRate, k['compliance']?.employeeAtRiskIncluded)" />
          <app-kpi label="Obligations compliant or at risk" [value]="rate(k['compliance']?.obligationRate)" [caption]="split(k['compliance']?.obligationRate, k['compliance']?.obligationAtRiskIncluded)" />
          <app-kpi label="Implementation rate" [value]="rate(k['implementationRate'])" [caption]="nd(k['implementationRate'])" />
          <app-kpi label="Training requests" [value]="k['trainingRequests']" [caption]="k['approvedRequests'] + ' approved'" />
          <app-kpi label="Active employees" [value]="k['population']?.activeEmployees" />
          <app-kpi label="Total hours" [value]="(k['totalHours']?.value | number) ?? 'N/A'" [caption]="k['totalHours']?.recordsMissingHours + ' records without hours'" />
          <app-kpi label="Average hours / employee" [value]="k['averageHours']?.available ? k['averageHours'].value : 'N/A'" />
          <app-kpi label="Distinct courses" [value]="k['distinctCourses']" [caption]="k['individualParticipations'] + ' participations'" />
        </app-kpi-grid>
        <ui-panel heading="Employees by compliance status">
          <app-bars label="Employee status" [items]="empBars()" />
        </ui-panel>
        <ui-panel heading="Training status"><app-bars label="Training status" [items]="trainBars()" /></ui-panel>
        <ui-panel heading="Compliance by business unit" [flush]="true">
          <app-grid [cols]="buCols" [rows]="buRows()" caption="Compliance by business unit" [size]="100" [total]="0" />
        </ui-panel>
        <p class="note">Coverage: {{ k['coverage']?.firstActivity }} → {{ k['coverage']?.lastActivity }}. {{ k['coverage']?.note }}</p>
      }
    </app-page>
  `,
  styles: `.row { align-items: flex-end; } .note { color: var(--ink-3); font-size: 13px; }`,
})
export class Analytics {
  private readonly api = inject(Api); private readonly auth = inject(Auth);
  protected readonly from = signal(''); protected readonly to = signal('');
  protected readonly bu = signal(''); protected readonly category = signal(''); protected readonly employee = signal(''); protected readonly term = signal('');
  private readonly applied = signal({ from: '', to: '', businessUnit: '', category: '', employeeId: '' });
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/kpis', this.applied()));
  private readonly org = new Query(() => this.api.get<{ businessUnits: { name: string }[] }>('/organization'));
  private readonly people = new Query(() => this.api.get<PageOf<Row>>('/employees', { q: this.term().trim(), activeOnly: true, size: 50 }));
  protected readonly categoryOptions = [{ value: '', label: 'Everyone' }, { value: 'KLx_Int', label: 'Internal' }, { value: 'KLx_Ext', label: 'External' }];
  protected readonly buOptions = computed(() => [{ value: '', label: 'All business units' }, ...(this.org.data()?.businessUnits ?? []).filter((b) => b.name !== 'Unknown').map((b) => ({ value: b.name, label: b.name }))]);
  protected readonly peopleOptions = computed(() => [{ value: '', label: 'Everyone' }, ...(this.people.data()?.items ?? []).map((e) => ({ value: String(e['id']), label: String(e['name']) }))]);
  protected readonly title = computed(() => (this.auth.role() === 'TRAINING' ? 'Executive view' : 'Team analytics'));
  protected readonly buCols: GridCol[] = [
    { key: 'businessUnit', label: 'Business unit', sortable: true }, { key: 'activeEmployees', label: 'Active', kind: 'num', align: 'end' },
    { key: 'obl', label: 'Obligations compliant or at risk', align: 'end' }, { key: 'emp', label: 'Employees compliant or at risk', align: 'end' },
  ];
  protected readonly buRows = computed<Row[]>(() => ((this.q.data()?.['compliance']?.byBusinessUnit ?? []) as any[]).map((b) => ({
    businessUnit: b.businessUnit, activeEmployees: b.activeEmployees,
    obl: b.obligationRate?.available ? `${b.obligationRate.display}% (${b.obligationRate.numerator}/${b.obligationRate.denominator})` : 'N/A',
    emp: b.employeeRate?.available ? `${b.employeeRate.display}% (${b.employeeRate.numerator}/${b.employeeRate.denominator})` : 'N/A',
  })));
  protected readonly empBars = computed(() => Object.entries((this.q.data()?.['compliance']?.employeeStatusBreakdown ?? {}) as Record<string, number>).map(([k, v]) => ({ label: k.replace('_', ' ').toLowerCase(), value: v, color: STATUS_COLOR[k] })));
  protected readonly trainBars = computed(() => Object.entries((this.q.data()?.['trainingStatus'] ?? {}) as Record<string, number>).map(([k, v]) => ({ label: k.replace(/([A-Z])/g, ' $1').toLowerCase(), value: v })));
  protected rate(v: any): string { return v && v.available ? `${v.display}%` : 'N/A'; }
  /** Rates count "at risk" as compliant (FD 357.10 / 371), so the caption shows the split instead of hiding it. */
  protected split(v: any, atRisk: number | undefined): string {
    if (!v || !v.available) return 'Not available';
    const n = atRisk ?? 0;
    return `${v.numerator - n} compliant + ${n} at risk of ${v.denominator}`;
  }
  protected nd(v: any): string { return v && v.available ? `${v.numerator} / ${v.denominator}` : 'Not available'; }
  protected download(): void { void this.api.download('/reports/learning', 'learning.csv', { from: this.from(), to: this.to() }); }
  protected readonly rangeError = computed(() => validateDateRange(this.from(), this.to()));
  protected apply(): void { if (Object.keys(this.rangeError()).length) return; this.applied.set({ from: this.from(), to: this.to(), businessUnit: this.bu(), category: this.category(), employeeId: this.employee() }); }
}
void Select;
