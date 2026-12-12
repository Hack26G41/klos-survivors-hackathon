import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { of } from 'rxjs';
import { Act, idemKey } from '../core/act';
import { Api } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { Tx } from '../core/tx.pipe';
import { I18n } from '../core/i18n.service';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Kpi, KpiGrid } from '../shared/ui-bits';
import { Badge, Button, Input, Modal, Panel, Progress, Select, Textarea } from '../ui';

interface PositionRef { id: string; title: string; family: string; rank: number; skills: { id: string; name: string }[]; next: string[] }
type Tone = 'success' | 'warning' | 'danger' | 'brand' | 'accent' | 'neutral';

const STATE: Record<string, { label: string; tone: Tone }> = {
  ROLE: { label: 'From your role', tone: 'success' }, TRAINING: { label: 'From training', tone: 'brand' }, MISSING: { label: 'To learn', tone: 'warning' },
};
export const ACTION: Record<string, { label: string; tone: Tone }> = {
  HIRE_SENIORS: { label: 'Hire seniors', tone: 'danger' }, TRAIN_TO_SENIOR: { label: 'Train towards senior', tone: 'warning' }, PROMOTE: { label: 'Review for promotion', tone: 'brand' },
  GROW_JUNIORS: { label: 'Hire juniors', tone: 'accent' }, BALANCED: { label: 'Balanced', tone: 'success' },
};

