import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { Tx } from '../core/tx.pipe';
import { label, tone } from '../core/status';
import { I18n } from '../core/i18n.service';
import { Act, idemKey } from '../core/act';
import { Api } from '../core/api';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Badge, Button, Panel, ToastService } from '../ui';

/* ---------------------------------------------------------------- My plan */
@Component({
  selector: 'app-my-plan',
  imports: [Tx, PageFrame, Panel, Grid, Button, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="My plan" subtitle="Assigned courses, recommendations, enrolments and requests in one place." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions><a ui-button routerLink="/employee/calendar">{{ 'Calendar' | tx }}</a></div>
      <ui-panel [flush]="true">
        <app-grid [cols]="cols" [rows]="rows()" caption="My plan" emptyText="Your plan is empty." emptyActionLabel="Browse the catalogue" [emptyActionLink]="'/employee/catalogue'" [actionsTpl]="act" [loading]="q.loading()" [page]="0" [size]="500" [total]="0" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r>
      @if (r['kind'] === 'RECOMMENDED') { <button ui-button size="sm" variant="soft" (click)="accept(r)">{{ 'Accept' | tx }}</button> }
      @else if (r['url']) { <a ui-button size="sm" variant="primary" [href]="r['url']" target="_blank" rel="noopener noreferrer">{{ 'Open course' | tx }}</a> }
      @else if (r['kind'] === 'REQUESTED') { <a ui-button size="sm" variant="ghost" [routerLink]="['/employee/requests', r['id']]">{{ 'Details' | tx }}</a> }
    </ng-template>
  `,
})
export class MyPlan {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly cols: GridCol[] = [
    { key: 'kind', label: 'Type', kind: 'badge' }, { key: 'title', label: 'Course' }, { key: 'status', label: 'Status' }, { key: 'date', label: 'Date', kind: 'date' },
  ];
  protected readonly q = new Query(() => this.api.get<{ items: Row[]; counts: Record<string, number> }>('/plan'));
  protected readonly rows = computed(() => this.q.data()?.items ?? []);
  protected accept(r: Row): void { this.acts.run(this.api.post('/recommendations/accept', { ids: [r['id']] }, idemKey()), 'Recommendation accepted', () => this.q.reload()); }
}

/* --------------------------------------------------------------- Calendar */
interface Ev { id: string; date: string; title: string; detail: string }
interface Cell { iso: string; day: number; inMonth: boolean; events: Ev[]; today: boolean }

@Component({
  selector: 'app-calendar',
  imports: [Tx, PageFrame, Panel, Button, DatePipe, Badge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Calendar" subtitle="Your deadlines and certification expiries." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions>
        <button ui-button (click)="download()">{{ 'Download .ics' | tx }}</button>
      </div>
      <ui-panel heading="Subscribe in your calendar app" subheading="A private link: anyone who has it can see your deadline titles, so share it with no one.">
        @if (sub.data(); as s) {
          @if (s['enabled']) {
            <div class="row link">
              <input class="url" readonly [value]="absolute(s['path'])" [attr.aria-label]="tx('Subscription link')" (focus)="$any($event.target).select()" />
              <button ui-button size="sm" (click)="copy(s['path'])">{{ 'Copy link' | tx }}</button>
              <button ui-button size="sm" (click)="rotate()">{{ 'Create a new link' | tx }}</button>
              <button ui-button size="sm" variant="danger" (click)="revoke()">{{ 'Turn off' | tx }}</button>
            </div>
          } @else { <button ui-button variant="primary" (click)="enable()">{{ 'Create subscription link' | tx }}</button> }
        }
      </ui-panel>
      <ui-panel>
        <div class="nav">
          <button ui-button size="sm" (click)="shift(-1)" [attr.aria-label]="tx('Previous month')">‹</button>
          <h2 class="mon" aria-live="polite">{{ monthLabel() }}</h2>
          <button ui-button size="sm" (click)="shift(1)" [attr.aria-label]="tx('Next month')">›</button>
          <button ui-button size="sm" variant="ghost" (click)="today()">{{ 'Today' | tx }}</button>
        </div>
        <div class="grid" role="grid" [attr.aria-label]="monthLabel()">
          <div role="row" class="hdr">@for (d of weekdays; track d) { <span role="columnheader">{{ tx(d) }}</span> }</div>
          @for (w of weeks(); track $index) {
            <div role="row" class="wk">
              @for (c of w; track c.iso) {
                <div role="gridcell" class="cell" [class.out]="!c.inMonth" [class.today]="c.today" [attr.aria-label]="c.iso + (c.events.length ? ', ' + c.events.length + ' ' + tx('deadlines') : '')">
                  <span class="dn">{{ c.day }}</span>
                  @for (e of c.events.slice(0, 2); track e.id) { <span class="ev" [title]="e.title">{{ e.title }}</span> }
                  @if (c.events.length > 2) { <span class="more">+{{ c.events.length - 2 }}</span> }
                </div>
              }
            </div>
          }
        </div>
      </ui-panel>
      <ui-panel [heading]="'Deadlines in ' + monthLabel()">
        <ul class="list">
          @for (e of monthEvents(); track e.id) { <li><time [attr.datetime]="e.date">{{ e.date | date: 'yyyy-MM-dd' }}</time> <span>{{ e.title }}</span>
            @if (statusOf(e.detail); as st) { <ui-badge [tone]="toneOf(st)">{{ labelOf(st) }}</ui-badge> } @else if (e.detail) { <span class="meta">{{ e.detail }}</span> }</li> }
          @empty { <li class="meta">{{ 'No deadlines this month.' | tx }}</li> }
        </ul>
      </ui-panel>
    </app-page>
  `,
  styles: `
    .link { flex-wrap: wrap; } .url { flex: 1 1 320px; min-width: 0; height: 36px; padding: 0 10px; border: 1px solid var(--line-strong); border-radius: 8px; background: var(--paper); color: var(--ink); font-family: var(--font-mono); font-size: 12.5px; }
    .nav { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; } .mon { margin: 0 8px; font-size: 18px; min-width: 150px; text-align: center; }
    .grid { display: flex; flex-direction: column; border: 1px solid var(--line); border-radius: 10px; overflow: hidden; }
    .hdr, .wk { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); } .hdr span { padding: 6px 8px; font-size: 12.5px; font-weight: 650; color: var(--ink-3); background: var(--surface-2); }
    .cell { min-height: 78px; padding: 4px 6px; border-top: 1px solid var(--line); border-left: 1px solid var(--line); display: flex; flex-direction: column; gap: 2px; overflow: hidden; }
    .cell:first-child { border-left: 0; } .cell.out { background: var(--surface-2); color: var(--ink-3); } .cell.today { box-shadow: inset 0 0 0 2px var(--brand); }
    .dn { font-size: 12.5px; font-weight: 650; } .ev { font-size: 11.5px; padding: 1px 5px; border-radius: 5px; background: var(--brand-softer); color: var(--brand-text); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .more { font-size: 11.5px; color: var(--ink-3); } .list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 8px; } .list li { display: flex; gap: 12px; align-items: baseline; flex-wrap: wrap; } .meta { color: var(--ink-3); }
  `,
})
export class CalendarPage {
  protected readonly tx = inject(I18n).tx;
  private readonly api = inject(Api); private readonly acts = inject(Act); private readonly toast = inject(ToastService);
  protected readonly weekdays = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
  /** "Status: AT_RISK" from the calendar feed is a status badge; any other detail is plain text. */
  protected statusOf(detail: string | null | undefined): string | null { const m = /^Status:\s*([A-Z_]+)$/.exec(detail ?? ''); return m ? m[1] : null; }
  protected toneOf = tone; protected labelOf = label;
  protected readonly q = new Query(() => this.api.get<Ev[]>('/calendar/events'));
  protected readonly sub = new Query(() => this.api.get<Row>('/calendar/subscription'));
  private readonly ref = signal(new Date());
  protected readonly month = signal(new Date(new Date().getFullYear(), new Date().getMonth(), 1));
  protected readonly monthLabel = computed(() => this.month().toLocaleDateString(undefined, { month: 'long', year: 'numeric' }));
  private static iso(d: Date): string { return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`; }
  protected readonly weeks = computed<Cell[][]>(() => {
    const first = this.month(), by = new Map<string, Ev[]>();
    for (const e of this.q.data() ?? []) by.set(e.date, [...(by.get(e.date) ?? []), e]);
    const start = new Date(first); start.setDate(1 - ((first.getDay() + 6) % 7));
    const todayIso = CalendarPage.iso(this.ref()), out: Cell[][] = [];
    for (let w = 0; w < 6; w++) {
      const row: Cell[] = [];
      for (let d = 0; d < 7; d++) {
        const dt = new Date(start); dt.setDate(start.getDate() + w * 7 + d);
        const iso = CalendarPage.iso(dt);
        row.push({ iso, day: dt.getDate(), inMonth: dt.getMonth() === first.getMonth(), events: by.get(iso) ?? [], today: iso === todayIso });
      }
      if (w >= 4 && row.every((c) => !c.inMonth)) break;
      out.push(row);
    }
    return out;
  });
  protected readonly monthEvents = computed(() => { const m = this.month(), p = `${m.getFullYear()}-${String(m.getMonth() + 1).padStart(2, '0')}`; return (this.q.data() ?? []).filter((e) => e.date.startsWith(p)); });
  protected shift(n: number): void { const m = this.month(); this.month.set(new Date(m.getFullYear(), m.getMonth() + n, 1)); }
  protected today(): void { const t = new Date(); this.month.set(new Date(t.getFullYear(), t.getMonth(), 1)); }
  protected absolute(path: unknown): string { return `${location.origin}${path}`; }
  protected download(): void { void this.api.download('/calendar.ics', 'learning-deadlines.ics'); }
  protected copy(path: unknown): void { void navigator.clipboard?.writeText(this.absolute(path)); this.toast.show({ title: this.tx('Link copied'), tone: 'success' }); }
  protected enable(): void { this.acts.run(this.api.post('/calendar/subscription'), 'Subscription link created', () => this.sub.reload()); }
  protected rotate(): void { this.acts.run(this.api.post('/calendar/subscription?rotate=true'), 'New link created. The old one no longer works.', () => this.sub.reload()); }
  protected revoke(): void { this.acts.run(this.api.delete('/calendar/subscription'), 'Subscription link turned off', () => this.sub.reload()); }
}
