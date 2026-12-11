import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { of } from 'rxjs';
import { CoursePicker, PickedCourse } from '../shared/course-picker';
import { TargetPicker, TargetSelection } from '../shared/target-picker';
import { humanizeCode, mapServerErrors, todayIso, validateAssignment } from '../core/validators';
import { Act, idemKey } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { UrlState } from '../core/url-state';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Badge, Button, Checkbox, Input, Modal, Panel, Select, Segmented, Tabs } from '../ui';
import { tone, label } from '../core/status';

/* Team (manager) or all employees (training), scope applied by the server. */
@Component({
  selector: 'app-employees',
  imports: [Tx, PageFrame, Grid, Panel, Input, Button, RouterLink, Segmented, Checkbox],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page [title]="auth.role() === 'MANAGER' ? 'My team' : 'Employees'" subtitle="Compliance status per person. Open a person for their history and obligations." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div class="row filters">
        <ui-input label="Search name or email" icon="search" type="search" [(value)]="search" />
        <ui-segmented label="Status" [options]="statuses" [(value)]="status" />
        <ui-checkbox label="Show inactive" [(value)]="showInactive" />
      </div>
      <ui-panel [flush]="true">
        <app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Employees" [actionsTpl]="act" [loading]="q.loading()" [serverSort]="true" [(sort)]="sort" [exportRows]="exportAll"
          [filtered]="u.filtered(['page', 'size', 'sort', 'inactive'])" (clearFilters)="u.clear(['size', 'sort'])"
          [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r><a ui-button size="sm" [routerLink]="base() + '/' + r['id']">{{ 'Open' | tx }}</a></ng-template>
  `,
  styles: `.filters { align-items: flex-end; flex-wrap: wrap; }`,
})
export class Employees {
  protected readonly auth = inject(Auth); private readonly api = inject(Api);
  protected readonly u = new UrlState({ q: '', status: '', inactive: false, page: 0, size: 25, sort: '' }, { pageKey: 'page', textKeys: ['q'] });
  protected readonly search = this.u.v.q; protected readonly status = this.u.v.status; protected readonly showInactive = this.u.v.inactive;
  protected readonly page = this.u.v.page; protected readonly size = this.u.v.size; protected readonly sort = this.u.v.sort;
  protected readonly statuses = [{ value: '', label: 'All' }, { value: 'NON_COMPLIANT', label: 'Non-compliant' }, { value: 'AT_RISK', label: 'At risk' }, { value: 'COMPLIANT', label: 'Compliant' }];
  protected readonly cols: GridCol[] = [
    { key: 'name', label: 'Name' }, { key: 'jobTitle', label: 'Job title', sortable: false }, { key: 'businessUnit', label: 'BU' }, { key: 'team', label: 'Team', sortable: false },
    { key: 'managerName', label: 'Manager', sortable: false }, { key: 'active', label: 'Active', kind: 'bool', sortable: false }, { key: 'complianceStatus', label: 'Compliance', kind: 'badge' },
  ];
  protected readonly base = computed(() => (this.auth.role() === 'MANAGER' ? '/manager/reports' : '/training/employees'));
  /** Only fields the server can order by are sortable here, so a sort covers every page, not just the visible one. */
  private params() { const [k, d] = this.sort().split(':'); return { q: this.search(), status: this.status(), activeOnly: !this.showInactive(), sort: k || undefined, dir: k ? d : undefined }; }
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/employees', { ...this.params(), page: this.page(), size: this.size() }));
  protected readonly exportAll = () => this.api.fetchAll<Row>('/employees', this.params());
}

@Component({
  selector: 'app-employee-detail',
  imports: [Tx, PageFrame, Panel, Grid, Badge, Tabs, RouterLink, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page [title]="$any(emp.data()?.['name']) ?? 'Employee'" subtitle="Profile, learning history and obligations." [loading]="emp.loading()" [error]="emp.error()" [hasData]="emp.data() !== null" [retryable]="true" (retry)="emp.reload()">
      <div actions><a ui-button [routerLink]="back()">{{ 'Back' | tx }}</a></div>
      @if (emp.data(); as e) {
        <ui-panel heading="Profile">
          <dl class="dl">
            <dt>Job title</dt><dd>{{ e['jobTitle'] ?? '—' }}</dd><dt>Business unit</dt><dd>{{ e['businessUnit'] ?? '—' }}</dd>
            <dt>Team</dt><dd>{{ e['team'] ?? '—' }}</dd><dt>Manager</dt><dd>{{ e['managerName'] ?? '—' }}</dd>
            <dt>Status</dt><dd><ui-badge [tone]="tone($any(e['complianceStatus']))">{{ label($any(e['complianceStatus'])) }}</ui-badge></dd>
          </dl>
        </ui-panel>
      }
      <ui-tabs [tabs]="tabs" [(active)]="tab" label="Employee sections" />
      @if (tab() === 'history') {
        <ui-panel [flush]="true"><app-grid [cols]="hCols" [rows]="hist.data()?.items ?? []" caption="Learning history" [page]="0" [size]="100" [total]="0" emptyText="No learning records." /></ui-panel>
      } @else {
        <ui-panel [flush]="true"><app-grid [cols]="oCols" [rows]="obl.data()?.items ?? []" caption="Obligations" emptyText="No obligations." [page]="0" [size]="100" [total]="0" /></ui-panel>
      }
    </app-page>
  `,
  styles: `.dl { display: grid; grid-template-columns: 140px 1fr; gap: 8px 16px; } dt { color: var(--ink-3); font-weight: 600; } dd { margin: 0; }`,
})
export class EmployeeDetail {
  readonly id = input.required<string>();
  private readonly api = inject(Api); private readonly auth = inject(Auth);
  protected readonly tone = tone; protected readonly label = label;
  protected readonly tab = signal('history');
  protected readonly tabs = [{ id: 'history', label: 'Learning history' }, { id: 'obligations', label: 'Obligations' }];
  protected readonly back = computed(() => (this.auth.role() === 'MANAGER' ? '/manager/reports' : '/training/employees'));
  protected readonly emp = new Query(() => this.api.get<Row>(`/employees/${this.id()}`));
  protected readonly hist = new Query(() => this.api.get<PageOf<Row>>(`/employees/${this.id()}/learning-history`, { size: 100 }));
  protected readonly obl = new Query(() => this.api.get<PageOf<Row>>('/compliance', { employeeId: this.id(), size: 100 }));
  protected readonly hCols: GridCol[] = [
    { key: 'title', label: 'Activity' }, { key: 'provider', label: 'Provider' }, { key: 'activityDate', label: 'Date', kind: 'date' },
    { key: 'hours', label: 'Hours', kind: 'num', align: 'end' }, { key: 'completed', label: 'Completed', kind: 'bool' },
  ];
  protected readonly oCols: GridCol[] = [
    { key: 'title', label: 'Obligation' }, { key: 'kind', label: 'Kind' }, { key: 'deadline', label: 'Deadline', kind: 'date' },
    { key: 'trainingStatus', label: 'Training', kind: 'badge' }, { key: 'compliance', label: 'Compliance', kind: 'badge' },
  ];
}

/* Assignments (manager: direct reports; training: people or groups) and recommendations. */
@Component({
  selector: 'app-assignments',
  imports: [Tx, PageFrame, Grid, Panel, Button, Modal, Input, Segmented, CoursePicker, TargetPicker],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Assignments" subtitle="Mandatory assignments need a target date; identical open assignments are never duplicated." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions><button ui-button variant="primary" (click)="openForm()">{{ 'New assignment' | tx }}</button></div>
      <div class="row"><ui-segmented label="Type" [options]="typeFilter" [(value)]="typeF" /></div>
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Assignments" [loading]="q.loading()" [exportRows]="exportAll" [(sort)]="sort"
        [filtered]="u.filtered(['page', 'size', 'sort'])" (clearFilters)="u.clear(['size', 'sort'])" emptyText="No assignments yet." emptyActionLabel="New assignment" (emptyAction)="openForm()"
        [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" /></ui-panel>
    </app-page>
    <ui-modal [(open)]="open" heading="New assignment" width="600px">
      <form class="stack" novalidate (submit)="$event.preventDefault(); submit()" aria-label="New assignment">
        <app-course-picker [(selected)]="course" [error]="shown()['courseId'] ?? ''" />
        <ui-segmented label="Type" [options]="types" [(value)]="type" />
        @if (type() === 'MANDATORY') { <ui-input label="Target date" type="date" [min]="today" [(value)]="targetDate" [error]="shown()['targetDate'] ?? ''" /> }
        <app-target-picker [kinds]="isTraining() ? allKinds : peopleOnly" [(selection)]="selection" [error]="shown()['targets'] ?? ''" />
        <p class="count" role="status" aria-live="polite">
          @if (preview(); as p) {
            {{ 'This will reach {n} people.' | tx: { n: p.people } }}
            @if (p.alreadyAssigned > 0) { {{ '{a} already have an identical open assignment and will be skipped; {w} new assignments will be created.' | tx: { a: p.alreadyAssigned, w: p.willCreate } }} }
          } @else { {{ 'Select who this applies to to see how many people are reached.' | tx }} }
        </p>
        <button type="submit" hidden></button>
      </form>
      <div footer><button ui-button variant="ghost" type="button" (click)="open.set(false)">{{ 'Cancel' | tx }}</button><button ui-button variant="primary" type="button" [loading]="busy()" (click)="submit()">{{ 'Assign' | tx }}</button></div>
    </ui-modal>
  `,
  styles: `.count { margin: 0; color: var(--ink-2); font-size: 13.5px; }`,
})
export class Assignments {
  private readonly api = inject(Api); private readonly auth = inject(Auth); private readonly acts = inject(Act);
  protected readonly isTraining = computed(() => this.auth.role() === 'TRAINING');
  protected readonly allKinds: TargetSelection['kind'][] = ['EMPLOYEE', 'BU', 'DEPARTMENT', 'ROLE'];
  protected readonly peopleOnly: TargetSelection['kind'][] = ['EMPLOYEE'];
  protected readonly today = todayIso();
  protected readonly u = new UrlState({ type: '', page: 0, size: 25, sort: '' }, { pageKey: 'page', keepPage: ['sort'] });
  protected readonly typeF = this.u.v.type; protected readonly page = this.u.v.page; protected readonly size = this.u.v.size; protected readonly sort = this.u.v.sort;
  protected readonly typeFilter = [{ value: '', label: 'All' }, { value: 'MANDATORY', label: 'Mandatory' }, { value: 'RECOMMENDED', label: 'Recommended' }];
  protected readonly open = signal(false); protected readonly busy = signal(false); protected readonly fe = signal<Record<string, string>>({});
  protected readonly course = signal<PickedCourse | null>(null); protected readonly type = signal('MANDATORY'); protected readonly targetDate = signal('');
  protected readonly selection = signal<TargetSelection>({ kind: 'EMPLOYEE', items: [] });
  protected readonly attempted = signal(false);
  protected readonly preview = signal<{ people: number; alreadyAssigned: number; willCreate: number } | null>(null);
  protected readonly types = [{ value: 'MANDATORY', label: 'Mandatory' }, { value: 'RECOMMENDED', label: 'Recommended' }];
  protected readonly cols: GridCol[] = [
    { key: 'employeeName', label: 'Employee', sortable: true }, { key: 'courseTitle', label: 'Course' }, { key: 'type', label: 'Type', kind: 'badge' },
    { key: 'assignedDate', label: 'Assigned', kind: 'date' }, { key: 'targetDate', label: 'Target', kind: 'date' }, { key: 'state', label: 'State', kind: 'badge' },
  ];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/assignments', { type: this.typeF(), page: this.page(), size: this.size() }));
  protected readonly exportAll = () => this.api.fetchAll<Row>('/assignments', { type: this.typeF() });
  protected readonly clientErrors = computed(() => validateAssignment({ courseId: this.course()?.id ?? '', type: this.type(), targetDate: this.targetDate(), today: this.today, targetCount: this.selection().items.length }));
  /** Client errors show after the first submit attempt; server errors are merged on top. */
  protected readonly shown = computed(() => ({ ...(this.attempted() ? this.clientErrors() : {}), ...this.fe() }));

  constructor() {
    // Live "how many people" preview, from the same resolution the server uses on submit.
    effect((onCleanup) => {
      const sel = this.selection(); const courseId = this.course()?.id; const type = this.type();
      if (!this.open() || !sel.items.length) { untracked(() => this.preview.set(null)); return; }
      const body = this.targetsBody(sel);
      const sub = this.api.post<{ people: number; alreadyAssigned: number; willCreate: number }>('/assignments/preview', { courseId: courseId ?? null, type, ...body }).subscribe({
        next: (p) => this.preview.set(p), error: () => this.preview.set(null) });
      onCleanup(() => sub.unsubscribe());
    });
  }
  private targetsBody(sel: TargetSelection): Record<string, unknown> {
    const values = sel.items.map((i) => i.value);
    return sel.kind === 'EMPLOYEE' ? { employeeIds: values } : { targets: [{ kind: sel.kind, values }] };
  }
  protected openForm(): void {
    this.course.set(null); this.type.set('MANDATORY'); this.targetDate.set(''); this.selection.set({ kind: 'EMPLOYEE', items: [] }); this.attempted.set(false); this.fe.set({}); this.preview.set(null); this.open.set(true);
  }
  protected submit(): void {
    this.attempted.set(true); this.fe.set({});
    if (Object.keys(this.clientErrors()).length) return;      // blocked until valid: nothing is sent
    const body: Record<string, unknown> = { courseId: this.course()!.id, type: this.type(), targetDate: this.type() === 'MANDATORY' ? this.targetDate() : null, ...this.targetsBody(this.selection()) };
    this.busy.set(true);
    this.acts.run(this.api.post<{ created: number; requested: number }>('/assignments', body, idemKey()), 'Assignment created',
      () => { this.busy.set(false); this.open.set(false); this.q.reload(); },
      (_m, p) => { this.busy.set(false); this.fe.set({ ...mapServerErrors(p.fieldErrors, ['courseId', 'targetDate']), ...(SERVER_CODE_FIELD[p.code] ? { [SERVER_CODE_FIELD[p.code]]: humanizeCode(p.code, p.detail) } : {}) }); });
  }
}
const SERVER_CODE_FIELD: Record<string, string> = { UNKNOWN_COURSE: 'courseId', COURSE_INACTIVE: 'courseId', COURSE_SUSPENDED: 'courseId', TARGET_DATE_REQUIRED: 'targetDate', NO_TARGETS: 'targets' };
