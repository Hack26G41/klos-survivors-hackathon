import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { I18n } from '../core/i18n.service';
import { Badge, BadgeTone, Panel } from '../ui';

/** KPI tile with a visible N/D (numerator/denominator) caption so every rate is auditable. */
@Component({
  selector: 'app-kpi',
  imports: [Panel],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-panel>
      <div class="k"><span class="l">{{ tx(label()) }}</span><span class="v tabular">{{ value() }}</span>
        @if (caption()) { <span class="c">{{ caption() }}</span> }</div>
    </ui-panel>
  `,
  styles: `
    .k { display: flex; flex-direction: column; gap: 4px; }
    .l { font-size: 13px; color: var(--ink-3); font-weight: 600; }
    .v { font-family: var(--font-display); font-size: 32px; font-weight: 700; letter-spacing: -0.02em; }
    .c { font-size: 12.5px; color: var(--ink-3); }
  `,
})
export class Kpi {
  protected readonly tx = inject(I18n).tx;
  readonly label = input.required<string>();
  readonly value = input.required<string | number>();
  readonly caption = input('');
}

@Component({
  selector: 'app-kpi-grid',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<div class="g"><ng-content /></div>`,
  styles: `.g { display: grid; grid-template-columns: repeat(auto-fill, minmax(210px, 1fr)); gap: 14px; }`,
})
export class KpiGrid {}

/** Horizontal share bar list (accessible: values are always printed, colour is never the only signal). */
@Component({
  selector: 'app-bars',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ul class="bars" [attr.aria-label]="label()">
      @for (i of items(); track i.label) {
        <li>
          <span class="n">{{ i.label }}</span>
          <span class="t" aria-hidden="true"><span class="f" [style.width.%]="pct(i.value)" [style.background]="i.color || 'var(--brand)'"></span></span>
          <span class="v tabular">{{ i.value }}</span>
        </li>
      }
    </ul>
  `,
  styles: `
    .bars { list-style: none; display: flex; flex-direction: column; gap: 10px; padding: 0; }
    li { display: grid; grid-template-columns: minmax(110px, 200px) 1fr 64px; align-items: center; gap: 12px; font-size: 14px; }
    .t { height: 10px; border-radius: 99px; background: var(--surface-2); overflow: hidden; }
    .f { display: block; height: 100%; border-radius: 99px; }
    .v { text-align: right; font-weight: 600; }
  `,
})
export class Bars {
  readonly items = input<{ label: string; value: number; color?: string }[]>([]);
  readonly label = input('');
  protected pct(v: number): number {
    const max = Math.max(1, ...this.items().map((i) => i.value));
    return (v / max) * 100;
  }
}

export const STATUS_COLOR: Record<string, string> = {
  COMPLIANT: 'var(--success)', AT_RISK: 'var(--warning)', NON_COMPLIANT: 'var(--danger)', UNRESOLVED: 'var(--ink-3)',
};
export type { BadgeTone };
void Panel;