/* ------------------------------------------------------------ Career path (Employee) */
@Component({
  selector: 'app-career',
  imports: [Tx, PageFrame, Panel, Select, Button, Progress, Badge, Grid, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Career path" subtitle="Pick where you are and where you want to go. The plan lists the skills you still need and one course for each." [loading]="positions.loading()" [error]="positions.error()" [hasData]="positions.data() !== null" [retryable]="true" (retry)="positions.reload()">
      <ui-panel>
        <div class="pick">
          <ui-select label="Current position" [options]="currentOptions()" [(value)]="current" />
          <span class="arrow" aria-hidden="true">→</span>
          <ui-select label="Target position" [options]="targetOptions()" [(value)]="target" />
        </div>
        @if (plan.data(); as p) {
          <p class="muted">{{ 'HR job title: {title} · Seniority: {level}' | tx: { title: p['jobTitle'] || '—', level: p['seniority'] } }}
            @if (!p['currentFromHr'] && p['current']) { · {{ 'chosen by you' | tx }} }</p>
        }
      </ui-panel>

      @if (plan.data(); as p) {
        @if (!p['target']) {
          <ui-panel heading="Choose a target position">
            @if (suggested().length) {
              <p>{{ 'Usual next steps from your position:' | tx }}</p>
              <div class="row">@for (s of suggested(); track s.id) { <button ui-button variant="soft" (click)="target.set(s.id)">{{ s.title }}</button> }</div>
            } @else { <p class="muted">{{ 'Pick any position in the list above.' | tx }}</p> }
          </ui-panel>
        } @else {
          <ui-panel [heading]="'Your path to ' + p['target'].title">
            <ui-progress [value]="p['readiness']" [label]="skillsLine(p)" />
            <ul class="skills">
              @for (k of p['skills']; track k.id) {
                <li><ui-badge [tone]="state(k.state).tone">{{ state(k.state).label | tx }}</ui-badge> <strong>{{ k.name }}</strong>
                  @if (k.evidence.length) { <span class="muted"> · {{ k.evidence.slice(0, 2).join(', ') }}</span> }</li>
              }
            </ul>
            @if (p['uncoveredSkills'].length) {
              <p class="warn" role="note">{{ 'No catalogue course teaches {skills} yet. The Training team sees this gap.' | tx: { skills: names(p['uncoveredSkills']) } }}</p>
            }
            <p class="muted">{{ 'Skills “from your role” are implied by your position and seniority; “from training” by courses you completed. A plan prepares you for a review; it does not promote anyone.' | tx }}</p>
          </ui-panel>
          @if (p['courses'].length) {
            <ui-panel heading="Courses in the plan" [subheading]="hoursLine(p)" [flush]="true">
              <app-grid [cols]="cols" [rows]="courseRows()" caption="Courses in the plan" [actionsTpl]="open" [page]="0" [size]="100" [total]="0" />
            </ui-panel>
            <div class="row">
              @if (started(p)) {
                <ui-badge tone="success">{{ 'Started' | tx }}</ui-badge>
                <a ui-button variant="primary" routerLink="/employee/paths">{{ 'Open my learning paths' | tx }}</a>
              } @else {
                <button ui-button variant="primary" [loading]="busy()" (click)="start()">{{ 'Start this path' | tx }}</button>
                <span class="muted">{{ 'Saves it as a learning path with a 6-month target and enrols you in its free courses.' | tx }}</span>
              }
            </div>
          }
        }
      }
    </app-page>
    <ng-template #open let-r>@if (r['url']) { <a ui-button size="sm" variant="soft" [href]="r['url']" target="_blank" rel="noopener noreferrer">{{ 'Open course' | tx }}</a> }</ng-template>
  `,
  styles: `
    .pick { display: grid; grid-template-columns: 1fr auto 1fr; gap: 12px; align-items: end; }
    .arrow { font-size: 22px; color: var(--ink-3); padding-bottom: 10px; }
    @media (max-width: 640px) { .pick { grid-template-columns: 1fr; } .arrow { display: none; } }
    .skills { list-style: none; padding: 0; margin: 14px 0 0; display: grid; gap: 8px; }
    .muted { color: var(--ink-3); font-size: 13px; } .warn { color: var(--warning); }
    .row { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; }
  `,
})
export class CareerPath {
  private readonly api = inject(Api); private readonly acts = inject(Act); private readonly route = inject(ActivatedRoute);
  protected readonly positions = new Query(() => this.api.get<PositionRef[]>('/career/positions'));
  protected readonly current = signal(''); protected readonly target = signal(this.route.snapshot.queryParamMap.get('target') ?? '');
  protected readonly busy = signal(false);
  private readonly tick = signal(0);
  protected readonly plan = new Query(() => { this.tick(); return this.api.get<Record<string, any>>('/career/plan', { current: this.current(), target: this.target() }); });
  private seeded = false;
  constructor() {
    // the current position starts as the one the HR job title maps to
    effect(() => { const p = this.plan.data(); if (p && !this.seeded) { this.seeded = true; untracked(() => { if (!this.current() && p['current']) this.current.set(p['current'].id); }); } });
  }
  private byId = computed(() => new Map((this.positions.data() ?? []).map((p) => [p.id, p])));
  protected readonly suggested = computed(() => ((this.plan.data()?.['suggestedTargets'] ?? []) as string[]).map((id) => this.byId().get(id)).filter((p): p is PositionRef => !!p));
  protected readonly currentOptions = computed(() => [{ value: '', label: 'Not in the list' }, ...(this.positions.data() ?? []).map((p) => ({ value: p.id, label: `${p.title} (${p.family})` }))]);
  protected readonly targetOptions = computed(() => {
    const sug = new Set(this.suggested().map((s) => s.id));
    const all = (this.positions.data() ?? []).filter((p) => p.id !== this.current());
    return [{ value: '', label: 'Choose a target…' },
      ...all.filter((p) => sug.has(p.id)).map((p) => ({ value: p.id, label: `${p.title} · suggested` })),
      ...all.filter((p) => !sug.has(p.id)).map((p) => ({ value: p.id, label: `${p.title} (${p.family})` }))];
  });
  protected readonly cols: GridCol[] = [
    { key: 'title', label: 'Course' }, { key: 'skillList', label: 'Skill' }, { key: 'provider', label: 'Provider' }, { key: 'durationHours', label: 'Hours', kind: 'num', align: 'end' }, { key: 'state', label: 'Status', kind: 'badge' },
  ];
  protected readonly courseRows = computed<Row[]>(() => ((this.plan.data()?.['courses'] ?? []) as Row[]).map((c) => ({ ...c, skillList: (c['skills'] as string[]).join(', '), state: c['enrolled'] ? 'ENROLLED' : c['free'] ? 'FREE' : 'NEEDS_A_REQUEST' })));
  protected state(s: string) { return STATE[s] ?? STATE['MISSING']; }
  protected names(l: { name: string }[]): string { return l.map((x) => x.name).join(', '); }
  protected skillsLine(p: Record<string, any>): string {
    const all = (p['skills'] as any[]).length, have = (p['skills'] as any[]).filter((k) => k.state !== 'MISSING').length;
    return `${have} of ${all} skills`;
  }
  protected hoursLine(p: Record<string, any>): string {
    const unknown = p['coursesWithoutDuration'];
    const n = (p['courses'] as any[]).length;
    if (unknown === n) return `${n} course(s); their duration is not recorded`;
    return `${p['totalHours']} h in total` + (unknown ? ` (${unknown} course(s) have no recorded duration)` : '');
  }
  protected started(p: Record<string, any>): boolean { return !!p['startedPathId'] && p['startedPathId'] === p['pathId']; }
  protected start(): void {
    this.busy.set(true);
    this.acts.run(this.api.post<{ enrolled: number }>('/career/plan/start', { current: this.current() || null, target: this.target() }, idemKey()), 'Career path started — it is in your learning paths',
      () => { this.busy.set(false); this.tick.update((n) => n + 1); }, () => this.busy.set(false));
  }
}

/* ------------------------------------------------------------ Skills and workforce (Manager, Training) */
@Component({
  selector: 'app-skills',
  imports: [Tx, PageFrame, Panel, Kpi, KpiGrid, Grid, Input, Button, Badge, Modal, Textarea, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page [title]="isTraining() ? 'Skills and workforce' : 'Team skills'" subtitle="Seniority mix, people ready for a senior review and where to train or hire, from the skills map. Change the assumptions to test other targets." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <ui-panel heading="Assumptions">
        <div class="row up">
          <ui-input label="Target share of seniors (%)" type="number" [(value)]="senior" />
          <ui-input label="Skills needed to be ready (%)" type="number" [(value)]="ready" />
          <ui-input label="Minimum share of juniors (%)" type="number" [(value)]="junior" />
          <button ui-button variant="primary" (click)="apply()">{{ 'Apply' | tx }}</button>
        </div>
        @if (q.data(); as w) { <p class="muted">{{ w['assumptions'].impliedSkills | tx }}</p> }
      </ui-panel>
      @if (q.data(); as w) {
        <app-kpi-grid>
          <app-kpi label="People mapped to a position" [value]="w['mapped']" [caption]="'of ' + w['people'] + ' in scope'" />
          <app-kpi label="Seniors" [value]="w['total'].seniorShare + '%'" [caption]="w['total'].senior + ' people'" />
          <app-kpi label="Juniors" [value]="w['total'].junior" [caption]="w['total'].experienced + ' experienced'" />
          <app-kpi label="Ready for a senior review" [value]="w['total'].readyForReview" [caption]="w['total'].closeToReady + ' close to ready'" />
        </app-kpi-grid>
        <ui-panel heading="What the numbers say">
          <p class="lead"><ui-badge [tone]="act(w['total'].action).tone">{{ act(w['total'].action).label | tx }}</ui-badge> {{ why(w['total'], 'Whole scope') }}</p>
          <ul class="why">@for (f of w['families']; track f.key) { <li><ui-badge [tone]="act(f.action).tone">{{ act(f.action).label | tx }}</ui-badge> {{ why(f, f.title) }}</li> }</ul>
        </ui-panel>
        <ui-panel heading="By position" [flush]="true">
          <app-grid [cols]="posCols" [rows]="posRows()" caption="By position" [page]="0" [size]="100" [total]="0" />
        </ui-panel>
        <ui-panel heading="Skill coverage" subheading="People whose position needs the skill, and how many have it from their role or from training. Skills with no catalogue course come first." [flush]="true">
          <app-grid [cols]="skillCols" [rows]="skillRows()" caption="Skill coverage" [actionsTpl]="isTraining() ? draftTpl : null" [page]="0" [size]="100" [total]="0" />
        </ui-panel>
        @if (w['unmapped']) {
          <p class="muted">{{ '{n} people have a job title that is not in the skills map yet ({titles}).' | tx: { n: w['unmapped'], titles: titles(w['unmappedTitles']) } }}</p>
        }
      }
      @if (isTraining()) {
        <ui-panel heading="Course drafts" subheading="Drafted by the assistant for skills no course covers. Nobody sees a draft until you publish it.">
          @if (!(drafts.data() ?? []).length) { <p class="muted">{{ 'No drafts yet. Use “Draft a course” on a skill with no course, or ask the assistant.' | tx }}</p> }
          @for (d of drafts.data() ?? []; track d['id']) {
            <article class="draft">
              <div class="dh"><strong>{{ d['title'] }}</strong> <ui-badge [tone]="d['status'] === 'PUBLISHED' ? 'success' : d['status'] === 'REJECTED' ? 'neutral' : 'warning'">{{ draftLabel(d['status']) | tx }}</ui-badge>
                <span class="muted">{{ d['id'] }} · {{ d['skill'] }} · {{ d['durationHours'] }} h</span></div>
              <p class="outline">{{ d['description'] }}</p>
              @if (d['status'] === 'AWAITING_REVIEW') {
                <div class="row">
                  <button ui-button size="sm" variant="primary" (click)="publish(d)">{{ 'Publish' | tx }}</button>
                  <a ui-button size="sm" variant="soft" routerLink="/training/catalogue" [queryParams]="{ q: d['title'] }">{{ 'Edit in the catalogue' | tx }}</a>
                  <button ui-button size="sm" variant="ghost" (click)="rejecting.set(d)">{{ 'Reject' | tx }}</button>
                </div>
              }
            </article>
          }
        </ui-panel>
      }
    </app-page>
    <ng-template #draftTpl let-r>@if (r['draftPending']) { <span class="muted">{{ 'Draft awaiting review' | tx }}</span> } @else if (r['noCourse']) { <button ui-button size="sm" variant="soft" [loading]="drafting() === r['id']" (click)="draft(r)">{{ 'Draft a course' | tx }}</button> }</ng-template>
    <ui-modal [open]="!!rejecting()" (openChange)="rejecting.set(null)" heading="Reject this draft?" width="480px">
      <ui-textarea label="Reason" [rows]="3" [(value)]="reason" />
      <div footer>
        <button ui-button variant="ghost" (click)="rejecting.set(null)">{{ 'Cancel' | tx }}</button>
        <button ui-button variant="primary" [disabled]="reason().trim().length < 3" (click)="reject()">{{ 'Reject' | tx }}</button>
      </div>
    </ui-modal>
  `,
  styles: `
    .row { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; } .up { align-items: flex-end; }
    .muted { color: var(--ink-3); font-size: 13px; } .lead { font-size: 15px; }
    .why { list-style: none; padding: 0; margin: 8px 0 0; display: grid; gap: 8px; }
    .draft { border-top: 1px solid var(--line); padding: 12px 0; } .draft:first-of-type { border-top: 0; }
    .dh { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; } .outline { white-space: pre-line; color: var(--ink-2); font-size: 13.5px; }
  `,
})
export class SkillsWorkforce {
  private readonly api = inject(Api); private readonly acts = inject(Act); private readonly auth = inject(Auth);
  protected readonly isTraining = computed(() => this.auth.role() === 'TRAINING');
  protected readonly senior = signal('60'); protected readonly ready = signal('80'); protected readonly junior = signal('10');
  private readonly applied = signal({ targetSeniorShare: 60, readiness: 80, juniorFloor: 10 });
  private readonly tick = signal(0);
  protected readonly q = new Query(() => { this.tick(); return this.api.get<Record<string, any>>('/skills/workforce', this.applied()); });
  protected readonly drafts = new Query(() => { this.tick(); return this.isTraining() ? this.api.get<Row[]>('/skills/drafts') : of([] as Row[]); });
  protected readonly drafting = signal<string | null>(null);
  protected readonly rejecting = signal<Row | null>(null); protected readonly reason = signal('');
  protected readonly posCols: GridCol[] = [
    { key: 'family', label: 'Family' }, { key: 'title', label: 'Position' }, { key: 'headcount', label: 'People', kind: 'num', align: 'end' },
    { key: 'mix', label: 'Junior / Experienced / Senior' }, { key: 'share', label: 'Seniors', align: 'end' }, { key: 'readyForReview', label: 'Ready', kind: 'num', align: 'end' },
    { key: 'closeToReady', label: 'Close', kind: 'num', align: 'end' }, { key: 'signal', label: 'Signal', kind: 'badge' },
  ];
  protected readonly skillCols: GridCol[] = [
    { key: 'name', label: 'Skill' }, { key: 'peopleNeeding', label: 'People needing it', kind: 'num', align: 'end' }, { key: 'cov', label: 'Have it', align: 'end' },
    { key: 'throughTraining', label: 'From training', kind: 'num', align: 'end' }, { key: 'courses', label: 'Courses', kind: 'num', align: 'end' }, { key: 'where', label: 'Positions' },
  ];
  protected readonly posRows = computed<Row[]>(() => ((this.q.data()?.['positions'] ?? []) as Row[]).map((p) => ({ ...p, mix: `${p['junior']} / ${p['experienced']} / ${p['senior']}`, share: `${p['seniorShare']}%`, signal: p['action'] })));
  protected readonly skillRows = computed<Row[]>(() => ((this.q.data()?.['skills'] ?? []) as Row[]).map((k) => ({ ...k, cov: `${k['coverage']}%`, where: (k['positions'] as string[]).join(', '), name: k['noCourse'] ? `${k['name']} — no course` : k['name'] })));
  protected act(a: string) { return ACTION[a] ?? ACTION['BALANCED']; }
  private readonly i18n = inject(I18n);
  /** The explanation, built here from the numbers so it follows the interface language. */
  protected why(b: Record<string, any>, family: string): string {
    const v = { family: this.i18n.tx(family), share: b['seniorShare'] ?? 0, target: this.applied().targetSeniorShare, need: b['seniorsNeeded'], promote: b['promote'], train: b['trainToSenior'],
      hire: b['action'] === 'GROW_JUNIORS' ? b['hireJuniors'] : b['hireSeniors'], inside: b['promote'] + b['trainToSenior'], juniors: b['junior'] };
    const k: Record<string, string> = {
      HIRE_SENIORS: '{family}: {share}% seniors against a {target}% target. {need} more needed, only {inside} can get there from inside: hire {hire}.',
      TRAIN_TO_SENIOR: '{family}: {need} more seniors needed. {promote} ready for review now, {train} close enough to train, {hire} to hire.',
      PROMOTE: '{family}: {need} more seniors needed and {promote} people are ready for a review.',
      GROW_JUNIORS: '{family}: {share}% seniors, at or above target, but only {juniors} juniors: hire {hire} to build the next generation.',
      BALANCED: '{family}: {share}% seniors and enough juniors: no hiring signal.',
    };
    return this.i18n.tx(k[b['action']] ?? k['BALANCED'], v);
  }
  protected titles(l: { jobTitle: string; people: number }[]): string { return l.map((x) => `${x.jobTitle} ${x.people}`).join(', '); }
  protected draftLabel(s: unknown): string { return s === 'PUBLISHED' ? 'Published' : s === 'REJECTED' ? 'Rejected' : 'Awaiting review'; }
  protected apply(): void {
    const n = (v: string, d: number) => { const x = Number(v); return Number.isFinite(x) ? Math.max(0, Math.min(100, x)) : d; };
    this.applied.set({ targetSeniorShare: n(this.senior(), 60), readiness: Math.max(1, n(this.ready(), 80)), juniorFloor: n(this.junior(), 10) });
  }
  protected draft(r: Row): void {
    this.drafting.set(String(r['id']));
    this.acts.run(this.api.post('/skills/' + r['id'] + '/drafts', {}, idemKey()), 'Draft saved — review it below', () => { this.drafting.set(null); this.tick.update((n) => n + 1); }, () => this.drafting.set(null));
  }
  protected publish(d: Row): void { this.acts.run(this.api.post(`/skills/drafts/${d['id']}/publish`, {}), 'Published — the course is now in the catalogue', () => this.tick.update((n) => n + 1)); }
  protected reject(): void {
    const d = this.rejecting(); if (!d) return;
    this.acts.run(this.api.post(`/skills/drafts/${d['id']}/reject`, { reason: this.reason().trim() }), 'Draft rejected', () => { this.rejecting.set(null); this.reason.set(''); this.tick.update((n) => n + 1); });
  }
}

/* ------------------------------------------------------------ Onboarding (Manager, Training) */
@Component({
  selector: 'app-onboarding',
  imports: [Tx, PageFrame, Panel, Kpi, KpiGrid, Grid, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Onboarding" subtitle="People who joined recently get a KLx onboarding path: the company basics, then starter courses for their position." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions>@if (q.data(); as o) { <button ui-button variant="primary" [disabled]="!o['notAssigned']" [loading]="busy()" (click)="assign([])">{{ 'Assign onboarding to {n} newcomer(s)' | tx: { n: o['notAssigned'] } }}</button> }</div>
      @if (q.data(); as o) {
        <app-kpi-grid>
          <app-kpi label="Joined recently" [value]="o['total']" [caption]="'last ' + o['windowDays'] + ' days'" />
          <app-kpi label="Without onboarding" [value]="o['notAssigned']" />
          <app-kpi label="Target" [value]="o['targetDays'] + ' days'" caption="after the start date" />
        </app-kpi-grid>
        <ui-panel heading="Newcomers" [flush]="true">
          <app-grid [cols]="cols" [rows]="rows()" caption="Newcomers" [actionsTpl]="one" [page]="page()" [size]="25" [total]="o['total']" (pageChange)="page.set($event)"
            emptyText="Nobody joined in this period." />
        </ui-panel>
      }
      <ui-panel heading="Onboarding paths" subheading="Built from the skills map: the same company basics for everyone, then one starter course for each of the position's first three skills.">
        @for (t of templates.data() ?? []; track t.pathId) {
          <details><summary><strong>{{ t.name }}</strong> <span class="muted">· {{ t.modules.length }} {{ 'modules' | tx }}</span></summary>
            <ol>@for (m of t.modules; track m.courseId) { <li>{{ m.title }} <span class="muted">· {{ m.why | tx }}{{ m.mandatory ? '' : ' · ' + ('optional' | tx) }}</span></li> }</ol>
          </details>
        }
      </ui-panel>
    </app-page>
    <ng-template #one let-r>@if (!r['assigned']) { <button ui-button size="sm" variant="soft" (click)="assign([r['employeeId']])">{{ 'Assign' | tx }}</button> }</ng-template>
  `,
  styles: `.muted { color: var(--ink-3); font-size: 13px; } details { padding: 8px 0; border-top: 1px solid var(--line); } details:first-of-type { border-top: 0; } summary { cursor: pointer; } ol { margin: 8px 0 0; }`,
})
export class Onboarding {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  private readonly tick = signal(0);
  protected readonly page = signal(0); protected readonly busy = signal(false);
  protected readonly q = new Query(() => { this.tick(); return this.api.get<Record<string, any>>('/onboarding'); });
  protected readonly templates = new Query(() => this.api.get<{ pathId: string; name: string; modules: { courseId: string; title: string; why: string; mandatory: boolean }[] }[]>('/onboarding/paths'));
  protected readonly cols: GridCol[] = [
    { key: 'name', label: 'Person' }, { key: 'jobTitle', label: 'Job title' }, { key: 'startDate', label: 'Started', kind: 'date' },
    { key: 'pathName', label: 'Onboarding path' }, { key: 'state', label: 'Status', kind: 'badge' }, { key: 'done', label: 'Progress', align: 'end' }, { key: 'targetDate', label: 'Target date', kind: 'date' },
  ];
  protected readonly rows = computed<Row[]>(() => ((this.q.data()?.['newcomers'] ?? []) as Row[]).slice(this.page() * 25, this.page() * 25 + 25)
    .map((r) => ({ ...r, state: !r['assigned'] ? 'NOT_ASSIGNED' : r['progress'] === 100 ? 'COMPLETED' : 'ASSIGNED', done: r['progress'] == null ? '—' : `${r['progress']}%` })));
  protected assign(ids: string[]): void {
    this.busy.set(true);
    this.acts.run(this.api.post<{ assigned: number }>('/onboarding/assign', { employeeIds: ids }, idemKey()), 'Onboarding assigned', () => { this.busy.set(false); this.tick.update((n) => n + 1); }, () => this.busy.set(false));
  }
}
