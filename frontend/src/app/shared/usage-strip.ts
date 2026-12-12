import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { I18n } from '../core/i18n.service';
import { Tx } from '../core/tx.pipe';
import { UsageTotals } from '../core/usage';
import { Badge } from '../ui';

/** The one place usage is shown: totals of the open conversation, directly under the message box. */
@Component({
  selector: 'app-usage-strip',
  imports: [Tx, Badge],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <dl class="usage" [attr.aria-label]="'Usage in this conversation' | tx">
      <div><dt>{{ 'Tool calls' | tx }}</dt><dd data-usage="calls">{{ totals().toolCalls }}</dd></div>
      <div [title]="'{in} in, {out} out' | tx: { in: totals().inputTokens, out: totals().outputTokens }"><dt>{{ 'Tokens' | tx }}</dt><dd data-usage="tokens">{{ tokens() }}</dd></div>
      <div><dt>{{ 'Est. cost' | tx }}</dt><dd data-usage="cost">{{ cost() }}</dd></div>
      <div><dt>{{ 'Tool time' | tx }}</dt><dd data-usage="time">{{ time() }}</dd></div>
      @if (totals().partial) { <div class="flag" [title]="'Some usage was not reported, so the total is partial.' | tx"><ui-badge tone="warning">{{ 'Partial' | tx }}</ui-badge></div> }
    </dl>
  `,
  styles: `
    .usage { display: flex; flex-wrap: wrap; align-items: center; gap: 2px 16px; margin: 6px 2px 0; font-size: 12px; color: var(--ink-3); }
    .usage div { display: flex; gap: 4px; align-items: baseline; } dt { margin: 0; } dd { margin: 0; color: var(--ink); font-weight: 600; font-variant-numeric: tabular-nums; }
    @media (max-width: 600px) { .usage { gap: 2px 10px; font-size: 11px; } }
  `,
})
export class UsageStrip {
  readonly totals = input.required<UsageTotals>();
  private readonly i18n = inject(I18n);
  protected readonly tokens = computed(() => new Intl.NumberFormat(this.i18n.lang()).format(this.totals().tokens));
  protected readonly cost = computed(() => {
    const c = this.totals().costEur;
    if (c === null) return '—';
    const f = new Intl.NumberFormat(this.i18n.lang(), { style: 'currency', currency: 'EUR', maximumFractionDigits: 4 });
    return c > 0 && c < 0.0001 ? '< ' + f.format(0.0001) : f.format(c);
  });
  protected readonly time = computed(() => {
    const ms = this.totals().toolMs;
    return ms < 1000 ? `${ms} ms` : new Intl.NumberFormat(this.i18n.lang(), { maximumFractionDigits: 1 }).format(ms / 1000) + ' s';
  });
}
