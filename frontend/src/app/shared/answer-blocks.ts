import { ChangeDetectionStrategy, Component, OnInit, inject, input, output, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Api, toProblem } from '../core/api';
import { Auth, ROLE_PREFIX, Role } from '../core/auth';
import { I18n } from '../core/i18n.service';
import { ActionRef, Block } from '../core/assistant';
import { label, tone } from '../core/status';
import { Tx } from '../core/tx.pipe';
import { Sort, nextSort, sortRows } from '../core/table';
import { humanizeCode } from '../core/validators';
import { Badge, Button, Icon } from '../ui';

/** Rich answer blocks (stat tiles, tables, date pills, chips). Every value comes from the same tool result the screen uses. */
@Component({
  selector: 'app-answer-blocks',
  imports: [Tx, RouterLink, Badge, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (b of blocks(); track $index; let bi = $index) {
      @switch (b.type) {
        @case ('stats') {
          <ul class="tiles" [attr.aria-label]="'Key figures' | tx">
            @for (t of $any(b).tiles; track t.label) {
              <li class="tile"><span class="v">{{ t.value }}</span><span class="l">{{ txl(t.label) }}</span></li>
            }
          </ul>
        }
        @case ('table') {
          <div class="tbl">
            <p class="cap"><strong>{{ txl($any(b).title) }}</strong>
              @if ($any(b).total > visible(b, bi).length) { <span class="muted"> · {{ txl('Showing {n} of {total}', { n: visible(b, bi).length, total: $any(b).total }) }}</span> }</p>
            <div class="scroll" tabindex="0" role="region" [attr.aria-label]="$any(b).title">
              <table>
                <thead><tr>@for (c of $any(b).columns; track c.key) { <th scope="col" [class.num]="numeric(c.kind)" [attr.aria-sort]="ariaSort(bi, c.key)"><button type="button" class="sort" (click)="sortBy(bi, c.key)">{{ txl(c.label) }}<span aria-hidden="true">{{ arrow(bi, c.key) }}</span></button></th> }</tr></thead>
                <tbody>
                  @for (r of visible(b, bi); track $index) {
                    <tr>@for (c of $any(b).columns; track c.key) {
                      <td [class.num]="numeric(c.kind)">
                        @switch (c.kind) {
                          @case ('status') { <ui-badge [tone]="tone(r[c.key])">{{ txl(label(r[c.key])) }}</ui-badge> }
                          @case ('date') { @if (r[c.key]) { <span class="pill"><ui-icon name="calendar" [size]="12" />{{ r[c.key] }}</span> } @else { <span class="muted">—</span> } }
                          @case ('link') { @if (r[c.key]?.route) { <a class="cell" [routerLink]="path(r[c.key].route)" [queryParams]="query(r[c.key].route)">{{ r[c.key].text }}</a> } @else { {{ r[c.key]?.text ?? r[c.key] ?? '—' }} } }
                          @case ('url') { @if (isUrl(r[c.key])) { <a class="cell" [href]="r[c.key]" target="_blank" rel="noopener noreferrer">{{ txl('Open course') }} <ui-icon name="external" [size]="12" /></a> } @else { <span class="muted">{{ 'No link' | tx }}</span> } }
                          @case ('eur') { {{ money(r[c.key]) }} }
                          @case ('hours') { {{ hours(r[c.key]) }} }
                          @default { {{ r[c.key] ?? '—' }} }
                        }
                      </td>
                    }</tr>
                  }
                </tbody>
              </table>
            </div>
            @if ($any(b).rows.length > fold) { <button type="button" class="more" [attr.aria-expanded]="open().has(bi)" (click)="toggle(bi)">{{ open().has(bi) ? txl('Show less') : txl('Show all ({n})', { n: $any(b).rows.length }) }}</button> }
            @if ($any(b).link) { <a class="open" [routerLink]="path($any(b).link.route)" [queryParams]="query($any(b).link.route)">{{ txl($any(b).link.label) }} <ui-icon name="arrowRight" [size]="14" /></a> }
          </div>
        }
        @case ('pills') {
          <ul class="pills">
            @for (p of $any(b).items; track p.label) {
              <li class="pillbig"><ui-icon name="calendar" [size]="16" /><span class="d">{{ p.date }}</span><span>{{ p.label }}</span>
                @if (p.status) { <ui-badge [tone]="tone(p.status)">{{ txl(label(p.status)) }}</ui-badge> }</li>
            }
          </ul>
        }
        @case ('chips') {
          <p class="cap"><strong>{{ txl($any(b).title) }}</strong></p>
          <ul class="chips">@for (i of $any(b).items; track i) { <li class="chip">{{ i }}</li> }</ul>
        }
      }
    }
  `,
  styles: `
    :host { display: block; }
    .tiles { list-style: none; display: flex; flex-wrap: wrap; gap: 8px; margin: 10px 0 0; padding: 0; }
    .tile { display: flex; flex-direction: column; min-width: 96px; padding: 8px 12px; border: 1px solid var(--line); border-radius: 10px; background: var(--surface-2, var(--surface)); }
    .tile .v { font-family: var(--font-display, inherit); font-size: 22px; font-weight: 700; line-height: 1.1; } .tile .l { font-size: 12px; color: var(--ink-3); }
    .tbl { margin-top: 10px; } .cap { font-size: 13px; margin: 0 0 6px; } .muted { color: var(--ink-3); }
    .scroll { overflow: auto; border: 1px solid var(--line); border-radius: 10px; max-width: 100%; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; }
    th, td { text-align: left; padding: 7px 10px; border-bottom: 1px solid var(--line); vertical-align: top; } th { font-weight: 600; color: var(--ink-3); white-space: nowrap; } tr:last-child td { border-bottom: 0; }
    .sort { background: none; border: 0; padding: 0; font: inherit; color: inherit; cursor: pointer; text-align: inherit; } .sort:hover { color: var(--brand-text); } .sort:focus-visible, .more:focus-visible { outline: 2px solid var(--brand); outline-offset: 2px; }
    .more { display: block; background: none; border: 0; padding: 4px 0; margin-top: 4px; font: inherit; font-size: 13px; color: var(--brand-text); cursor: pointer; text-decoration: underline; }
    td { overflow-wrap: normal; word-break: normal; hyphens: manual; min-width: 7.5em; } td .pill, td ui-badge { white-space: nowrap; }
    .num { text-align: right; font-variant-numeric: tabular-nums; }
    .pill { display: inline-flex; align-items: center; gap: 4px; padding: 1px 8px; border-radius: 999px; background: var(--brand-soft); color: var(--brand-text); font-size: 12px; white-space: nowrap; }
    .cell { display: inline-flex; align-items: center; gap: 4px; color: var(--brand-text); white-space: nowrap; }
    .open { display: inline-flex; align-items: center; gap: 4px; margin-top: 6px; font-size: 13px; color: var(--brand-text); }
    .pills { list-style: none; padding: 0; margin: 10px 0 0; display: flex; flex-wrap: wrap; gap: 8px; }
    .pillbig { display: inline-flex; align-items: center; gap: 8px; padding: 6px 12px; border: 1px solid var(--line); border-radius: 999px; background: var(--brand-soft); color: var(--brand-text); }
    .pillbig .d { font-weight: 700; font-variant-numeric: tabular-nums; }
    .chips { list-style: none; padding: 0; margin: 4px 0 0; display: flex; flex-wrap: wrap; gap: 6px; } .chip { padding: 3px 10px; border-radius: 999px; border: 1px solid var(--line); font-size: 13px; }
  `,
})
export class AnswerBlocks {
  readonly blocks = input.required<Block[]>();
  /** The language the question was asked in; headers and statuses follow it even when the screen is in another one. */
  readonly lang = input<'en' | 'fr' | 'pt'>();
  private readonly i18n = inject(I18n);
  protected txl(text: string, params?: Record<string, string | number>): string {
    const l = this.lang();
    return l === 'fr' ? this.i18n.txIn('fr', text, params) : l === 'pt' ? this.i18n.txIn('pt-PT', text, params) : this.i18n.tx(text, params);
  }
  protected readonly tone = tone;
  protected readonly fold = 8;
  protected readonly open = signal<ReadonlySet<number>>(new Set());
  private readonly sorts = signal<Record<number, Sort>>({});
  protected toggle(i: number): void { this.open.update((s) => { const n = new Set(s); if (!n.delete(i)) n.add(i); return n; }); }
  protected sortBy(i: number, key: string): void { this.sorts.update((s) => ({ ...s, [i]: nextSort(s[i], key) })); }
  protected ariaSort(i: number, key: string): string | null { const s = this.sorts()[i]; return s?.key === key ? (s.dir === 1 ? 'ascending' : 'descending') : null; }
  protected arrow(i: number, key: string): string { const s = this.sorts()[i]; return s?.key === key ? (s.dir === 1 ? ' ▲' : ' ▼') : ''; }
  protected visible(b: any, i: number): any[] {
    const sort = this.sorts()[i];
    const rows = sortRows(b.rows as Record<string, any>[], sort, b.columns.find((c: any) => c.key === sort?.key)?.kind ?? 'text');
    return this.open().has(i) ? rows : rows.slice(0, this.fold);
  }
  protected numeric(kind: string): boolean { return kind === 'number' || kind === 'eur' || kind === 'hours'; }
  protected isUrl(v: unknown): boolean { return typeof v === 'string' && /^https?:\/\//.test(v); }
  protected money(v: unknown): string {
    if (v === null || v === undefined || v === '') return '—';
    return Number.isNaN(Number(v)) ? String(v) : new Intl.NumberFormat(this.i18n.lang(), { style: 'currency', currency: 'EUR', maximumFractionDigits: 0 }).format(Number(v));   // "No budget" stays words
  }
  protected hours(v: unknown): string { return v === null || v === undefined || v === '' ? '—' : new Intl.NumberFormat(this.i18n.lang(), { maximumFractionDigits: 1 }).format(Number(v)) + ' h'; }
  protected readonly label = label;
  protected path(route: string): string { return route.split('?')[0]; }
  protected query(route: string): Record<string, string> { const q = route.split('?')[1]; return q ? Object.fromEntries(new URLSearchParams(q)) : {}; }
}

interface CourseOption { courseId: string; title: string; provider?: string; costEur: number; durationHours: number; free?: boolean; durationKnown?: boolean }
const CHOOSERS = ['CHOOSE_COURSE', 'CHOOSE_ASSIGNMENT'];
interface DecisionRow { id: string; person: string; title: string; costEur: number | null; zeroCost: boolean }
const QUICK_REASONS = ['Needed for my current project', 'Required for my role', 'Part of my development plan'];
interface Preview { rows?: DecisionRow[]; payload: Record<string, any>; lines?: { label: string; value: string }[]; button?: string; editable?: boolean; notes?: string[]; preview?: { count: number; willSkip: number; recipients: { name: string; overdue: number }[] } }

/** A proposed action. Nothing is written until Confirm; the server runs the same validation, permissions and audit as the normal screens. */
@Component({
  selector: 'app-action-card',
  imports: [Tx, RouterLink, Button, Icon, Badge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card" [attr.aria-label]="'Proposed action' | tx">
      <div class="head"><ui-icon name="zap" [size]="16" /><strong>{{ action().title }}</strong>
        <ui-badge [tone]="state() === 'CONFIRMED' ? 'success' : state() === 'FAILED' ? 'danger' : 'neutral'">{{ (busy() && pv() && state() === 'PROPOSED' ? 'Working…' : stateLabel()) | tx }}</ui-badge></div>
      @if (state() === 'PROPOSED') {
        <p class="muted">{{ 'I will not change anything until you confirm.' | tx }}</p>
        @if (pv(); as p) {
          @if (action().kind === 'REQUEST_COURSE') {
            <dl class="kv"><dt>{{ 'Course' | tx }}</dt><dd>{{ p.payload['title'] }}</dd><dt>{{ 'Cost (€)' | tx }}</dt><dd>{{ p.payload['free'] ? ('Free' | tx) : p.payload['costEur'] }}</dd><dt>{{ 'Duration (hours)' | tx }}</dt><dd>{{ p.payload['durationHours'] }}</dd></dl>
          }
          @if (action().kind === 'REQUEST_COURSE' && !p.payload['free']) {
            <label class="lbl" [for]="'j' + action().id">{{ 'Justification' | tx }}</label>
            <textarea [id]="'j' + action().id" class="ta" rows="2" maxlength="1000" [value]="just()" (input)="just.set($any($event.target).value)"></textarea>
          }
          @if (chooser()) {
            <fieldset class="choices">
              <legend class="lbl">{{ 'Which course do you want?' | tx }}</legend>
              @for (o of options(); track o.courseId) {
                <label class="choice" [class.on]="chosen() === o.courseId">
                  <input type="radio" [name]="'c' + action().id" [value]="o.courseId" [checked]="chosen() === o.courseId" (change)="chosen.set(o.courseId)" />
                  <span class="ct">{{ o.title }}</span>
                  <span class="cm">{{ o.provider }} · {{ +o.costEur > 0 ? (o.costEur + ' €') : ('Free' | tx) }} · {{ o.durationKnown === false ? ('Duration not recorded' | tx) : ('{n} h' | tx: { n: +o.durationHours }) }}</span>
                </label>
              }
            </fieldset>
            @if (action().kind === 'CHOOSE_COURSE' && !chosenFree()) {
              <label class="lbl" [for]="'j' + action().id">{{ 'Justification (optional)' | tx }}</label>
              <textarea [id]="'j' + action().id" class="ta" rows="2" maxlength="1000" [value]="just()" (input)="just.set($any($event.target).value)"></textarea>
            }
          }
          @if (action().kind === 'BULK_DECIDE') {
            <ul class="decide">
              @for (r of rows(); track r.id) {
                <li><label><input type="checkbox" [checked]="picked(r.id)" (change)="toggle(r.id)" />
                  <span><strong>{{ r.id }}</strong> · {{ r.person }}<br /><span class="muted">{{ r.title }} · {{ r.zeroCost ? ('Free' | tx) : (r.costEur + ' €') }}</span></span></label></li>
              }
            </ul>
            <label class="lbl" [for]="'j' + action().id">{{ 'Reason (needed to reject)' | tx }}</label>
            <textarea [id]="'j' + action().id" class="ta" rows="2" maxlength="1000" [value]="just()" (input)="just.set($any($event.target).value)"></textarea>
          }
          @if (p.lines?.length) {
            <dl class="kv">@for (l of p.lines; track l.label) { <dt>{{ l.label | tx }}</dt><dd>{{ l.value }}</dd> }</dl>
          }
          @if (p.editable) {
            <label class="lbl" [for]="'j' + action().id">{{ 'Justification (optional)' | tx }}</label>
            <textarea [id]="'j' + action().id" class="ta" rows="2" maxlength="1000" [value]="just()" (input)="just.set($any($event.target).value)"></textarea>
          }
          @if (p.editable || (action().kind === 'REQUEST_COURSE' && !p.payload['free']) || (action().kind === 'CHOOSE_COURSE' && !chosenFree())) {
            <div class="quick" role="group" [attr.aria-label]="'Quick justifications' | tx">@for (r of reasons; track r) { <button ui-button size="sm" variant="ghost" type="button" (click)="just.set(i18n.tx(r))">{{ r | tx }}</button> }</div>
          }
          @if (p.preview; as r) {
            <p><strong>{{ '{n} people will be reminded' | tx: { n: r.count - r.willSkip } }}</strong>
              @if (r.willSkip) { · {{ '{n} will be skipped (already reminded).' | tx: { n: r.willSkip } }} }</p>
            <ul class="names">@for (x of r.recipients.slice(0, 8); track $index) { <li>{{ x.name }} <span class="muted">({{ x.overdue }})</span></li> }</ul>
          }
          @for (n of p.notes ?? []; track n) { <p class="muted">{{ n | tx }}</p> }
        }
        @if (chooser() && !chosen() && pv()) { <p class="muted">{{ 'Pick a course to enable Submit.' | tx }}</p> }
        @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
        <div class="row">
          @if (!pv() && error() && action().kind !== 'OPEN_VIEW') { <button ui-button size="sm" variant="soft" type="button" [disabled]="busy()" (click)="load()">{{ 'Try again' | tx }}</button> }
          @if (action().kind === 'BULK_DECIDE') {
            <button ui-button size="sm" variant="primary" type="button" [disabled]="busy() || !approvable().length" (click)="decide('APPROVED')">{{ 'Approve selected ({n})' | tx: { n: approvable().length } }}</button>
            <button ui-button size="sm" variant="soft" type="button" [disabled]="busy() || !ticked().length || just().trim().length < 3" (click)="decide('REJECTED')">{{ 'Reject selected ({n})' | tx: { n: ticked().length } }}</button>
          } @else {
          <button ui-button size="sm" variant="primary" type="button" [disabled]="busy() || (!pv() && action().kind !== 'OPEN_VIEW') || (chooser() && !chosen())" (click)="confirm()">{{ (pv()?.button ?? confirmLabel()) | tx }}</button>
          }
          <button ui-button size="sm" variant="ghost" type="button" [disabled]="busy()" (click)="dismiss()">{{ 'Dismiss' | tx }}</button>
        </div>
      } @else if (state() === 'CONFIRMED') {
        <p>@if (result()['enrolledIn']?.length) { {{ 'Enrolled in: {names}.' | tx: { names: result()['enrolledIn'].join(', ') } }} }
          @if (result()['requestIds']?.length) { {{ 'Submitted: {ids}.' | tx: { ids: result()['requestIds'].join(', ') } }} }
          @else if (result()['enrolledIn']) { }
          @else if (action().kind === 'START_CAREER_PATH') { {{ 'Your path “{name}” is saved in your learning paths; you are enrolled in {n} free course(s).' | tx: { name: result()['name'], n: result()['enrolled'] } }} }
          @else if (action().kind === 'ASSIGN_ONBOARDING') { {{ '{n} newcomer(s) got their onboarding path and were notified.' | tx: { n: result()['assigned'] } }} }
          @else if (action().kind === 'DRAFT_COURSE') { {{ 'Draft “{title}” saved. Review and publish it on the Skills screen.' | tx: { title: result()['title'] } }} }
          @else if (result()['enrolled']) { {{ 'You are enrolled in “{title}”. It is listed under My courses in My training.' | tx: { title: result()['title'] } }} }
          @else if (action().kind === 'WITHDRAW_REQUEST') { {{ 'Request {id} was withdrawn.' | tx: { id: result()['requestId'] } }} }
          @else if (action().kind === 'APPROVE_REQUEST') { {{ 'Request {id} was approved.' | tx: { id: result()['requestId'] } }} }
          @else if (action().kind === 'REJECT_REQUEST') { {{ 'Request {id} was rejected.' | tx: { id: result()['requestId'] } }} }
          @else if (result()['approved'] !== undefined) { {{ '{n} approved, {failed} not approved.' | tx: { n: result()['approved'], failed: result()['failed'] } }} }
          @else if (result()['rejected'] !== undefined) { {{ '{n} rejected, {failed} not rejected.' | tx: { n: result()['rejected'], failed: result()['failed'] } }} }
          @else if (result()['created'] !== undefined) { {{ '{n} assignment(s) created.' | tx: { n: result()['created'] } }} }
          @else if (result()['requestId'] && result()['title']) { {{ 'Your request for “{title}” was submitted to your manager.' | tx: { title: result()['title'] } }} }
          @else if (result()['requestId']) { {{ 'Request {id} was submitted to your manager.' | tx: { id: result()['requestId'] } }} }
          @else if (result()['sent'] !== undefined) { {{ '{sent} reminders sent, {skipped} skipped.' | tx: { sent: result()['sent'], skipped: result()['skipped'] } }} }
          @else if (result()['remindOn']) { {{ 'Reminder set for {date}.' | tx: { date: result()['remindOn'] } }} }
          @else { {{ 'Done.' | tx }} }
          @if (result()['requestId'] && result()['nextApprover']) { {{ 'Number {id}. Next: your manager, usually within {days} days.' | tx: { id: result()['requestId'], days: result()['expectedDays'] } }} }</p>
        @if (link(); as r) { <a class="go" [routerLink]="path(r)">{{ 'Open' | tx }} <ui-icon name="arrowRight" [size]="14" /></a> }
      } @else if (state() === 'RESOLVED') {
        <p class="muted">{{ result()['note'] }}</p>
        @if (link(); as r) { <a class="go" [routerLink]="path(r)">{{ 'Open' | tx }} <ui-icon name="arrowRight" [size]="14" /></a> }
      } @else if (state() === 'FAILED') { <p class="err">{{ error() || result()['message'] || ('This action could not be completed.' | tx) }}</p>
        @if (link(); as r) { <a class="go" [routerLink]="path(r)">{{ 'Open' | tx }} <ui-icon name="arrowRight" [size]="14" /></a> }
      }
    </section>
  `,
  styles: `
    .card { margin-top: 10px; padding: 10px 12px; border: 1px dashed var(--brand); border-radius: 12px; background: var(--surface); }
    .head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; } .muted { color: var(--ink-3); font-size: 13px; margin: 4px 0; }
    .row { display: flex; gap: 8px; margin-top: 8px; flex-wrap: wrap; } .err { color: var(--danger-text, var(--danger)); font-size: 13px; }
    .kv { display: grid; grid-template-columns: auto 1fr; gap: 2px 12px; margin: 6px 0; font-size: 13px; } .kv dt { color: var(--ink-3); } .kv dd { margin: 0; }
    .lbl { display: block; font-size: 12px; color: var(--ink-3); margin-top: 6px; } .ta { width: 100%; border: 1px solid var(--line); border-radius: 8px; padding: 6px 8px; background: var(--surface); color: inherit; font: inherit; }
    .names { margin: 4px 0; padding-left: 18px; font-size: 13px; }
    .quick { display: flex; flex-wrap: wrap; gap: 4px; margin-top: 4px; } .go { display: inline-flex; align-items: center; gap: 4px; font-size: 13px; color: var(--brand-text); } .kv dd { white-space: pre-wrap; overflow-wrap: anywhere; }
    .decide { list-style: none; margin: 6px 0; padding: 0; max-height: 260px; overflow: auto; font-size: 13px; } .decide li { border-top: 1px solid var(--line); } .decide label { display: flex; gap: 8px; align-items: flex-start; padding: 6px 0; cursor: pointer; } .decide input { margin-top: 3px; }
    .choices { border: 0; padding: 0; margin: 6px 0 0; display: grid; gap: 6px; }
    .choice { display: grid; grid-template-columns: auto 1fr; column-gap: 8px; align-items: start; padding: 8px 10px; border: 1px solid var(--line); border-radius: 10px; cursor: pointer; }
    .choice.on { border-color: var(--brand); background: var(--brand-soft); }
    .choice input { grid-row: span 2; margin-top: 3px; } .ct { font-size: 14px; font-weight: 600; } .cm { grid-column: 2; font-size: 12px; color: var(--ink-3); }
  `,
})
export class ActionCard implements OnInit {
  private readonly api = inject(Api); private readonly router = inject(Router); private readonly auth = inject(Auth);
  protected readonly i18n = inject(I18n); protected readonly reasons = QUICK_REASONS;
  readonly action = input.required<ActionRef>();
  readonly changed = output<ActionRef>();
  protected readonly pv = signal<Preview | null>(null);
  protected readonly just = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly local = signal<Partial<ActionRef>>({});
  protected readonly chosen = signal<string | null>(null);
  protected chooser = () => CHOOSERS.includes(this.action().kind);
  protected options = (): CourseOption[] => (this.pv()?.payload['options'] ?? []) as CourseOption[];
  protected confirmLabel = () => (this.action().kind === 'OPEN_VIEW' ? 'Open' : this.action().kind === 'CHOOSE_COURSE' ? (this.chosenFree() ? 'Enrol' : 'Submit request') : 'Confirm');
  /** A free course is enrolled straight away, so it needs no justification. */
  protected chosenFree = (): boolean => !!this.options().find((o) => o.courseId === this.chosen())?.free;

  /** Rows the person unticked on a decision card; every listed request starts ticked. */
  private readonly unticked = signal<ReadonlySet<string>>(new Set());
  protected rows = (): DecisionRow[] => this.pv()?.rows ?? [];
  protected picked = (id: string): boolean => !this.unticked().has(id);
  protected toggle(id: string): void { this.unticked.update((s) => { const n = new Set(s); if (!n.delete(id)) n.add(id); return n; }); }
  protected ticked = () => this.rows().filter((r) => this.picked(r.id));
  protected approvable = () => this.ticked().filter((r) => r.zeroCost);
  protected decide(decision: 'APPROVED' | 'REJECTED'): void {
    this.send({ decision, requestIds: (decision === 'APPROVED' ? this.approvable() : this.ticked()).map((r) => r.id), justification: this.just() });
  }

  /** What will happen is shown as soon as the card appears, so it has one primary button: the one that does it. */
  ngOnInit(): void { if (this.action().kind !== 'OPEN_VIEW' && this.action().status === 'PROPOSED') this.load(); }
  protected link = (): string | null => (typeof this.result()['route'] === 'string' ? this.result()['route'] : null);
  protected path(route: string): string { return route.split('?')[0]; }
  protected state = () => (this.local().status ?? this.action().status);
  protected result = (): Record<string, any> => (this.local().result ?? this.action().result ?? {}) as Record<string, any>;
  protected stateLabel = () => ({ PROPOSED: 'Waiting for you', CONFIRMED: 'Done', DISMISSED: 'Dismissed', FAILED: 'Failed', RESOLVED: 'No longer needed' })[this.state()];

  protected load(): void {
    this.busy.set(true); this.error.set('');
    this.api.get<Preview>(`/assistant/actions/${this.action().id}`).subscribe({
      next: (p) => { this.pv.set(p); this.just.set(String(p.payload['justification'] ?? '')); this.busy.set(false); },
      error: (e) => { this.error.set(humanizeCode(toProblem(e).code, toProblem(e).detail)); this.busy.set(false); },
    });
  }
  protected confirm(): void {
    const kind = this.action().kind;
    this.send(this.chooser() ? { courseId: this.chosen(), justification: this.just() } : kind === 'REQUEST_COURSE' || this.pv()?.editable ? { justification: this.just() } : {});
  }
  private send(body: Record<string, unknown>): void {
    this.busy.set(true); this.error.set('');
    this.api.post<{ status: ActionRef['status']; result: Record<string, unknown> }>(`/assistant/actions/${this.action().id}/confirm`, body).subscribe({
      next: (r) => {
        this.local.set({ status: 'CONFIRMED', result: r.result }); this.busy.set(false); this.changed.emit({ ...this.action(), status: 'CONFIRMED', result: r.result });
        if (this.action().kind === 'OPEN_VIEW' && typeof r.result['route'] === 'string') this.router.navigateByUrl(r.result['route']);
        const to = r.result['switchTo'] as Role | undefined;
        if (to) this.auth.switchRole(to).subscribe(() => this.router.navigate(['/', ROLE_PREFIX[to], 'assistant']));
      },
      error: (e) => {
        const p = toProblem(e), route = p.fieldErrors?.['route'];
        this.error.set(humanizeCode(p.code, p.detail)); this.busy.set(false);
        if (p.code === 'ACTION_STALE') this.local.set({ status: 'RESOLVED', result: { note: p.detail, route } });
        else this.local.set({ status: p.status === 409 ? 'FAILED' : 'PROPOSED', result: route ? { route } : undefined });
      },
    });
  }
  protected dismiss(): void {
    this.busy.set(true);
    this.api.post(`/assistant/actions/${this.action().id}/dismiss`).subscribe({
      next: () => { this.local.set({ status: 'DISMISSED' }); this.busy.set(false); this.changed.emit({ ...this.action(), status: 'DISMISSED' }); },
      error: (e) => { this.error.set(humanizeCode(toProblem(e).code, toProblem(e).detail)); this.busy.set(false); },
    });
  }
}
