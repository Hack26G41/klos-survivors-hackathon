import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { I18n } from '../core/i18n.service';
import { label } from '../core/status';
import { Badge } from '../ui';
import { Row } from './grid';
import { tone } from '../core/status';

/** Read-only summary of "what would change": company counts now vs after, status transitions and a sample of affected obligations. */
@Component({
  selector: 'app-impact',
  imports: [Badge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (data(); as d) {
      <p class="lead"><strong>{{ d['employeesChanging'] }}</strong> {{ tx('people and') }} <strong>{{ d['obligationsChanging'] }}</strong> {{ tx('obligations change status.') }}</p>
      <table class="tbl">
        <caption class="visually-hidden">{{ tx('Company compliance before and after') }}</caption>
        <thead><tr><th scope="col">{{ tx('Status') }}</th><th scope="col" class="n">{{ tx(beforeLabel()) }}</th><th scope="col" class="n">{{ tx(afterLabel()) }}</th><th scope="col" class="n">{{ tx('Change') }}</th></tr></thead>
        <tbody>
          @for (r of rows(); track r.key) {
            <tr><th scope="row">{{ tx(r.label) }}</th><td class="n">{{ r.a }}</td><td class="n">{{ r.b }}</td><td class="n" [class.up]="r.d > 0" [class.down]="r.d < 0">{{ r.d > 0 ? '+' : '' }}{{ r.d }}</td></tr>
          }
        </tbody>
      </table>
      @if (transitions().length) {
        <h4>{{ tx('Status transitions') }}</h4>
        <ul class="tr">
          @for (t of transitions(); track t.k) { <li><ui-badge [tone]="t.fromTone">{{ t.from }}</ui-badge> → <ui-badge [tone]="t.toTone">{{ t.to }}</ui-badge> <span class="n">{{ t.count }}</span></li> }
        </ul>
      }
      @if (sample().length) {
        <h4>{{ tx('Examples') }}</h4>
        <ul class="ex">@for (s of sample(); track $index) { <li>{{ s['employee'] }} — {{ s['title'] }}: {{ lab(s['from']) }} → {{ lab(s['to']) }}</li> }</ul>
      }
    }
  `,
  styles: `
    .lead { margin: 0 0 10px; } .tbl { border-collapse: collapse; width: 100%; font-size: 14px; margin-bottom: 10px; }
    th, td { text-align: left; padding: 6px 10px; border-bottom: 1px solid var(--line); } .n { text-align: right; font-variant-numeric: tabular-nums; }
    .up { color: var(--success); } .down { color: var(--danger); } h4 { margin: 12px 0 6px; font-size: 14px; }
    .tr, .ex { margin: 0; padding-left: 18px; display: flex; flex-direction: column; gap: 6px; font-size: 14px; } .tr { list-style: none; padding: 0; }
  `,
})
export class Impact {
  protected readonly tx = inject(I18n).tx;
  readonly data = input<Row | null>(null);
  readonly beforeLabel = input('Now');
  readonly afterLabel = input('After');
  protected lab(v: unknown): string { return this.tx(label(String(v))); }
  protected readonly rows = computed(() => {
    const d = this.data(); if (!d) return [];
    const c = d['current'] as Row, p = d['proposed'] as Row;
    return [['compliant', 'Compliant'], ['atRisk', 'At risk'], ['nonCompliant', 'Non compliant']].map(([k, l]) => ({ key: k, label: l, a: +(c[k] as number), b: +(p[k] as number), d: +(p[k] as number) - +(c[k] as number) }));
  });
  protected readonly transitions = computed(() => ((this.data()?.['transitions'] as Row[]) ?? []).map((t) => ({
    k: `${t['from']}>${t['to']}`, from: this.lab(t['from']), to: this.lab(t['to']), count: t['count'] as number, fromTone: tone(String(t['from'])), toTone: tone(String(t['to'])),
  })));
  protected readonly sample = computed(() => (this.data()?.['sample'] as Row[]) ?? []);
}
