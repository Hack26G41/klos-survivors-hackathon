import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { Tx } from '../core/tx.pipe';
import { I18n } from '../core/i18n.service';
import { Act } from '../core/act';
import { Api } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { Badge, Button, Input, Modal, Panel, Select } from '../ui';

interface Point { date: string; employees: number; compliant: number; atRisk: number; nonCompliant: number; compliantPct: number | null }
const SERIES: { key: 'compliant' | 'atRisk' | 'nonCompliant'; label: string; color: string; dash: string }[] = [
  { key: 'compliant', label: 'Compliant', color: 'var(--success)', dash: '' },
  { key: 'atRisk', label: 'At risk', color: 'var(--warning)', dash: '6 4' },
  { key: 'nonCompliant', label: 'Non compliant', color: 'var(--danger)', dash: '2 3' },
];

/* ------------------------------------------------------------------ Trends */
@Component({
  selector: 'app-trends',
  imports: [Tx, PageFrame, Panel, Grid, Button, Select],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Compliance trend" subtitle="Share of people by status at each snapshot date." [loading]="t.loading()" [error]="t.error()" [hasData]="t.data() !== null" [retryable]="true" (retry)="t.reload()">
      @if (auth.role() === 'TRAINING') {
        <div actions><button ui-button [loading]="busy()" (click)="snapshot()">{{ 'Take a snapshot now' | tx }}</button></div>
        <ui-panel heading="Scope">
          <div class="row up">
            <ui-select label="Level" [options]="levels" [(value)]="level" />
            @if (level() !== 'COMPANY') { <ui-select [label]="level() === 'BU' ? 'Business unit' : 'Team'" [options]="valueOptions()" [(value)]="value" /> }
          </div>
        </ui-panel>
      }
      <ui-panel [heading]="title()">
        @if (pts().length < 2) { <p class="meta">{{ 'Not enough snapshots yet to draw a trend. One is stored every day.' | tx }}</p> }
        @else {
          <svg viewBox="0 0 680 290" class="chart" role="img" [attr.aria-label]="summary()">
            <title>{{ title() }}</title>
            @for (g of ticks; track g) { <line [attr.x1]="40" [attr.x2]="670" [attr.y1]="y(g)" [attr.y2]="y(g)" stroke="var(--line)" /><text [attr.x]="34" [attr.y]="y(g) + 4" text-anchor="end" class="ax">{{ g }}%</text> }
            @for (s of series; track s.key) {
              <polyline fill="none" [attr.stroke]="s.color" stroke-width="2.5" [attr.stroke-dasharray]="s.dash" [attr.points]="line(s.key)" />
              @for (p of pts(); track p.date) { <circle [attr.cx]="x($index)" [attr.cy]="y(pct(p, s.key))" r="3.5" [attr.fill]="s.color" /> }
            }
            @for (i of xTicks(); track i) { <text [attr.x]="x(i)" y="282" text-anchor="middle" class="ax">{{ pts()[i].date.slice(0, 7) }}</text> }
          </svg>
          <ul class="legend">@for (s of series; track s.key) { <li><svg width="30" height="10" aria-hidden="true"><line x1="0" x2="30" y1="5" y2="5" [attr.stroke]="s.color" stroke-width="2.5" [attr.stroke-dasharray]="s.dash" /></svg> {{ s.label | tx }}</li> }</ul>
        }
      </ui-panel>
      <ui-panel heading="Data" [flush]="true">
        <app-grid [cols]="cols" [rows]="rows()" caption="Compliance snapshots" emptyText="No snapshots yet." [page]="0" [size]="500" [total]="0" />
      </ui-panel>
    </app-page>
  `,
  styles: `.up { align-items: flex-end; flex-wrap: wrap; } .chart { width: 100%; height: auto; max-height: 340px; } .ax { font-size: 11px; fill: var(--ink-3); } .meta { color: var(--ink-3); }
    .legend { display: flex; gap: 20px; list-style: none; padding: 0; margin: 6px 0 0; flex-wrap: wrap; font-size: 13.5px; } .legend li { display: inline-flex; align-items: center; gap: 8px; }`,
})
export class Trends {
  protected readonly auth = inject(Auth); private readonly api = inject(Api); private readonly acts = inject(Act); private readonly i18n = inject(I18n);
  protected readonly series = SERIES; protected readonly ticks = [0, 25, 50, 75, 100];
  protected readonly levels = [{ value: 'COMPANY', label: 'Whole company' }, { value: 'BU', label: 'Business unit' }, { value: 'TEAM', label: 'Team' }];
  protected readonly level = signal('COMPANY'); protected readonly value = signal(''); protected readonly busy = signal(false);
  private readonly scopes = new Query(() => this.api.get<{ scopes: { type: string; value: string; label: string }[] }>('/trends/scopes'));
  protected readonly valueOptions = computed(() => (this.scopes.data()?.scopes ?? []).filter((s) => s.type === this.level()).map((s) => ({ value: s.value, label: s.label })));
  protected readonly t = new Query(() => {
    if (this.auth.role() !== 'TRAINING') return this.api.get<{ scope: string; value: string; points: Point[] }>('/trends');
    return this.api.get<{ scope: string; value: string; points: Point[] }>('/trends', { scope: this.level(), value: this.level() === 'COMPANY' ? 'ALL' : (this.value() || '__none__') });
  });
  constructor() { effect(() => { const o = this.valueOptions(); untracked(() => { if (this.level() !== 'COMPANY' && !o.some((x) => x.value === this.value())) this.value.set(o[0]?.value ?? ''); }); }); }
  protected readonly pts = computed(() => this.t.data()?.points ?? []);
  protected readonly title = computed(() => (this.auth.role() === 'TRAINING' ? (this.level() === 'COMPANY' ? this.i18n.tx('Whole company') : this.value()) : this.i18n.tx('My team')));
  protected pct(p: Point, k: 'compliant' | 'atRisk' | 'nonCompliant'): number { return p.employees ? Math.round((1000 * p[k]) / p.employees) / 10 : 0; }
  protected x(i: number): number { const n = this.pts().length; return n <= 1 ? 355 : 40 + (630 * i) / (n - 1); }
  protected y(v: number): number { return 260 - (v / 100) * 240; }
  protected line(k: 'compliant' | 'atRisk' | 'nonCompliant'): string { return this.pts().map((p, i) => `${this.x(i)},${this.y(this.pct(p, k))}`).join(' '); }
  protected readonly xTicks = computed(() => { const n = this.pts().length, step = Math.max(1, Math.ceil(n / 8)); return Array.from({ length: n }, (_, i) => i).filter((i) => i % step === 0 || i === n - 1); });
  protected readonly summary = computed(() => { const p = this.pts(), a = p[0], b = p[p.length - 1]; return a && b ? `${this.title()}: compliant ${this.pct(a, 'compliant')}% on ${a.date} to ${this.pct(b, 'compliant')}% on ${b.date}` : this.title(); });
  protected readonly cols: GridCol[] = [{ key: 'date', label: 'Date', kind: 'date' }, { key: 'employees', label: 'People', kind: 'num', align: 'end' }, { key: 'compliant', label: 'Compliant', kind: 'num', align: 'end' }, { key: 'atRisk', label: 'At risk', kind: 'num', align: 'end' }, { key: 'nonCompliant', label: 'Non compliant', kind: 'num', align: 'end' }, { key: 'compliantPct', label: 'Compliant %', kind: 'num', align: 'end' }];
  protected readonly rows = computed<Row[]>(() => [...this.pts()].reverse() as unknown as Row[]);
  protected snapshot(): void { this.busy.set(true); this.acts.run(this.api.post('/trends/snapshot'), 'Snapshot stored', () => { this.busy.set(false); this.t.reload(); }, () => this.busy.set(false)); }
}

/* ------------------------------------------------------------------ Budget */
interface BLine { businessUnit: string; costCenter: string; amount: string }

@Component({
  selector: 'app-budget',
  imports: [Tx, PageFrame, Panel, Grid, Button, Input, Modal, Badge, DecimalPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Budget" subtitle="Budget against approved spend and what is still waiting for approval." [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      <div actions>
        <ui-input label="Year" type="number" [(value)]="year" />
        <button ui-button (click)="export()">{{ 'Export CSV' | tx }}</button>
        @if (auth.role() === 'TRAINING') { <button ui-button variant="primary" (click)="edit()">{{ 'Edit budgets' | tx }}</button> }
      </div>
      @if (q.data(); as d) {
        <ui-panel heading="Total" [subheading]="d['definition']">
          <dl class="tot">
            <div><dt>{{ 'Budget' | tx }}</dt><dd>@if ($any(d['total']).budget > 0) { {{ $any(d['total']).budget | number: '1.0-0' }} € } @else { {{ 'No budget' | tx }} }</dd></div>
            <div><dt>{{ 'Spent' | tx }}</dt><dd>{{ $any(d['total']).spent | number: '1.0-0' }} €</dd></div>
            <div><dt>{{ 'Forecast' | tx }}</dt><dd>{{ $any(d['total']).forecast | number: '1.0-0' }} €</dd></div>
            <div><dt>{{ 'Remaining' | tx }}</dt><dd [class.neg]="$any(d['total']).remaining < 0">@if ($any(d['total']).budget > 0) { {{ $any(d['total']).remaining | number: '1.0-0' }} € } @else { {{ 'No budget' | tx }} }</dd></div>
          </dl>
        </ui-panel>
        <ui-panel heading="By business unit" [flush]="true"><app-grid [cols]="cols" [rows]="units()" caption="Budget by business unit" [tools]="false" [page]="0" [size]="200" [total]="0" /></ui-panel>
        <ui-panel heading="By business unit and cost centre" [flush]="true"><app-grid [cols]="cols" [rows]="lineRows()" caption="Budget by cost centre" emptyText="No budget or spend for this year." [page]="0" [size]="500" [total]="0" /></ui-panel>
      }
    </app-page>
    <ui-modal [(open)]="editOpen" heading="Edit budgets" [description]="'Year ' + year() + '. One line per business unit; add a cost centre for a finer split. Saving replaces this year\\'s budgets.'" width="720px">
      <div class="lines">
        @for (l of lines(); track $index) {
          <div class="line">
            <ui-input label="Business unit" [value]="l.businessUnit" (valueChange)="set($index, 'businessUnit', $event)" [error]="err()[$index + '.bu'] ?? ''" />
            <ui-input label="Cost centre (optional)" [value]="l.costCenter" (valueChange)="set($index, 'costCenter', $event)" />
            <ui-input label="Amount (€)" type="number" [value]="l.amount" (valueChange)="set($index, 'amount', $event)" [error]="err()[$index + '.amount'] ?? ''" />
            <button ui-button variant="ghost" size="sm" type="button" (click)="remove($index)" [attr.aria-label]="('Remove line' | tx) + ' ' + ($index + 1)">{{ 'Remove' | tx }}</button>
          </div>
        }
      </div>
      <button ui-button size="sm" type="button" (click)="add()">{{ 'Add line' | tx }}</button>
      <div footer><button ui-button variant="ghost" (click)="editOpen.set(false)">{{ 'Cancel' | tx }}</button><button ui-button variant="primary" [loading]="busy()" (click)="save()">{{ 'Save budgets' | tx }}</button></div>
    </ui-modal>
  `,
  styles: `.tot { display: flex; gap: 32px; flex-wrap: wrap; margin: 0; } .tot dt { color: var(--ink-3); font-size: 13px; } .tot dd { margin: 0; font-size: 22px; font-weight: 700; } .neg { color: var(--danger); }
    .line { display: grid; grid-template-columns: 1.3fr 1fr 0.8fr auto; gap: 10px; align-items: flex-end; margin-bottom: 8px; } .lines { max-height: 50vh; overflow: auto; padding: 2px; }`,
})
export class Budget {
  protected readonly auth = inject(Auth); private readonly api = inject(Api); private readonly acts = inject(Act);
  protected readonly year = signal(String(new Date().getFullYear()));
  protected readonly q = new Query(() => this.api.get<Record<string, any>>('/finance/budget', { year: this.yearNum() }));
  private yearNum(): number | undefined { const n = Number(this.year()); return Number.isInteger(n) && n >= 2000 && n <= 2100 ? n : undefined; }
  protected readonly cols: GridCol[] = [
    { key: 'businessUnit', label: 'Business unit' }, { key: 'costCenter', label: 'Cost centre' }, { key: 'budget', label: 'Budget', kind: 'eur', align: 'end', emptyValue: 'No budget' }, { key: 'spent', label: 'Spent', kind: 'eur', align: 'end' },
    { key: 'forecast', label: 'Forecast', kind: 'eur', align: 'end' }, { key: 'remaining', label: 'Remaining', kind: 'eur', align: 'end', emptyValue: 'No budget' }, { key: 'usedPct', label: 'Used %', kind: 'num', align: 'end' },
    { key: 'status', label: 'Status', kind: 'badge' },
  ];
  /** Rows carry a status word so over-budget is never shown by colour alone. */
  private decorate(rows: Row[] | undefined): Row[] { return (rows ?? []).map((r) => ({ ...r, budget: Number(r['budget']) > 0 ? r['budget'] : null, status: r['overBudget'] ? 'OVER_BUDGET' : r['noBudget'] ? 'NO_BUDGET' : 'OK' })); }
  protected readonly units = computed(() => this.decorate(this.q.data()?.['businessUnits']));
  protected readonly lineRows = computed(() => this.decorate(this.q.data()?.['rows']));
  protected export(): void { void this.api.download('/finance/budget/export', 'budget.csv', { year: this.yearNum() }); }
  protected readonly editOpen = signal(false); protected readonly busy = signal(false);
  protected readonly lines = signal<BLine[]>([]); protected readonly err = signal<Record<string, string>>({});
  protected edit(): void {
    this.api.get<{ items: { businessUnit: string; costCenter: string; amount: number }[] }>('/budgets', { year: this.yearNum() }).subscribe((r) => {
      this.lines.set(r.items.map((i) => ({ businessUnit: i.businessUnit, costCenter: i.costCenter, amount: String(i.amount) })).concat(r.items.length ? [] : [{ businessUnit: '', costCenter: '', amount: '' }]));
      this.err.set({}); this.editOpen.set(true);
    });
  }
  protected set(i: number, k: keyof BLine, v: string): void { this.lines.update((l) => l.map((x, j) => (j === i ? { ...x, [k]: v } : x))); }
  protected add(): void { this.lines.update((l) => [...l, { businessUnit: '', costCenter: '', amount: '' }]); }
  protected remove(i: number): void { this.lines.update((l) => l.filter((_, j) => j !== i)); }
  protected save(): void {
    const e: Record<string, string> = {};
    this.lines().forEach((l, i) => { if (!l.businessUnit.trim()) e[i + '.bu'] = 'Required'; const n = Number(l.amount); if (l.amount === '' || !Number.isFinite(n) || n < 0) e[i + '.amount'] = 'Enter an amount of 0 or more'; });
    this.err.set(e);
    if (Object.keys(e).length) return;
    this.busy.set(true);
    this.acts.run(this.api.put('/budgets', { year: this.yearNum(), items: this.lines().map((l) => ({ businessUnit: l.businessUnit.trim(), costCenter: l.costCenter.trim(), amount: Number(l.amount) })) }), 'Budgets saved',
      () => { this.busy.set(false); this.editOpen.set(false); this.q.reload(); }, () => this.busy.set(false));
  }
}
void [Select];
