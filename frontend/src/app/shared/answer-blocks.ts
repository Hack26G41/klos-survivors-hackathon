import { ChangeDetectionStrategy, Component, OnInit, inject, input, output, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Api, toProblem } from '../core/api';
import { Auth, ROLE_PREFIX, Role } from '../core/auth';
import { I18n } from '../core/i18n.service';
import { ActionRef, Block } from '../core/assistant';
import { label, tone } from '../core/status';
import { Tx } from '../core/tx.pipe';
import { humanizeCode } from '../core/validators';
import { Badge, Button, Icon } from '../ui';

/** Rich answer blocks (stat tiles, tables, date pills, chips). Every value comes from the same tool result the screen uses. */
@Component({
  selector: 'app-answer-blocks',
  imports: [Tx, RouterLink, Badge, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (b of blocks(); track $index) {
      @switch (b.type) {
        @case ('stats') {
          <ul class="tiles" [attr.aria-label]="'Key figures' | tx">
            @for (t of $any(b).tiles; track t.label) {
              <li class="tile"><span class="v">{{ t.value }}</span><span class="l">{{ t.label | tx }}</span></li>
            }
          </ul>
        }
        @case ('table') {
          <div class="tbl">
            <p class="cap"><strong>{{ $any(b).title | tx }}</strong>
              @if ($any(b).total > $any(b).rows.length) { <span class="muted"> · {{ 'Showing {n} of {total}' | tx: { n: $any(b).rows.length, total: $any(b).total } }}</span> }</p>
            <div class="scroll" tabindex="0" role="region" [attr.aria-label]="$any(b).title">
              <table>
                <thead><tr>@for (c of $any(b).columns; track c.key) { <th scope="col" [class.num]="numeric(c.kind)">{{ c.label | tx }}</th> }</tr></thead>
                <tbody>
                  @for (r of $any(b).rows; track $index) {
                    <tr>@for (c of $any(b).columns; track c.key) {
                      <td [class.num]="numeric(c.kind)">
                        @switch (c.kind) {
                          @case ('status') { <ui-badge [tone]="tone(r[c.key])">{{ label(r[c.key]) | tx }}</ui-badge> }
                          @case ('date') { @if (r[c.key]) { <span class="pill"><ui-icon name="calendar" [size]="12" />{{ r[c.key] }}</span> } @else { <span class="muted">—</span> } }
                          @case ('link') { @if (r[c.key]?.route) { <a class="cell" [routerLink]="path(r[c.key].route)" [queryParams]="query(r[c.key].route)">{{ r[c.key].text }}</a> } @else { {{ r[c.key]?.text ?? r[c.key] ?? '—' }} } }
                          @case ('url') { @if (isUrl(r[c.key])) { <a class="cell" [href]="r[c.key]" target="_blank" rel="noopener noreferrer">{{ 'Open course' | tx }} <ui-icon name="external" [size]="12" /></a> } @else { <span class="muted">{{ 'No link' | tx }}</span> } }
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
            @if ($any(b).link) { <a class="open" [routerLink]="path($any(b).link.route)" [queryParams]="query($any(b).link.route)">{{ $any(b).link.label | tx }} <ui-icon name="arrowRight" [size]="14" /></a> }
          </div>
        }
        @case ('pills') {
          <ul class="pills">
            @for (p of $any(b).items; track p.label) {
              <li class="pillbig"><ui-icon name="calendar" [size]="16" /><span class="d">{{ p.date }}</span><span>{{ p.label }}</span>
                @if (p.status) { <ui-badge [tone]="tone(p.status)">{{ label(p.status) | tx }}</ui-badge> }</li>
            }
          </ul>
        }
        @case ('chips') {
          <p class="cap"><strong>{{ $any(b).title | tx }}</strong></p>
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
  private readonly i18n = inject(I18n);
  protected readonly tone = tone;
  protected numeric(kind: string): boolean { return kind === 'number' || kind === 'eur' || kind === 'hours'; }
  protected isUrl(v: unknown): boolean { return typeof v === 'string' && /^https?:\/\//.test(v); }
  protected money(v: unknown): string { return v === null || v === undefined || v === '' ? '—' : new Intl.NumberFormat(this.i18n.lang(), { style: 'currency', currency: 'EUR', maximumFractionDigits: 0 }).format(Number(v)); }
  protected hours(v: unknown): string { return v === null || v === undefined || v === '' ? '—' : new Intl.NumberFormat(this.i18n.lang(), { maximumFractionDigits: 1 }).format(Number(v)) + ' h'; }
  protected readonly label = label;
  protected path(route: string): string { return route.split('?')[0]; }
  protected query(route: string): Record<string, string> { const q = route.split('?')[1]; return q ? Object.fromEntries(new URLSearchParams(q)) : {}; }
}

interface CourseOption { courseId: string; title: string; provider?: string; costEur: number; durationHours: number }
const WITH_OPTIONS = ['REQUEST_COURSE', 'REMIND_PEOPLE', 'OPEN_VIEW', 'CHOOSE_COURSE'];
const QUICK_REASONS = ['Needed for my current project', 'Required for my role', 'Part of my development plan'];
interface Preview { payload: Record<string, any>; lines?: { label: string; value: string }[]; button?: string; editable?: boolean; notes?: string[]; preview?: { count: number; willSkip: number; recipients: { name: string; overdue: number }[] } }

/** A proposed action. Nothing is written until Confirm; the server runs the same validation, permissions and audit as the normal screens. */
@Component({
  selector: 'app-action-card',
  imports: [Tx, RouterLink, Button, Icon, Badge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card" [attr.aria-label]="'Proposed action' | tx">
      <div class="head"><ui-icon name="zap" [size]="16" /><strong>{{ action().title }}</strong>
        <ui-badge [tone]="state() === 'CONFIRMED' ? 'success' : state() === 'FAILED' ? 'danger' : 'neutral'">{{ stateLabel() | tx }}</ui-badge></div>
      @if (state() === 'PROPOSED') {
        <p class="muted">{{ 'I will not change anything until you confirm.' | tx }}</p>
        @if (pv(); as p) {
          @if (action().kind === 'REQUEST_COURSE') {
            <dl class="kv"><dt>{{ 'Course' | tx }}</dt><dd>{{ p.payload['title'] }}</dd><dt>{{ 'Cost (€)' | tx }}</dt><dd>{{ p.payload['costEur'] }}</dd><dt>{{ 'Duration (hours)' | tx }}</dt><dd>{{ p.payload['durationHours'] }}</dd></dl>
            <label class="lbl" [for]="'j' + action().id">{{ 'Justification' | tx }}</label>
            <textarea [id]="'j' + action().id" class="ta" rows="2" maxlength="1000" [value]="just()" (input)="just.set($any($event.target).value)"></textarea>
          }
          @if (action().kind === 'CHOOSE_COURSE') {
            <fieldset class="choices">
              <legend class="lbl">{{ 'Which course do you want?' | tx }}</legend>
              @for (o of options(); track o.courseId) {
                <label class="choice" [class.on]="chosen() === o.courseId">
                  <input type="radio" [name]="'c' + action().id" [value]="o.courseId" [checked]="chosen() === o.courseId" (change)="chosen.set(o.courseId)" />
                  <span class="ct">{{ o.title }}</span>
                  <span class="cm">{{ o.provider }} · {{ +o.costEur > 0 ? (o.costEur + ' €') : ('Free' | tx) }} · {{ '{n} h' | tx: { n: +o.durationHours } }}</span>
                </label>
              }
            </fieldset>
            <label class="lbl" [for]="'j' + action().id">{{ 'Justification (optional)' | tx }}</label>
            <textarea [id]="'j' + action().id" class="ta" rows="2" maxlength="1000" [value]="just()" (input)="just.set($any($event.target).value)"></textarea>
          }
          @if (p.lines?.length) {
            <dl class="kv">@for (l of p.lines; track l.label) { <dt>{{ l.label | tx }}</dt><dd>{{ l.value }}</dd> }</dl>
          }
          @if (p.editable) {
            <label class="lbl" [for]="'j' + action().id">{{ 'Justification (optional)' | tx }}</label>
            <textarea [id]="'j' + action().id" class="ta" rows="2" maxlength="1000" [value]="just()" (input)="just.set($any($event.target).value)"></textarea>
          }
          @if (p.editable || action().kind === 'REQUEST_COURSE' || action().kind === 'CHOOSE_COURSE') {
            <div class="quick" role="group" [attr.aria-label]="'Quick justifications' | tx">@for (r of reasons; track r) { <button ui-button size="sm" variant="ghost" type="button" (click)="just.set(i18n.tx(r))">{{ r | tx }}</button> }</div>
          }
          @if (p.preview; as r) {
            <p><strong>{{ '{n} people will be reminded' | tx: { n: r.count - r.willSkip } }}</strong>
              @if (r.willSkip) { · {{ '{n} will be skipped (already reminded).' | tx: { n: r.willSkip } }} }</p>
            <ul class="names">@for (x of r.recipients.slice(0, 8); track $index) { <li>{{ x.name }} <span class="muted">({{ x.overdue }})</span></li> }</ul>
          }
          @for (n of p.notes ?? []; track n) { <p class="muted">{{ n | tx }}</p> }
        }
        @if (action().kind === 'CHOOSE_COURSE' && !chosen() && pv()) { <p class="muted">{{ 'Pick a course to enable Submit.' | tx }}</p> }
        @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
        <div class="row">
          @if (!pv() && action().kind !== 'OPEN_VIEW' && action().kind !== 'CHOOSE_COURSE') { <button ui-button size="sm" variant="soft" type="button" [disabled]="busy()" (click)="load()">{{ 'Preview' | tx }}</button> }
          <button ui-button size="sm" variant="primary" type="button" [disabled]="busy() || (!pv() && action().kind !== 'OPEN_VIEW') || (action().kind === 'CHOOSE_COURSE' && !chosen())" (click)="confirm()">{{ (pv()?.button ?? confirmLabel()) | tx }}</button>
          <button ui-button size="sm" variant="ghost" type="button" [disabled]="busy()" (click)="dismiss()">{{ 'Dismiss' | tx }}</button>
        </div>
      } @else if (state() === 'CONFIRMED') {
        <p>@if (result()['requestIds']) { {{ 'Submitted: {ids}.' | tx: { ids: result()['requestIds'].join(', ') } }} }
          @else if (action().kind === 'WITHDRAW_REQUEST') { {{ 'Request {id} was withdrawn.' | tx: { id: result()['requestId'] } }} }
          @else if (action().kind === 'APPROVE_REQUEST') { {{ 'Request {id} was approved.' | tx: { id: result()['requestId'] } }} }
          @else if (action().kind === 'REJECT_REQUEST') { {{ 'Request {id} was rejected.' | tx: { id: result()['requestId'] } }} }
          @else if (result()['approved'] !== undefined) { {{ '{n} approved, {failed} not approved.' | tx: { n: result()['approved'], failed: result()['failed'] } }} }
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
      } @else if (state() === 'FAILED') { <p class="err">{{ error() || ('This action could not be completed.' | tx) }}</p>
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
  protected options = (): CourseOption[] => (this.pv()?.payload['options'] ?? []) as CourseOption[];
  protected confirmLabel = () => (this.action().kind === 'OPEN_VIEW' ? 'Open' : this.action().kind === 'CHOOSE_COURSE' ? 'Submit request' : 'Confirm');

  /** A course choice is only useful with its options on screen, so they load straight away instead of behind Preview. */
  ngOnInit(): void { if ((this.action().kind === 'CHOOSE_COURSE' || !WITH_OPTIONS.includes(this.action().kind)) && this.action().status === 'PROPOSED') this.load(); }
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
    this.busy.set(true); this.error.set('');
    const kind = this.action().kind;
    const body = kind === 'CHOOSE_COURSE' ? { courseId: this.chosen(), justification: this.just() } : kind === 'REQUEST_COURSE' || this.pv()?.editable ? { justification: this.just() } : {};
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
