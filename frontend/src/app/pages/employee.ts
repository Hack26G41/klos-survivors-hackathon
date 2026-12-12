import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Act, idemKey } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { RequestDialog } from '../shared/request-dialog';
import { Grid, GridCol, Row } from '../shared/grid';
import { Bars, Kpi, KpiGrid, STATUS_COLOR } from '../shared/ui-bits';
import { Badge, Button, Checkbox, Input, Modal, Panel, Progress, Select } from '../ui';
import { label, tone } from '../core/status';

@Component({
  selector: 'app-employee-dashboard',
  imports: [Tx, PageFrame, Panel, Kpi, KpiGrid, Grid, Badge, RouterLink, Button, RequestDialog],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="My dashboard" subtitle="Your obligations, deadlines and status as of the reference date." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      @if (q.data(); as d) {
        <div class="row"><ui-badge [tone]="tone(d['status'])" [dot]="true">Overall: {{ label(d['status']) }}</ui-badge><span class="ref">Reference date {{ d['referenceDate'] }}</span></div>
        <app-kpi-grid>
          <app-kpi label="Compliant" [value]="d['obligationCounts']?.compliant ?? 0" />
          <app-kpi label="At risk" [value]="d['obligationCounts']?.atRisk ?? 0" />
          <app-kpi label="Non-compliant" [value]="d['obligationCounts']?.nonCompliant ?? 0" />
        </app-kpi-grid>
        <ui-panel heading="Needs your attention" [subheading]="shownLabel(d)" [flush]="true">
          <app-grid [cols]="cols" [rows]="d['deadlines'] ?? []" caption="Obligations needing attention" emptyText="Nothing needs your attention." [actionsTpl]="act"
            [page]="page()" [size]="size()" [total]="d['deadlinesTotal'] ?? 0" (pageChange)="page.set($event)" />
          @if ((d['deadlinesTotal'] ?? 0) > 10) {
            <div class="more"><button ui-button size="sm" (click)="toggleAll()">{{ showAll() ? 'Show 10 per page' : 'Show all ' + d['deadlinesTotal'] }}</button></div>
          }
        </ui-panel>
        <p class="ref">Cards and list use the same rule: every non-compliant or at-risk obligation is listed, most urgent first, with the nearest upcoming deadline on top.
          Completed items ({{ done(d) }} of {{ d['obligationTotal'] }} obligations) are in <a routerLink="/employee/training">{{ 'My training' | tx }}</a>.</p>
        <div class="row"><a ui-button routerLink="/employee/catalogue">{{ 'Browse catalogue' | tx }}</a><a ui-button routerLink="/employee/assistant">{{ 'Ask the assistant' | tx }}</a></div>
      }
    </app-page>
    <ng-template #act let-r>
      @if (r['course']; as c) {
        @if (c.orderable && c.free) {
          <button ui-button size="sm" variant="primary" (click)="start(c)">{{ (c.enrolled ? 'Continue course' : 'Start this course') | tx }}</button>
        }
        @else if (c.orderable) { <button ui-button size="sm" variant="primary" (click)="request(c)">{{ 'Request' | tx }}</button> }
        @else { <a ui-button size="sm" [routerLink]="'/employee/catalogue'" [queryParams]="{ q: c.title }">{{ 'View course' | tx }}</a> }
      } @else { <a ui-button size="sm" routerLink="/employee/certifications">{{ 'View' | tx }}</a> }
    </ng-template>
    <app-request-dialog [(open)]="reqOpen" [courseId]="sel()?.id ?? ''" [courseTitle]="sel()?.title ?? ''" (done)="q.reload()" />
  `,
  styles: `.ref { color: var(--ink-3); font-size: 13.5px; } .more { padding: 10px 16px; }`,
})
export class EmployeeDashboard {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly tone = tone; protected readonly label = label;
  protected readonly page = signal(0); protected readonly showAll = signal(false);
  protected readonly size = computed(() => (this.showAll() ? 200 : 10));
  protected readonly reqOpen = signal(false); protected readonly sel = signal<{ id: string; title: string } | null>(null);
  protected done(d: Record<string, any>): number { return Math.max(0, (d['obligationTotal'] ?? 0) - (d['deadlinesTotal'] ?? 0)); }
  protected shownLabel(d: Record<string, any>): string {
    const total = d['deadlinesTotal'] ?? 0, n = (d['deadlines'] ?? []).length;
    return total === 0 ? 'Nothing is overdue or at risk' : `Showing ${n} of ${total} non-compliant, at-risk or open obligations`;
  }
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/dashboards', { page: this.page(), size: this.size() }));
  protected toggleAll(): void { this.page.set(0); this.showAll.update((v) => !v); }
  /** One click: opens the course and, when not yet enrolled, enrols in the background (an existing enrolment is fine). */
  protected start(c: { id: string; url?: string | null; enrolled?: boolean }): void {
    if (c.url && /^https?:\/\//i.test(c.url)) window.open(c.url, '_blank', 'noopener,noreferrer');
    if (c.enrolled) return;
    this.api.post('/enrolments', { courseId: c.id }, idemKey()).subscribe({ next: () => this.q.reload(), error: () => this.q.reload() });
  }
  protected enrol(c: { id: string }): void { this.acts.run(this.api.post('/enrolments', { courseId: c.id }, idemKey()), 'Enrolled', () => this.q.reload()); }
  protected request(c: { id: string; title: string }): void { this.sel.set({ id: c.id, title: c.title }); this.reqOpen.set(true); }
  protected readonly cols: GridCol[] = [
    { key: 'title', label: 'Obligation' }, { key: 'kind', label: 'Kind' }, { key: 'deadline', label: 'Deadline', kind: 'date' },
    { key: 'trainingStatus', label: 'Training', kind: 'badge' }, { key: 'compliance', label: 'Compliance', kind: 'badge' },
  ];
}
void [Bars, STATUS_COLOR];

@Component({
  selector: 'app-my-training',
  imports: [Tx, PageFrame, Panel, Grid, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="My training" subtitle="The courses you are enrolled in or assigned, then everything recorded for you across IFCAM, LinkedIn, Pluralsight and supplementary sources." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <ui-panel heading="My courses" subheading="Enrolled and assigned courses. Progress appears once the learning platform reports it." [flush]="true">
        <app-grid [cols]="courseCols" [rows]="courseRows()" caption="My courses" [loading]="courses.loading()" [actionsTpl]="open" [page]="0" [size]="100" [total]="0"
          emptyText="You are not enrolled in any course yet." emptyActionLabel="Browse the catalogue" [emptyActionLink]="'/employee/catalogue'" />
      </ui-panel>
      <ng-template #open let-r>@if (r['url']) { <a ui-button size="sm" variant="soft" [href]="r['url']" target="_blank" rel="noopener noreferrer">{{ 'Open course' | tx }}</a> }</ng-template>
      <ui-panel heading="Learning history" subheading="Activity reported by the learning platforms." [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Learning history" [loading]="q.loading()" [exportRows]="exportAll" [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" emptyText="No learning records yet." emptyActionLabel="Browse the catalogue" [emptyActionLink]="'/employee/catalogue'" /></ui-panel>
    </app-page>
  `,
})
export class MyTraining {
  private readonly api = inject(Api);
  protected readonly page = signal(0); protected readonly size = signal(25);
  protected readonly cols: GridCol[] = [
    { key: 'title', label: 'Activity' }, { key: 'provider', label: 'Provider' }, { key: 'activityDate', label: 'Date', kind: 'date', sortable: true },
    { key: 'hours', label: 'Hours', kind: 'num', align: 'end' }, { key: 'progress', label: 'Progress' }, { key: 'completed', label: 'Completed', kind: 'bool' },
  ];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/employees/me/learning-history', { page: this.page(), size: this.size() }));
  protected readonly exportAll = () => this.api.fetchAll<Row>('/employees/me/learning-history');
  protected readonly courses = new Query(() => this.api.get<Row[]>('/employees/me/courses'));
  protected readonly courseCols: GridCol[] = [
    { key: 'title', label: 'Course' }, { key: 'provider', label: 'Provider' }, { key: 'kind', label: 'Type', kind: 'badge' },
    { key: 'state', label: 'Status', kind: 'badge' }, { key: 'targetDate', label: 'Target date', kind: 'date' },
  ];
  private static readonly KIND: Record<string, string> = { VOLUNTARY: 'Enrolled', MANDATORY: 'Mandatory' };
  private static readonly STATE: Record<string, string> = { NOT_STARTED: 'Not started', IN_PROGRESS: 'In progress', COMPLETED: 'Completed' };
  protected readonly courseRows = computed<Row[]>(() => (this.courses.data() ?? []).map((r) => ({ ...r, kind: MyTraining.KIND[String(r['type'])] ?? r['type'], state: MyTraining.STATE[String(r['status'])] ?? r['status'] })));
}

