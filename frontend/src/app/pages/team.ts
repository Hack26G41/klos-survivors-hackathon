import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { Tx } from '../core/tx.pipe';
import { I18n } from '../core/i18n.service';
import { Act, idemKey } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Auth, ROLE_PREFIX } from '../core/auth';
import { Query } from '../core/query';
import { UrlState } from '../core/url-state';
import { label, tone } from '../core/status';
import { todayIso } from '../core/validators';
import { PageFrame } from '../shared/page';
import { BulkDialog } from '../shared/bulk-dialog';
import { Grid, GridCol, Row } from '../shared/grid';
import { Badge, Button, Input, Modal, Panel, Select } from '../ui';

const LETTER: Record<string, string> = { COMPLIANT: '✓', AT_RISK: '!', NON_COMPLIANT: '✕', UNRESOLVED: '?' };
const STATUS_OPTIONS = [{ value: '', label: 'Any status' }, { value: 'NON_COMPLIANT', label: 'Non compliant' }, { value: 'AT_RISK', label: 'At risk' }, { value: 'UNRESOLVED', label: 'Unresolved' }, { value: 'COMPLIANT', label: 'Compliant' }];

/* ---------------------------------------------------------------- Heatmap */
@Component({
  selector: 'app-heatmap',
  imports: [Tx, PageFrame, Panel, Grid, Button, Input, Select, Modal, Badge, BulkDialog, RouterLink, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Team heatmap" subtitle="Each person against the most common obligations. Colour, symbol and text all show the status." [loading]="hm.loading()" [error]="hm.error()" [hasData]="hm.data() !== null" [retryable]="true" (retry)="hm.reload()">
      <div actions>
        <button ui-button variant="primary" (click)="openBulkRemind()">{{ 'Remind all overdue…' | tx }}</button>
        <button ui-button (click)="logOpen.set(true)">{{ 'Reminder log' | tx }}</button>
      </div>
      <ui-panel heading="At risk this month" subheading="Open obligations that are at risk or overdue with a deadline on or before the end of the reference month." [flush]="true">
        <app-grid [cols]="riskCols" [rows]="risk.data()?.items ?? []" caption="At risk this month" emptyText="Nothing at risk this month." [loading]="risk.loading()" [actionsTpl]="riskAct" [page]="0" [size]="5" [total]="risk.data()?.total ?? 0" [tools]="false" />
        @if ((risk.data()?.total ?? 0) > 5) { <p class="more">{{ 'Showing the 5 most urgent of {n}.' | tx: { n: risk.data()?.total ?? 0 } }}</p> }
      </ui-panel>
      <ui-panel heading="Filters">
        <div class="row up">
          <ui-input label="Search people" type="search" icon="search" [(value)]="q" />
          <ui-select label="Team" [options]="teamOptions()" [(value)]="team" />
          @if (auth.role() === 'TRAINING') { <ui-select label="Business unit" [options]="buOptions()" [(value)]="bu" /> }
          <ui-select label="Status" [options]="statusOptions" [(value)]="status" />
          <button ui-button variant="ghost" (click)="u.clear([])" [disabled]="!u.filtered(['page', 'size'])">{{ 'Clear filters' | tx }}</button>
        </div>
        <div class="row up saved">
          <ui-select label="Saved filters" [options]="savedOptions()" [value]="''" (valueChange)="applySaved($event)" />
          <ui-input label="Save current filters as" [(value)]="saveName" [error]="saveError()" />
          <button ui-button (click)="saveFilter()" [disabled]="!saveName().trim()">{{ 'Save' | tx }}</button>
          @if (saved.data()?.length) { <button ui-button variant="ghost" (click)="delOpen.set(true)">{{ 'Manage saved filters' | tx }}</button> }
        </div>
      </ui-panel>
      <ui-panel>
        <div class="legend" aria-label="Legend">
          @for (s of legend; track s) { <span class="lg"><span class="sw" [class]="'st-' + s">{{ sym(s) }}</span> {{ lab(s) }}</span> }
          <span class="lg"><span class="sw st-NONE">–</span> {{ 'Not applicable' | tx }}</span>
        </div>
        <div class="selbar" role="group" [attr.aria-label]="'Row selection'">
          <span class="tabular" aria-live="polite">{{ '{n} selected' | tx: { n: selected().length } }}</span>
          <button ui-button size="sm" [disabled]="selected().length === 0" (click)="bulk.set('MANDATORY'); bulkOpen.set(true)">{{ 'Assign course…' | tx }}</button>
          <button ui-button size="sm" [disabled]="selected().length === 0" (click)="bulk.set('RECOMMENDED'); bulkOpen.set(true)">{{ 'Recommend course…' | tx }}</button>
          <button ui-button size="sm" variant="ghost" [disabled]="selected().length === 0" (click)="selected.set([])">{{ 'Clear selection' | tx }}</button>
        </div>
        @if (hm.data(); as d) {
          <div class="scroll" tabindex="0" role="region" [attr.aria-label]="'Heatmap table, scrolls sideways'">
            <table class="heat">
              <caption class="visually-hidden">{{ 'People by obligation' | tx }}</caption>
              <thead>
                <tr>
                  <th scope="col" class="sel"><span class="visually-hidden">{{ 'Select' | tx }}</span></th>
                  <th scope="col" class="who">{{ 'Person' | tx }}</th>
                  @for (c of $any(d['columns']); track c.key) { <th scope="col" class="oc"><span class="oc-t" [title]="c.title">{{ c.title }}</span></th> }
                  <th scope="col"><span class="visually-hidden">{{ 'Actions' | tx }}</span></th>
                </tr>
              </thead>
              <tbody>
                @for (r of $any(d['items']); track r.employeeId) {
                  <tr>
                    <td class="sel"><input type="checkbox" class="rowsel" [checked]="selected().includes(r.employeeId)" [attr.aria-label]="('Select row' | tx) + ' ' + r.name" (change)="toggle(r.employeeId, $any($event.target).checked)" /></td>
                    <th scope="row" class="who"><a [routerLink]="[detail(), r.employeeId]">{{ r.name }}</a><small>{{ r.team }}</small></th>
                    @for (c of $any(d['columns']); track c.key) {
                      @let st = r.cells[c.key];
                      <td class="c"><span class="sw" [class]="'st-' + (st ?? 'NONE')" [title]="st ? lab(st) : ('Not applicable' | tx)"><span aria-hidden="true">{{ st ? sym(st) : '–' }}</span><span class="visually-hidden">{{ st ? lab(st) : ('Not applicable' | tx) }}</span></span></td>
                    }
                    <td><button ui-button size="sm" variant="ghost" [disabled]="!r.worst || r.worst === 'COMPLIANT'" (click)="nudge(r)">{{ 'Nudge' | tx }}</button></td>
                  </tr>
                } @empty { <tr><td [attr.colspan]="$any(d['columns']).length + 3" class="none">{{ 'No people match these filters.' | tx }}</td></tr> }
              </tbody>
            </table>
          </div>
          <div class="pager">
            <span class="tabular" aria-live="polite">{{ '{from}–{to} of {total}' | tx: { from: from(), to: to(), total: +$any(d['total']) } }}</span>
            <button ui-button size="sm" [disabled]="page() === 0" (click)="page.set(page() - 1)">{{ 'Previous' | tx }}</button>
            <button ui-button size="sm" [disabled]="to() >= +$any(d['total'])" (click)="page.set(page() + 1)">{{ 'Next' | tx }}</button>
          </div>
        }
      </ui-panel>
    </app-page>
    <ng-template #riskAct let-r><button ui-button size="sm" variant="ghost" (click)="nudge({ employeeId: r['employeeId'], name: r['employeeName'] })">{{ 'Nudge' | tx }}</button></ng-template>

    <app-bulk-dialog [(open)]="bulkOpen" [mode]="bulk()" [employeeIds]="selected()" (done)="selected.set([]); hm.reload(); risk.reload()" />

    <ui-modal [(open)]="remindOpen" heading="Remind everyone overdue" description="Preview of who will receive the message. People already reminded inside the reminder interval are skipped; overdue reminders ignore e-mail opt-out." width="720px">
      @if (preview(); as p) {
        <p>{{ '{n} people have overdue obligations.' | tx: { n: $any(p['count']) } }} @if (+$any(p['willSkip']) > 0) { {{ '{n} will be skipped (already reminded).' | tx: { n: $any(p['willSkip']) } }} }</p>
        <app-grid [cols]="remCols" [rows]="$any(p['recipients'])" caption="Recipients" [tools]="false" [page]="0" [size]="500" [total]="0" />
      }
      <div footer>
        <button ui-button variant="ghost" (click)="remindOpen.set(false)">{{ 'Cancel' | tx }}</button>
        <button ui-button variant="primary" [disabled]="!(+$any(preview()?.['count'] ?? 0))" [loading]="busy()" (click)="sendBulk()">{{ 'Send reminders' | tx }}</button>
      </div>
    </ui-modal>

    <ui-modal [(open)]="logOpen" heading="Reminder log" description="Every reminder attempt, per channel." width="860px">
      <app-grid [cols]="logCols" [rows]="log.data()?.items ?? []" caption="Reminder log" [loading]="log.loading()" emptyText="No reminders sent yet." [page]="0" [size]="100" [total]="0" />
    </ui-modal>

    <ui-modal [(open)]="delOpen" heading="Saved filters">
      <ul class="sf">@for (f of saved.data() ?? []; track f['id']) { <li><span>{{ f['name'] }}</span><button ui-button size="sm" variant="danger" (click)="removeSaved(f['id'])">{{ 'Delete' | tx }}</button></li> }</ul>
    </ui-modal>
  `,
  styles: `
    .up { align-items: flex-end; flex-wrap: wrap; } .saved { margin-top: 10px; } .more { padding: 8px 16px; color: var(--ink-3); font-size: 13px; margin: 0; }
    .legend { display: flex; gap: 16px; flex-wrap: wrap; margin-bottom: 8px; font-size: 13px; } .lg { display: inline-flex; align-items: center; gap: 6px; }
    .selbar { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; font-size: 14px; }
    .scroll { overflow: auto; border: 1px solid var(--line); border-radius: 10px; max-height: 70vh; } .scroll:focus-visible { outline: none; box-shadow: var(--focus-ring); }
    .heat { border-collapse: separate; border-spacing: 0; font-size: 13.5px; min-width: 100%; } .heat th, .heat td { padding: 4px 6px; border-bottom: 1px solid var(--line); background: var(--paper); }
    .heat thead th { position: sticky; top: 0; z-index: 2; background: var(--surface-2); vertical-align: bottom; } .who { position: sticky; left: 36px; z-index: 1; text-align: left; min-width: 180px; background: var(--paper); } .heat thead .who { z-index: 3; background: var(--surface-2); }
    .sel { position: sticky; left: 0; z-index: 1; width: 36px; background: var(--paper); } .heat thead .sel { z-index: 3; background: var(--surface-2); }
    .who a { display: block; font-weight: 600; color: var(--brand-text); } .who small { color: var(--ink-3); font-weight: 400; }
    .oc { min-width: 64px; max-width: 110px; } .oc-t { display: block; font-size: 12px; font-weight: 600; max-height: 6.5em; overflow: hidden; }
    .c { text-align: center; } .sw { display: inline-grid; place-items: center; width: 26px; height: 26px; border-radius: 6px; font-weight: 700; font-size: 13px; border: 1px solid transparent; }
    .st-COMPLIANT { background: var(--success-soft, #d9f3e8); color: var(--success); border-color: var(--success); } .st-AT_RISK { background: var(--warning-soft, #fff1cf); color: var(--warning); border-color: var(--warning); }
    .st-NON_COMPLIANT { background: var(--danger-soft, #fde0e3); color: var(--danger); border-color: var(--danger); } .st-UNRESOLVED { background: var(--surface-2); color: var(--ink-2); border-color: var(--line-strong); } .st-NONE { color: var(--ink-3); }
    .rowsel { width: 18px; height: 18px; accent-color: var(--brand); } .none { text-align: center; color: var(--ink-3); padding: 20px; }
    .pager { display: flex; justify-content: flex-end; align-items: center; gap: 8px; padding-top: 10px; color: var(--ink-3); font-size: 13.5px; } .sf { list-style: none; padding: 0; display: flex; flex-direction: column; gap: 8px; } .sf li { display: flex; justify-content: space-between; align-items: center; }
  `,
})
export class Heatmap {
  protected readonly tx = inject(I18n).tx;
  protected readonly auth = inject(Auth);
  private readonly api = inject(Api); private readonly acts = inject(Act); private readonly router = inject(Router);
  protected readonly u = new UrlState({ q: '', team: '', bu: '', status: '', page: 0 }, { pageKey: 'page', textKeys: ['q'] });
  protected readonly q = this.u.v.q; protected readonly team = this.u.v.team; protected readonly bu = this.u.v.bu; protected readonly status = this.u.v.status; protected readonly page = this.u.v.page;
  protected readonly statusOptions = STATUS_OPTIONS.map((o) => ({ ...o, label: this.tx(o.label) }));
  protected readonly legend = ['COMPLIANT', 'AT_RISK', 'NON_COMPLIANT', 'UNRESOLVED'];
  protected readonly size = 20;
  protected readonly hm = new Query(() => this.api.get<Row>('/team/heatmap', { q: this.q(), team: this.team(), bu: this.bu(), status: this.status(), page: this.page(), size: this.size }));
  protected readonly risk = new Query(() => this.api.get<PageOf<Row>>('/team/at-risk', { size: 5 }));
  protected readonly saved = new Query(() => this.api.get<Row[]>('/saved-filters', { page: this.pageKey() }));
  protected readonly teamOptions = computed(() => [{ value: '', label: this.tx('All teams') }, ...(((this.hm.data()?.['teams'] as string[]) ?? []).map((t) => ({ value: t, label: t })))]);
  protected readonly buOptions = computed(() => [{ value: '', label: this.tx('All business units') }, ...(((this.hm.data()?.['businessUnits'] as string[]) ?? []).map((t) => ({ value: t, label: t })))]);
  protected readonly savedOptions = computed(() => [{ value: '', label: this.tx('Choose…') }, ...((this.saved.data() ?? []).map((f) => ({ value: String(f['query']) + '\u0000' + String(f['id']), label: String(f['name']) })))]);
  protected readonly from = computed(() => (+(this.hm.data()?.['total'] as number) === 0 ? 0 : this.page() * this.size + 1));
  protected readonly to = computed(() => Math.min(+(this.hm.data()?.['total'] as number) || 0, (this.page() + 1) * this.size));
  protected readonly selected = signal<string[]>([]);
  protected readonly bulkOpen = signal(false); protected readonly bulk = signal<'MANDATORY' | 'RECOMMENDED'>('MANDATORY');
  protected readonly remindOpen = signal(false); protected readonly logOpen = signal(false); protected readonly delOpen = signal(false);
  protected readonly preview = signal<Row | null>(null); protected readonly busy = signal(false);
  protected readonly saveName = signal(''); protected readonly saveError = signal('');
  protected readonly riskCols: GridCol[] = [{ key: 'employeeName', label: 'Employee' }, { key: 'title', label: 'Obligation' }, { key: 'deadline', label: 'Deadline', kind: 'date' }, { key: 'compliance', label: 'Status', kind: 'badge' }, { key: 'daysLeft', label: 'Days left', kind: 'num', align: 'end' }];
  protected readonly remCols: GridCol[] = [{ key: 'name', label: 'Person' }, { key: 'team', label: 'Team' }, { key: 'overdue', label: 'Overdue', kind: 'num', align: 'end' }, { key: 'optedOut', label: 'E-mail opt-out', kind: 'bool' }, { key: 'alreadyToday', label: 'Skipped', kind: 'bool' }];
  protected readonly logCols: GridCol[] = [{ key: 'sentAt', label: 'Sent', kind: 'datetime' }, { key: 'sender', label: 'By' }, { key: 'recipient', label: 'To' }, { key: 'kind', label: 'Kind', kind: 'badge' }, { key: 'channel', label: 'Channel' }, { key: 'status', label: 'Result', kind: 'badge' }];
  protected readonly log = new Query(() => (this.logOpen() ? this.api.get<PageOf<Row>>('/notifications/reminders/log', { size: 100 }) : this.api.get<PageOf<Row>>('/notifications/reminders/log', { size: 1 })));
  protected pageKey(): string { return `${ROLE_PREFIX[this.auth.role() ?? 'MANAGER']}/heatmap`; }
  protected detail(): string { return this.auth.role() === 'TRAINING' ? '/training/employees' : '/manager/reports'; }
  protected sym(s: string): string { return LETTER[s] ?? '?'; }
  protected lab(s: string): string { return this.tx(label(s)); }
  protected toggle(id: string, on: boolean): void { this.selected.update((c) => (on ? [...new Set([...c, id])] : c.filter((x) => x !== id))); }

  protected nudge(r: { employeeId: unknown; name: unknown }): void {
    this.acts.run(this.api.post<{ sent: boolean; duplicate?: boolean }>('/notifications/nudge', { employeeId: r.employeeId }), `Nudge sent to ${r.name}`, undefined);
  }
  protected openBulkRemind(): void {
    this.preview.set(null); this.remindOpen.set(true);
    this.api.post<Row>('/notifications/reminders/bulk', { mode: 'PREVIEW' }).subscribe({ next: (p) => this.preview.set(p), error: () => this.remindOpen.set(false) });
  }
  protected sendBulk(): void {
    this.busy.set(true);
    this.acts.run(this.api.post<Row>('/notifications/reminders/bulk', { mode: 'SEND' }), 'Reminders sent', (r) => { this.busy.set(false); this.remindOpen.set(false); this.log.reload(); void r; }, () => this.busy.set(false));
  }
  protected saveFilter(): void {
    const query = new URLSearchParams(Object.entries({ q: this.q(), team: this.team(), bu: this.bu(), status: this.status() }).filter(([, v]) => v) as [string, string][]).toString();
    this.saveError.set('');
    this.acts.run(this.api.post('/saved-filters', { page: this.pageKey(), name: this.saveName().trim(), query }), 'Filter saved', () => { this.saveName.set(''); this.saved.reload(); }, (_m, p) => this.saveError.set(p.fieldErrors?.['name'] ? 'Give the filter a name of up to 60 characters.' : ''));
  }
  protected applySaved(v: string): void {
    if (!v) return;
    const [query] = v.split('\u0000'); const p = new URLSearchParams(query);
    void this.router.navigate([], { queryParams: { q: p.get('q'), team: p.get('team'), bu: p.get('bu'), status: p.get('status'), page: null } });
  }
  protected removeSaved(id: unknown): void { this.acts.run(this.api.delete(`/saved-filters/${id}`), 'Filter deleted', () => this.saved.reload()); }
}
void [tone, idemKey, todayIso, Badge];

/* ------------------------------------------------------------ Delegations */
@Component({
  selector: 'app-delegations',
  imports: [Tx, PageFrame, Panel, Grid, Button, Input, Select],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Delegate approvals" subtitle="While you are away, another manager can decide your team's requests. Every delegated decision names you and is audited." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <ui-panel heading="New delegation" subheading="Dates are calendar dates; the delegate must hold the Manager role.">
        <form class="row up" novalidate (submit)="$event.preventDefault(); create()">
          <div>
            <ui-select label="Delegate" [options]="options()" [(value)]="delegate" />
            @if (shown()['delegateId']) { <p class="err" role="alert">{{ shown()['delegateId'] }}</p> }
          </div>
          <ui-input label="From" type="date" [min]="today" [(value)]="from" [error]="shown()['from'] ?? ''" />
          <ui-input label="To" type="date" [min]="from() || today" [(value)]="to" [error]="shown()['to'] ?? ''" />
          <button ui-button variant="primary" type="submit" [loading]="busy()">{{ 'Delegate' | tx }}</button>
        </form>
      </ui-panel>
      <ui-panel heading="My delegations" [flush]="true">
        <app-grid [cols]="cols" [rows]="q.data() ?? []" caption="Delegations" emptyText="No delegations." [actionsTpl]="act" [page]="0" [size]="100" [total]="0" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r>@if (r['direction'] === 'GIVEN' && !r['revoked'] && r['status'] !== 'EXPIRED') { <button ui-button size="sm" variant="danger" (click)="revoke(r)">{{ 'Revoke' | tx }}</button> }</ng-template>
  `,
  styles: `.up { align-items: flex-end; flex-wrap: wrap; } .err { color: var(--danger); font-size: 12.5px; margin: 4px 0 0; }`,
})
export class Delegations {
  private readonly api = inject(Api); private readonly acts = inject(Act); private readonly i18n = inject(I18n);
  protected readonly today = todayIso();
  protected readonly q = new Query(() => this.api.get<Row[]>('/delegations'));
  private readonly cand = new Query(() => this.api.get<{ id: string; name: string; team: string }[]>('/delegations/candidates'));
  protected readonly options = computed(() => [{ value: '', label: this.i18n.tx('Choose a manager…') }, ...(this.cand.data() ?? []).map((c) => ({ value: c.id, label: `${c.name} (${c.team})` }))]);
  protected readonly delegate = signal(''); protected readonly from = signal(todayIso()); protected readonly to = signal('');
  protected readonly busy = signal(false); protected readonly tried = signal(false); protected readonly fe = signal<Record<string, string>>({});
  protected readonly cols: GridCol[] = [{ key: 'direction', label: 'Direction', kind: 'badge' }, { key: 'delegator', label: 'From' }, { key: 'delegate', label: 'Delegate' }, { key: 'from', label: 'Start', kind: 'date' }, { key: 'to', label: 'End', kind: 'date' }, { key: 'status', label: 'Status', kind: 'badge' }];
  protected readonly shown = computed(() => {
    const e: Record<string, string> = {};
    if (this.tried()) {
      if (!this.delegate()) e['delegateId'] = this.i18n.tx('Choose who will approve for you.');
      if (!this.from()) e['from'] = this.i18n.tx('Choose a start date.');
      else if (this.from() < this.today) e['from'] = this.i18n.tx('The start date cannot be in the past.');
      if (!this.to()) e['to'] = this.i18n.tx('Choose an end date.');
      else if (this.from() && this.to() < this.from()) e['to'] = this.i18n.tx('The end date must not be before the start date.');
    }
    return { ...e, ...this.fe() };
  });
  protected create(): void {
    this.tried.set(true); this.fe.set({});
    if (Object.keys(this.shown()).length) return;
    this.busy.set(true);
    this.acts.run(this.api.post('/delegations', { delegateId: this.delegate(), from: this.from(), to: this.to() }), 'Delegation created', () => { this.busy.set(false); this.tried.set(false); this.delegate.set(''); this.to.set(''); this.q.reload(); },
      (_m, p) => { this.busy.set(false); const f = p.fieldErrors ?? {}; this.fe.set({ ...(f['to'] === 'too_long' ? { to: this.i18n.tx('A delegation can last at most 90 days.') } : {}), ...(f['delegateId'] ? { delegateId: this.i18n.tx('The delegate must hold the Manager role.') } : {}) }); });
  }
  protected revoke(r: Row): void { this.acts.run(this.api.delete(`/delegations/${r['id']}`), 'Delegation revoked', () => this.q.reload()); }
}
