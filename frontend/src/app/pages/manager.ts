import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Act, idemKey } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Bars, Kpi, KpiGrid, STATUS_COLOR } from '../shared/ui-bits';
import { Button, Checkbox, Input, Panel } from '../ui';

@Component({
  selector: 'app-manager-dashboard',
  imports: [PageFrame, Panel, Grid, Bars, Kpi, KpiGrid, RouterLink, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Team dashboard" subtitle="Your direct reports. Items needing attention are the oldest or riskiest obligations." [loading]="q.loading()" [error]="q.error()">
      @if (q.data(); as d) {
        <app-kpi-grid><app-kpi label="Team size" [value]="d['headcount']" />
          <app-kpi label="Non-compliant people" [value]="d['employeeStatusCounts']?.NON_COMPLIANT ?? 0" />
          <app-kpi label="At risk" [value]="d['employeeStatusCounts']?.AT_RISK ?? 0" />
          <app-kpi label="Compliant" [value]="d['employeeStatusCounts']?.COMPLIANT ?? 0" /></app-kpi-grid>
        <ui-panel heading="Team status"><app-bars label="Team compliance" [items]="bars()" /></ui-panel>
        <ui-panel heading="Needs attention" [flush]="true"><app-grid [cols]="cols" [rows]="d['attention'] ?? []" caption="Items needing attention" [page]="0" [size]="200" [total]="0" /></ui-panel>
        <div class="row"><a ui-button routerLink="/manager/approvals">Pending approvals</a><a ui-button routerLink="/manager/compliance">Full compliance list</a></div>
      }
    </app-page>
  `,
})
export class ManagerDashboard {
  private readonly api = inject(Api);
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/dashboards'));
  protected readonly cols: GridCol[] = [
    { key: 'employeeName', label: 'Employee' }, { key: 'title', label: 'Obligation' }, { key: 'deadline', label: 'Deadline', kind: 'date' }, { key: 'compliance', label: 'Compliance', kind: 'badge' },
  ];
  protected bars() {
    return Object.entries((this.q.data()?.['employeeStatusCounts'] ?? {}) as Record<string, number>).map(([k, v]) => ({ label: k.replace('_', ' ').toLowerCase(), value: v, color: STATUS_COLOR[k] }));
  }
}

@Component({
  selector: 'app-recommend',
  imports: [PageFrame, Panel, Grid, Button, Input, Checkbox],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Recommend training" subtitle="Recommend courses to direct reports. They choose whether to accept." [loading]="team.loading()" [error]="team.error()">
      <ui-panel heading="1. Choose people">
        <div class="pick">
          @for (e of team.data()?.items ?? []; track e['id']) {
            <ui-checkbox [label]="'' + e['name']" [value]="chosen().has('' + e['id'])" (valueChange)="toggle('' + e['id'], $event)" />
          }
        </div>
      </ui-panel>
      <ui-panel heading="2. Courses">
        <ui-input label="Course ids (comma separated, e.g. C00005, C00012)" [(value)]="courses" />
        <div class="row" style="margin-top:12px"><button ui-button variant="primary" [disabled]="!chosen().size || !courses().trim()" (click)="send()">Recommend to {{ chosen().size }} {{ chosen().size === 1 ? 'person' : 'people' }}</button></div>
      </ui-panel>
      <ui-panel heading="Recent recommendations" [flush]="true"><app-grid [cols]="cols" [rows]="recs.data()?.items ?? []" caption="Recent recommendations" [page]="0" [size]="100" [total]="0" /></ui-panel>
    </app-page>
  `,
  styles: `.pick { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 8px; }`,
})
export class Recommend {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly chosen = signal(new Set<string>()); protected readonly courses = signal('');
  protected readonly team = new Query(() => this.api.get<PageOf<Row>>('/employees', { size: 100, activeOnly: true }));
  protected readonly recs = new Query(() => this.api.get<PageOf<Row>>('/assignments', { type: 'RECOMMENDED', size: 50 }));
  protected readonly cols: GridCol[] = [{ key: 'employeeName', label: 'Employee' }, { key: 'courseTitle', label: 'Course' }, { key: 'assignedDate', label: 'Date', kind: 'date' }, { key: 'state', label: 'State', kind: 'badge' }];
  protected toggle(id: string, on: boolean): void { this.chosen.update((s) => { const n = new Set(s); if (on) n.add(id); else n.delete(id); return n; }); }
  protected send(): void {
    this.acts.run(this.api.post('/recommendations', { employeeIds: [...this.chosen()], courseIds: this.courses().split(',').map((x) => x.trim()).filter(Boolean) }, idemKey()),
      'Recommendations sent', () => { this.chosen.set(new Set()); this.courses.set(''); this.recs.reload(); });
  }
}
