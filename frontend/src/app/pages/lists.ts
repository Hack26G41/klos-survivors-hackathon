import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Act } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Button, Input, Panel, Segmented, Select } from '../ui';
import { DecimalPipe } from '@angular/common';
import { Bars, Kpi, KpiGrid, STATUS_COLOR } from '../shared/ui-bits';

/* ------------------------------------------------------------ Compliance */
@Component({
  selector: 'app-compliance',
  imports: [PageFrame, Grid, Panel, Segmented, Select, Button, Bars],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Compliance" subtitle="Obligations are computed at request time from PIFOR, assignments and activity." [loading]="q.loading()" [error]="q.error()">
      <div actions><button ui-button (click)="download()">Export CSV</button></div>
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
        <app-grid [cols]="cols" [rows]="rows()" caption="Obligations" [actionsTpl]="remind() ? act : null"
          [page]="page()" [size]="25" [total]="q.data()?.['total'] ?? 0" (pageChange)="page.set($event)" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r><button ui-button size="sm" variant="soft" (click)="send(r)">Send reminder</button></ng-template>
  `,
})
export class Compliance {
  private readonly api = inject(Api); private readonly auth = inject(Auth); private readonly acts = inject(Act);
  protected readonly status = signal(''); protected readonly kind = signal(''); protected readonly page = signal(0);
  protected readonly statuses = [{ value: '', label: 'All' }, { value: 'NON_COMPLIANT', label: 'Non-compliant' }, { value: 'AT_RISK', label: 'At risk' }, { value: 'COMPLIANT', label: 'Compliant' }];
  protected readonly kinds = [{ value: '', label: 'All kinds' }, { value: 'TRAINING', label: 'Training' }, { value: 'CERTIFICATION', label: 'Certification' }];
  protected readonly cols: GridCol[] = [
    { key: 'employeeName', label: 'Employee', sortable: true }, { key: 'title', label: 'Obligation' }, { key: 'kind', label: 'Kind' },
    { key: 'deadline', label: 'Deadline', kind: 'date', sortable: true }, { key: 'trainingStatus', label: 'Training', kind: 'badge' },
    { key: 'compliance', label: 'Compliance', kind: 'badge' },
  ];
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/compliance', { status: this.status(), kind: this.kind(), page: this.page() }));
  protected readonly rows = computed<Row[]>(() => this.q.data()?.['items'] ?? []);
  protected readonly remind = computed(() => this.auth.role() !== 'EMPLOYEE');
  protected readonly bars = computed(() => Object.entries((this.q.data()?.['obligationStatusCounts'] ?? {}) as Record<string, number>)
    .map(([k, v]) => ({ label: k.replace('_', ' ').toLowerCase(), value: v, color: STATUS_COLOR[k] })));
  constructor() { effect(() => { this.status(); this.kind(); untracked(() => this.page.set(0)); }); }
  protected send(r: Row): void {
    this.acts.run(this.api.post('/notifications/reminders', { employeeId: r['employeeId'], obligationKey: r['key'] }), 'Reminder sent');
  }
  protected download(): void { void this.api.download('/reports/compliance', 'compliance.csv', { status: this.status() }); }
}

/* ------------------------------------------------------------- Analytics */
@Component({
  selector: 'app-analytics',
  imports: [PageFrame, Panel, Kpi, KpiGrid, Bars, Grid, Input, Button, DecimalPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page [title]="title()" subtitle="Every rate shows numerator and denominator; unavailable values are N/A, never zero." [loading]="q.loading()" [error]="q.error()">
      <div actions><button ui-button (click)="download()">Export learning CSV</button></div>
      <div class="row">
        <ui-input label="From" type="text" placeholder="YYYY-MM-DD" [(value)]="from" />
        <ui-input label="To" type="text" placeholder="YYYY-MM-DD" [(value)]="to" />
        <button ui-button variant="primary" (click)="apply()">Apply</button>
      </div>
      @if (q.data(); as k) {
        <app-kpi-grid>
          <app-kpi label="Employee compliance rate" [value]="rate(k['compliance']?.employeeRate)" [caption]="nd(k['compliance']?.employeeRate)" />
          <app-kpi label="Obligation compliance rate" [value]="rate(k['compliance']?.obligationRate)" [caption]="nd(k['compliance']?.obligationRate)" />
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
  private readonly applied = signal({ from: '', to: '' });
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/kpis', { from: this.applied().from, to: this.applied().to }));
  protected readonly title = computed(() => (this.auth.role() === 'TRAINING' ? 'Executive view' : 'Team analytics'));
  protected readonly buCols: GridCol[] = [
    { key: 'businessUnit', label: 'Business unit', sortable: true }, { key: 'activeEmployees', label: 'Active', kind: 'num', align: 'end' },
    { key: 'obl', label: 'Obligation rate', align: 'end' }, { key: 'emp', label: 'Employee rate', align: 'end' },
  ];
  protected readonly buRows = computed<Row[]>(() => ((this.q.data()?.['compliance']?.byBusinessUnit ?? []) as any[]).map((b) => ({
    businessUnit: b.businessUnit, activeEmployees: b.activeEmployees,
    obl: b.obligationRate?.available ? `${b.obligationRate.display}% (${b.obligationRate.numerator}/${b.obligationRate.denominator})` : 'N/A',
    emp: b.employeeRate?.available ? `${b.employeeRate.display}% (${b.employeeRate.numerator}/${b.employeeRate.denominator})` : 'N/A',
  })));
  protected readonly empBars = computed(() => Object.entries((this.q.data()?.['compliance']?.employeeStatusBreakdown ?? {}) as Record<string, number>).map(([k, v]) => ({ label: k.replace('_', ' ').toLowerCase(), value: v, color: STATUS_COLOR[k] })));
  protected readonly trainBars = computed(() => Object.entries((this.q.data()?.['trainingStatus'] ?? {}) as Record<string, number>).map(([k, v]) => ({ label: k.replace(/([A-Z])/g, ' $1').toLowerCase(), value: v })));
  protected rate(v: any): string { return v && v.available ? `${v.display}%` : 'N/A'; }
  protected nd(v: any): string { return v && v.available ? `${v.numerator} / ${v.denominator}` : 'Not available'; }
  protected download(): void { void this.api.download('/reports/learning', 'learning.csv', { from: this.from(), to: this.to() }); }
  protected apply(): void { this.applied.set({ from: this.from(), to: this.to() }); }
}
void Select;