@Component({
  selector: 'app-recommendations',
  imports: [Tx, PageFrame, Panel, Grid, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Recommendations" subtitle="Courses recommended to you. Accepting one adds it to your plan." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions><button ui-button variant="primary" (click)="accept(true)" [disabled]="!(q.data()?.items?.length)">{{ 'Accept all' | tx }}</button></div>
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Recommendations" emptyText="No recommendations right now." emptyActionLabel="Browse the catalogue" [emptyActionLink]="'/employee/catalogue'" [actionsTpl]="act" [page]="0" [size]="100" [total]="0" /></ui-panel>
    </app-page>
    <ng-template #act let-r><button ui-button size="sm" variant="soft" (click)="accept(false, r['id'])">{{ 'Accept' | tx }}</button></ng-template>
  `,
})
export class Recommendations {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly cols: GridCol[] = [{ key: 'courseTitle', label: 'Course' }, { key: 'assignedDate', label: 'Recommended', kind: 'date' }, { key: 'state', label: 'State', kind: 'badge' }];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/recommendations', { size: 100 }));
  protected accept(all: boolean, id?: unknown): void {
    this.acts.run(this.api.post('/recommendations/accept', all ? { all: true } : { ids: [id] }, idemKey()), 'Recommendation accepted', () => this.q.reload());
  }
}

@Component({
  selector: 'app-requests',
  imports: [Tx, PageFrame, Panel, Grid, Button, RequestDialog, RouterLink, Modal],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="My requests" subtitle="Training requests and where they are in the approval chain." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
 <div actions><button ui-button variant="primary" (click)="open.set(true)">{{ 'New request' | tx }}</button></div>
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Training requests" [actionsTpl]="det" emptyText="You have not made any requests." emptyActionLabel="Start from the catalogue" [emptyActionLink]="'/employee/catalogue'" [loading]="q.loading()" [exportRows]="exportAll" [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" /></ui-panel>
    </app-page>
    <app-request-dialog [(open)]="open" (done)="q.reload()" />
    <ng-template #det let-r><a ui-button size="sm" variant="ghost" [routerLink]="['/employee/requests', r['id']]">{{ 'Details' | tx }}</a>
      @if (r['state'] === 'PENDING') { <button ui-button size="sm" variant="ghost" type="button" (click)="ask(r['id'])">{{ 'Withdraw' | tx }}</button> }</ng-template>
    <ui-modal [(open)]="confirming" heading="Withdraw request" description="A withdrawn request cannot be reopened; you can submit a new one.">
      <p>{{ target() }}</p>
      <div class="row"><button ui-button variant="ghost" type="button" (click)="confirming.set(false)">{{ 'Cancel' | tx }}</button><button ui-button variant="danger" type="button" (click)="withdraw()">{{ 'Withdraw request' | tx }}</button></div>
    </ui-modal>
  `,
})
export class Requests {
  private readonly acts = inject(Act);
  protected readonly confirming = signal(false); protected readonly target = signal('');
  protected ask(id: unknown): void { this.target.set(String(id)); this.confirming.set(true); }
  protected withdraw(): void { this.confirming.set(false); this.acts.run(this.api.post(`/training-requests/${this.target()}/withdraw`), 'Request withdrawn', () => this.q.reload()); }
  protected readonly open = signal(false);
  private readonly api = inject(Api);
  protected readonly page = signal(0); protected readonly size = signal(25);
  protected readonly cols: GridCol[] = [
    { key: 'id', label: 'Request', kind: 'mono' }, { key: 'courseTitle', label: 'Course' }, { key: 'costEur', label: 'Cost', kind: 'eur', align: 'end' },
    { key: 'requestDate', label: 'Requested', kind: 'date' }, { key: 'currentStage', label: 'Waiting for', kind: 'badge' }, { key: 'state', label: 'State', kind: 'badge' },
  ];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/training-requests', { page: this.page(), size: this.size() }));
  protected readonly exportAll = () => this.api.fetchAll<Row>('/training-requests');
}

/* Certifications: employees register; Training validates. */
@Component({
  selector: 'app-certifications',
  imports: [Tx, PageFrame, Panel, Grid, Button, Modal, Input, Checkbox],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Certifications" [subtitle]="training() ? 'Validate or reject certification evidence.' : 'Register certifications with evidence so renewals can be tracked.'" [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      @if (!training()) { <div actions><button ui-button variant="primary" (click)="open.set(true)">{{ 'Register certification' | tx }}</button></div> }
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Certifications" [actionsTpl]="training() ? act : null" emptyText="No certifications." [loading]="q.loading()" [exportRows]="exportAll" [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" /></ui-panel>
    </app-page>
    <ng-template #act let-r>
      @if (r['validationState'] === 'PENDING') {
        <div class="row"><button ui-button size="sm" variant="primary" (click)="validate(r, 'VALIDATED')">{{ 'Validate' | tx }}</button><button ui-button size="sm" variant="danger" (click)="validate(r, 'REJECTED')">{{ 'Reject' | tx }}</button></div>
      }
    </ng-template>
    <ui-modal [(open)]="open" heading="Register certification" width="560px">
      <form class="stack" novalidate (submit)="$event.preventDefault(); submit()" aria-label="Register certification">
        <ui-input label="Name" [(value)]="f.name" [error]="shown()['name'] ?? ''" />
        <ui-input label="Issuer" [(value)]="f.issuer" [error]="shown()['issuer'] ?? ''" />
        <div class="row"><ui-input label="Obtained" type="date" [(value)]="f.obtained" [error]="shown()['obtainedDate'] ?? ''" /><ui-input label="Expires" type="date" [(value)]="f.expires" [error]="shown()['expirationDate'] ?? ''" /></div>
        <ui-input label="Evidence reference" [(value)]="f.evidence" [error]="shown()['evidenceReference'] ?? ''" hint="A reference to where the evidence is stored, not the document itself." />
        <ui-checkbox label="Relevant to my role" [(value)]="f.relevant" />
        <button type="submit" hidden></button>
      </form>
      <div footer><button ui-button variant="ghost" (click)="open.set(false)">{{ 'Cancel' | tx }}</button><button ui-button variant="primary" type="button" [loading]="busy()" (click)="submit()">{{ 'Register' | tx }}</button></div>
    </ui-modal>
  `,
})
export class Certifications {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  private readonly auth = inject(Auth);
  protected readonly training = computed(() => this.auth.role() === 'TRAINING');
  protected readonly page = signal(0); protected readonly size = signal(25); protected readonly open = signal(false); protected readonly busy = signal(false); protected readonly fe = signal<Record<string, string>>({});
  protected readonly f = { name: signal(''), issuer: signal(''), obtained: signal(''), expires: signal(''), evidence: signal(''), relevant: signal(true) };
  protected readonly cols: GridCol[] = [
    { key: 'employeeName', label: 'Employee' }, { key: 'name', label: 'Certification' }, { key: 'issuer', label: 'Issuer' },
    { key: 'expirationDate', label: 'Expires', kind: 'date', sortable: true }, { key: 'validationState', label: 'Validation', kind: 'badge' }, { key: 'validity', label: 'Validity', kind: 'badge' },
  ];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/certifications', { page: this.page(), size: this.size() }));
  protected readonly exportAll = () => this.api.fetchAll<Row>('/certifications');
  protected readonly attempted = signal(false);
  protected readonly clientErrors = computed(() => validateCertification({ name: this.f.name(), issuer: this.f.issuer(), obtained: this.f.obtained(), expires: this.f.expires(), evidence: this.f.evidence() }));
  /** Inline errors show after the first submit attempt; server field errors are merged on top. */
  protected readonly shown = computed(() => ({ ...(this.attempted() ? this.clientErrors() : {}), ...this.fe() }));
  protected submit(): void {
    this.attempted.set(true); this.fe.set({});
    if (Object.keys(this.clientErrors()).length) return;       // blocked until valid
    this.busy.set(true);
    this.acts.run(this.api.post('/certifications', { name: this.f.name(), issuer: this.f.issuer(), obtainedDate: this.f.obtained() || null, expirationDate: this.f.expires() || null,
      evidenceReference: this.f.evidence(), roleRelevant: this.f.relevant() }, idemKey()), 'Certification registered — pending validation',
      () => { this.busy.set(false); this.open.set(false); this.attempted.set(false); this.q.reload(); },
      (_m, p) => { this.busy.set(false); this.fe.set(mapServerErrors(p.fieldErrors, ['name', 'issuer', 'obtainedDate', 'expirationDate', 'evidenceReference'])); });
  }
  protected validate(r: Row, decision: string): void {
    this.acts.run(this.api.post(`/certifications/${r['id']}/validation`, { decision }), decision === 'VALIDATED' ? 'Certification validated' : 'Certification rejected', () => this.q.reload());
  }
}

import { Auth } from '../core/auth';
import { mapServerErrors, validateCertification } from '../core/validators';

/* Learning paths and platform access (read-only). */
@Component({
  selector: 'app-paths',
  imports: [PageFrame, Panel, Badge, Progress],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Learning paths" subtitle="Progress counts mandatory modules with completion evidence. A path with no mandatory modules shows no progress." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <h2 class="sec">Assigned paths</h2>
      @for (a of assignments(); track a['assignmentId']) {
        <ui-panel [heading]="a['pathName'] + (a['employeeName'] ? ' — ' + a['employeeName'] : '')" [subheading]="'Target ' + (a['targetDate'] ?? 'not set')">
          @if (a['progressAvailable']) {
            <ui-progress [value]="a['progress']" [label]="a['completedMandatoryModules'] + ' of ' + a['mandatoryModules'] + ' mandatory modules (' + a['progress'] + '%)'" />
          } @else { <p class="muted">Progress is not available (no mandatory modules).</p> }
          <ul class="mods">
            @for (m of a['modules']; track m.moduleId) {
              <li><span>{{ m.sequence }}. {{ m.courseTitle || m.courseId }}</span>
                @if (m.mandatory) { <ui-badge tone="brand">Mandatory</ui-badge> }
                <ui-badge [tone]="m.complete ? 'success' : 'neutral'">{{ m.complete ? 'Complete' : 'Not complete' }}</ui-badge>
                @if (m.completionDate) { <small>{{ m.completionDate }}</small> }</li>
            }
          </ul>
        </ui-panel>
      } @empty { <p class="muted">No learning path is assigned.</p> }
      <h2 class="sec">Path definitions</h2>
      @for (p of paths(); track p['id']) {
        <ui-panel [heading]="p['name']" [subheading]="p['modules'].length + ' modules'">
          <ol class="mods">@for (m of p['modules']; track m.moduleId) { <li><span>{{ m.sequence }}. {{ m.courseTitle }}</span>@if (m.mandatory) { <ui-badge tone="brand">Mandatory</ui-badge> }</li> }</ol>
        </ui-panel>
      }
    </app-page>
  `,
  styles: `.mods { list-style: none; padding: 0; margin-top: 12px; display: flex; flex-direction: column; gap: 8px; } li { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; } .sec { font-size: 18px; margin-top: 8px; } .muted { color: var(--ink-3); } small { color: var(--ink-3); }`,
})
export class Paths {
  private readonly api = inject(Api);
  protected readonly q = new Query(() => this.api.get<{ paths: Record<string, any>[]; assignments?: Record<string, any>[] }>('/learning-paths'));
  protected readonly paths = computed(() => this.q.data()?.paths ?? []);
  protected readonly assignments = computed(() => this.q.data()?.assignments ?? []);
}

@Component({
  selector: 'app-access',
  imports: [PageFrame, Panel, Grid],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Platform access" subtitle="Your entitlements per learning platform. Unknown means the source has no entitlement record." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <ui-panel [flush]="true"><app-grid [cols]="cols" [rows]="q.data()?.items ?? []" caption="Platform access" emptyText="No access records." [page]="0" [size]="100" [total]="0" /></ui-panel>
    </app-page>
  `,
})
export class Access {
  private readonly api = inject(Api);
  protected readonly cols: GridCol[] = [
    { key: 'employeeName', label: 'Employee' }, { key: 'provider', label: 'Platform' }, { key: 'entitlement', label: 'Entitlement', kind: 'badge' },
    { key: 'renewalDate', label: 'Renewal', kind: 'date' }, { key: 'activityRecords', label: 'Activity records', kind: 'num', align: 'end' },
  ];
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/platform-access', { size: 100 }));
}
void [Input];
