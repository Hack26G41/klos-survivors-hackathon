import { CoursePicker, PickedCourse } from '../shared/course-picker';
import { Tx } from '../core/tx.pipe';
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
  imports: [Tx, PageFrame, Panel, Grid, Bars, Kpi, KpiGrid, RouterLink, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Team dashboard" subtitle="Your direct reports. Items needing attention are the oldest or riskiest obligations." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      @if (q.data(); as d) {
        <app-kpi-grid><app-kpi label="Team size" [value]="d['headcount']" />
          <app-kpi label="Non-compliant people" [value]="d['employeeStatusCounts']?.NON_COMPLIANT ?? 0" />
          <app-kpi label="At risk" [value]="d['employeeStatusCounts']?.AT_RISK ?? 0" />
          <app-kpi label="Compliant" [value]="d['employeeStatusCounts']?.COMPLIANT ?? 0" /></app-kpi-grid>
        <ui-panel heading="Team status"><app-bars label="Team compliance" [items]="bars()" /></ui-panel>
        <ui-panel heading="Needs attention" [flush]="true"><app-grid [cols]="cols" [rows]="d['attention'] ?? []" caption="Items needing attention" [page]="0" [size]="200" [total]="0" /></ui-panel>
        <div class="row"><a ui-button routerLink="/manager/approvals">{{ 'Pending approvals' | tx }}</a><a ui-button routerLink="/manager/compliance">{{ 'Full compliance list' | tx }}</a></div>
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
  imports: [Tx, PageFrame, Panel, Grid, Button, Checkbox, CoursePicker],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Recommend training" subtitle="Recommend courses to direct reports. They choose whether to accept." [loading]="team.loading()" [error]="team.error()" [hasData]="team.data() !== null" [retryable]="true" (retry)="team.reload()">
      <ui-panel heading="1. Choose people">
        <div class="pick">
          @for (e of team.data()?.items ?? []; track e['id']) {
            <ui-checkbox [label]="'' + e['name']" [value]="chosen().has('' + e['id'])" (valueChange)="toggle('' + e['id'], $event)" />
          }
        </div>
      </ui-panel>
      <ui-panel heading="2. Courses">
        <app-course-picker [(selected)]="picker" (picked)="addCourse($event)" [error]="attempted() && !courses().length ? 'Choose at least one course from the catalogue.' : ''" />
        @if (courses().length) {
          <ul class="chips" aria-label="Selected courses">@for (c of courses(); track c.id) { <li class="chip">{{ c.title }}<button type="button" [attr.aria-label]="'Remove ' + c.title" (click)="removeCourse(c.id)">×</button></li> }</ul>
        }
        @if (attempted() && !chosen().size) { <p class="err" role="alert">{{ 'Choose at least one person.' | tx }}</p> }
        <div class="row" style="margin-top:12px"><button ui-button variant="primary" (click)="send()">{{ 'Recommend to {n} people' | tx: { n: chosen().size } }}</button></div>
      </ui-panel>
      <ui-panel heading="Recent recommendations" [flush]="true"><app-grid [cols]="cols" [rows]="recs.data()?.items ?? []" caption="Recent recommendations" [page]="0" [size]="100" [total]="0" /></ui-panel>
    </app-page>
  `,
  styles: `.pick { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 8px; } .chips { list-style: none; padding: 0; margin: 10px 0 0; display: flex; flex-wrap: wrap; gap: 6px; }
    .chip { display: inline-flex; align-items: center; gap: 6px; padding: 3px 4px 3px 10px; border-radius: 999px; background: var(--brand-soft); color: var(--brand-text); font-size: 13px; font-weight: 600; } .chip button { border: 0; background: transparent; color: inherit; cursor: pointer; font-size: 16px; padding: 2px 6px; } .err { color: var(--danger); font-size: 13px; }`,
})
export class Recommend {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly chosen = signal(new Set<string>()); protected readonly courses = signal<PickedCourse[]>([]); protected readonly picker = signal<PickedCourse | null>(null); protected readonly attempted = signal(false);
  protected addCourse(c: PickedCourse): void { if (!this.courses().some((x) => x.id === c.id)) this.courses.update((l) => [...l, c]); this.picker.set(null); }
  protected removeCourse(id: string): void { this.courses.update((l) => l.filter((c) => c.id !== id)); }
  protected readonly team = new Query(() => this.api.get<PageOf<Row>>('/employees', { size: 100, activeOnly: true }));
  protected readonly recs = new Query(() => this.api.get<PageOf<Row>>('/assignments', { type: 'RECOMMENDED', size: 50 }));
  protected readonly cols: GridCol[] = [{ key: 'employeeName', label: 'Employee' }, { key: 'courseTitle', label: 'Course' }, { key: 'assignedDate', label: 'Date', kind: 'date' }, { key: 'state', label: 'State', kind: 'badge' }];
  protected toggle(id: string, on: boolean): void { this.chosen.update((s) => { const n = new Set(s); if (on) n.add(id); else n.delete(id); return n; }); }
  protected send(): void {
    this.attempted.set(true);
    if (!this.chosen().size || !this.courses().length) return;      // blocked until valid
    this.acts.run(this.api.post('/recommendations', { employeeIds: [...this.chosen()], courseIds: this.courses().map((c) => c.id) }, idemKey()),
      'Recommendations sent', () => { this.chosen.set(new Set()); this.courses.set([]); this.attempted.set(false); this.recs.reload(); });
  }
}
