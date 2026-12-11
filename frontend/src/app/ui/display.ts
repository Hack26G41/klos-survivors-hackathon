import {
  ChangeDetectionStrategy,
  Component,
  Directive,
  ElementRef,
  computed,
  inject,
  input,
  model,
} from '@angular/core';
import { I18n } from '../core/i18n.service';
import { Icon, IconName } from './icon';

/* ---------------------------------------------------------------- Panel
   A bordered surface. Header/footer are optional content slots:
   <ui-panel heading="Runs" subheading="Last 24 hours">
     <button actions ui-button>Export</button>
     ...body...
     <div footer>...</div>
   </ui-panel>                                                            */
@Component({
  selector: 'ui-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.flush]': 'flush()', '[class.raised]': 'raised()' },
  template: `
    @if (heading()) {
      <header class="panel__head">
        <div class="panel__titles">
          <h3 class="panel__title">{{ tx(heading()) }}</h3>
          @if (subheading()) { <p class="panel__sub">{{ tx(subheading()) }}</p> }
        </div>
        <div class="panel__actions"><ng-content select="[actions]" /></div>
      </header>
    }
    <div class="panel__body"><ng-content /></div>
    <ng-content select="[footer]" />
  `,
  styles: `
    :host { display: flex; flex-direction: column; min-width: 0; background: var(--paper);
      border: 1px solid var(--line); border-radius: var(--r-panel); }
    :host(.raised) { box-shadow: var(--shadow-pop); border-color: transparent; }
    .panel__head { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px;
      padding: 18px 20px 0; }
    .panel__titles { min-width: 0; }
    .panel__title { font-size: 17px; font-weight: 650; letter-spacing: -0.01em; }
    .panel__sub { font-size: 13.5px; color: var(--ink-3); margin-top: 2px; }
    .panel__actions { display: flex; gap: 8px; flex: none; }
    .panel__actions:empty { display: none; }
    .panel__body { padding: 16px 20px 20px; min-width: 0; flex: 1; }
    :host(.flush) .panel__body { padding: 12px 0 0; }
    ::slotted([footer]), [footer] { border-top: 1px solid var(--line); padding: 14px 20px; }
  `,
})
export class Panel {
  protected readonly tx = inject(I18n).tx;
  readonly heading = input('');
  readonly subheading = input('');
  readonly flush = input(false);
  readonly raised = input(false);
}

/* ---------------------------------------------------------------- Badge */
export type BadgeTone = 'neutral' | 'brand' | 'accent' | 'success' | 'warning' | 'danger';

@Component({
  selector: 'ui-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.data-tone]': 'tone()', '[class.dot]': 'dot()', '[class.pulse]': 'pulse()' },
  template: `@if (dot()) { <span class="d" aria-hidden="true"></span> }<ng-content />`,
  styles: `
    :host { --c: var(--ink-2); --b: var(--surface-2);
      display: inline-flex; align-items: center; gap: 6px; height: 24px; padding: 0 10px;
      border-radius: var(--r-pill); background: var(--b); color: var(--c);
      font-size: 12.5px; font-weight: 600; white-space: nowrap; line-height: 1; }
    :host([data-tone='brand']) { --c: var(--brand-text); --b: var(--brand-soft); }
    :host([data-tone='accent']) { --c: color-mix(in oklab, var(--accent) 60%, var(--ink)); --b: var(--accent-soft); }
    :host([data-tone='success']) { --c: var(--success); --b: var(--success-soft); }
    :host([data-tone='warning']) { --c: var(--warning); --b: var(--warning-soft); }
    :host([data-tone='danger']) { --c: var(--danger); --b: var(--danger-soft); }
    .d { width: 7px; height: 7px; border-radius: 50%; background: currentColor; position: relative; }
    :host(.pulse) .d::after { content: ''; position: absolute; inset: -3px; border-radius: 50%;
      border: 2px solid currentColor; opacity: 0; animation: ping 1.6s var(--ease) infinite; }
    @keyframes ping { 0% { transform: scale(.6); opacity: .7; } 100% { transform: scale(1.8); opacity: 0; } }
  `,
})
export class Badge {
  readonly tone = input<BadgeTone>('neutral');
  readonly dot = input(false);
  readonly pulse = input(false);
}

/* --------------------------------------------------------------- Avatar */
@Component({
  selector: 'ui-avatar',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[style.--s]': 'size() + "px"', '[class.agent]': 'agent()', role: 'img', '[attr.aria-label]': 'name()' },
  template: `
    @if (src()) { <img [src]="src()" [alt]="''" width="40" height="40" /> }
    @else if (agent()) { <ui-icon name="bot" [size]="size() * 0.55" /> }
    @else { {{ initials() }} }
  `,
  styles: `
    :host { width: var(--s); height: var(--s); flex: none; display: grid; place-items: center;
      border-radius: 50%; overflow: hidden; background: var(--brand-soft); color: var(--brand-text);
      font-weight: 700; font-size: calc(var(--s) * 0.38); letter-spacing: .01em; }
    :host(.agent) { border-radius: 30%; background: var(--brand); color: var(--on-brand); }
    img { width: 100%; height: 100%; object-fit: cover; }
  `,
})
export class Avatar {
  readonly name = input('');
  readonly src = input('');
  readonly size = input(36);
  readonly agent = input(false);
  protected readonly initials = computed(() =>
    this.name()
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((p) => p[0]!.toUpperCase())
      .join(''),
  );
}

/* ----------------------------------------------------------------- Tabs */
export interface TabItem {
  id: string;
  label: string;
  icon?: IconName;
  count?: number;
}

@Component({
  selector: 'ui-tabs',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="tabs" role="tablist" [attr.aria-label]="label() || t('ui.sections')" (keydown)="onKey($event)">
      @for (t of tabs(); track t.id) {
        <button type="button" role="tab" class="tab" [id]="'tab-' + t.id"
          [attr.aria-selected]="t.id === active()" [attr.tabindex]="t.id === active() ? 0 : -1"
          (click)="active.set(t.id)">
          @if (t.icon) { <ui-icon [name]="t.icon" [size]="16" /> }
          {{ t.label }}
          @if (t.count != null) { <span class="count tabular">{{ t.count }}</span> }
        </button>
      }
    </div>
  `,
  styles: `
    .tabs { display: flex; gap: 4px; border-bottom: 1px solid var(--line); overflow-x: auto; scrollbar-width: none; }
    .tab { position: relative; display: inline-flex; align-items: center; gap: 8px; height: 42px; padding: 0 12px;
      border: 0; background: none; color: var(--ink-3); font-weight: 600; font-size: 14.5px; cursor: pointer;
      white-space: nowrap; touch-action: manipulation; border-radius: 8px 8px 0 0; }
    .tab:hover { color: var(--ink); }
    .tab:focus-visible { outline: none; box-shadow: inset var(--focus-ring); }
    .tab[aria-selected='true'] { color: var(--brand-text); }
    .tab[aria-selected='true']::after { content: ''; position: absolute; left: 8px; right: 8px; bottom: -1px;
      height: 2px; border-radius: 2px; background: var(--brand); }
    .count { font-size: 12px; padding: 1px 7px; border-radius: var(--r-pill); background: var(--surface-2); color: var(--ink-2); }
  `,
})
export class Tabs {
  readonly tabs = input<TabItem[]>([]);
  readonly active = model('');
  readonly label = input('');
  protected readonly t = inject(I18n).t;
  protected onKey(e: KeyboardEvent): void {
    if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
    const list = this.tabs();
    const i = list.findIndex((t) => t.id === this.active());
    const next = list[(i + (e.key === 'ArrowRight' ? 1 : -1) + list.length) % list.length];
    this.active.set(next.id);
    (e.currentTarget as HTMLElement).querySelector<HTMLElement>(`#tab-${next.id}`)?.focus();
  }
}

/* ----------------------------------------------------------- EmptyState */
@Component({
  selector: 'ui-empty-state',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mark blueprint"><ui-icon [name]="icon()" [size]="22" /></div>
    <h3>{{ heading() || t('ui.emptyHeading') }}</h3>
    @if (text()) { <p>{{ text() }}</p> }
    <div class="actions"><ng-content /></div>
  `,
  styles: `
    :host { display: flex; flex-direction: column; align-items: center; text-align: center; gap: 8px; padding: 40px 20px; }
    .mark { width: 56px; height: 56px; display: grid; place-items: center; border-radius: 16px;
      color: var(--brand-text); border: 1px solid var(--line); margin-bottom: 8px; background-size: 8px 8px; }
    h3 { font-size: 18px; }
    p { color: var(--ink-2); max-width: 40ch; font-size: 14.5px; }
    .actions { margin-top: 12px; display: flex; gap: 8px; }
    .actions:empty { display: none; }
  `,
})
export class EmptyState {
  readonly icon = input<IconName>('spark');
  readonly heading = input('');
  protected readonly t = inject(I18n).t;
  readonly text = input('');
}

/* ------------------------------------------------------------- Skeleton */
@Component({
  selector: 'ui-skeleton',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', '[style.width]': 'width()', '[style.height]': 'height()', '[style.border-radius]': 'radius()' },
  template: ``,
  styles: `
    :host { display: block; background: linear-gradient(90deg, var(--surface-2) 0%, var(--surface) 50%, var(--surface-2) 100%);
      background-size: 200% 100%; animation: shimmer 1.4s linear infinite; }
    @keyframes shimmer { from { background-position: 200% 0; } to { background-position: -200% 0; } }
  `,
})
export class Skeleton {
  readonly width = input('100%');
  readonly height = input('14px');
  readonly radius = input('6px');
}

/* ------------------------------------------------------------- Progress */
@Component({
  selector: 'ui-progress',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (label()) {
      <div class="top"><span>{{ label() }}</span><span class="tabular">{{ pct() }}%</span></div>
    }
    <div class="track" role="progressbar" [attr.aria-valuenow]="pct()" aria-valuemin="0" aria-valuemax="100"
      [attr.aria-label]="label() || t('ui.progress')">
      <div class="fill" [style.width.%]="pct()"></div>
    </div>
  `,
  styles: `
    :host { display: block; }
    .top { display: flex; justify-content: space-between; font-size: 13px; color: var(--ink-2); margin-bottom: 6px; }
    .track { height: 8px; border-radius: var(--r-pill); background: var(--surface-2); overflow: hidden; }
    .fill { height: 100%; border-radius: inherit; background: linear-gradient(90deg, var(--brand), var(--accent));
      transition: width var(--t-med) var(--ease); }
  `,
})
export class Progress {
  readonly value = input(0);
  readonly label = input('');
  protected readonly t = inject(I18n).t;
  protected readonly pct = computed(() => Math.max(0, Math.min(100, Math.round(this.value()))));
}

/* ----------------------------------------------------------------- Stat
   A metric with an optional sparkline drawn from `trend`.              */
@Component({
  selector: 'ui-stat',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <p class="label">{{ label() }}</p>
    <p class="value tabular">{{ value() }}</p>
    <div class="foot">
      @if (delta()) {
        <span class="delta" [class.down]="deltaDown()">
          <ui-icon [name]="'arrowUp'" [size]="13" [stroke]="2.4" />{{ delta() }}
        </span>
      }
      @if (caption()) { <span class="cap">{{ caption() }}</span> }
    </div>
    @if (points()) {
      <svg class="spark" viewBox="0 0 100 32" preserveAspectRatio="none" aria-hidden="true">
        <path [attr.d]="area()" class="area" />
        <path [attr.d]="points()" class="line" vector-effect="non-scaling-stroke" />
      </svg>
    }
  `,
  styles: `
    :host { position: relative; display: flex; flex-direction: column; gap: 2px; padding: 18px 20px;
      background: var(--paper); border: 1px solid var(--line); border-radius: var(--r-panel); overflow: hidden; min-width: 0; }
    .label { font-size: 13.5px; color: var(--ink-2); font-weight: 500; }
    .value { font-family: var(--font-display); font-size: 32px; font-weight: 650; letter-spacing: -0.03em; line-height: 1.15; }
    .foot { display: flex; gap: 8px; align-items: center; font-size: 12.5px; min-height: 20px; position: relative; z-index: 1; }
    .delta { display: inline-flex; align-items: center; gap: 2px; color: var(--success); font-weight: 650; }
    .delta.down { color: var(--danger); }
    .delta.down ui-icon { transform: rotate(180deg); }
    .cap { color: var(--ink-3); }
    .spark { position: absolute; right: 0; bottom: 0; width: 46%; height: 56px; }
    .line { fill: none; stroke: var(--brand); stroke-width: 2; }
    .area { fill: color-mix(in oklab, var(--brand) 12%, transparent); }
  `,
})
export class Stat {
  readonly label = input('');
  readonly value = input<string | number>('');
  readonly delta = input('');
  readonly deltaDown = input(false);
  readonly caption = input('');
  readonly trend = input<number[]>([]);
  private readonly coords = computed(() => {
    const t = this.trend();
    if (t.length < 2) return null;
    const min = Math.min(...t);
    const max = Math.max(...t);
    const span = max - min || 1;
    return t.map((v, i) => [(i / (t.length - 1)) * 100, 30 - ((v - min) / span) * 26] as const);
  });
  protected readonly points = computed(() => {
    const c = this.coords();
    return c ? 'M' + c.map(([x, y]) => `${x.toFixed(1)} ${y.toFixed(1)}`).join(' L') : '';
  });
  protected readonly area = computed(() => (this.points() ? `${this.points()} L100 32 L0 32 Z` : ''));
}

/* -------------------------------------------------------------- Tooltip
   <button uiTooltip="Copy link">…</button>                             */
@Directive({
  selector: '[uiTooltip]',
  host: {
    class: 'has-tip',
    '[attr.data-tip]': 'uiTooltip()',
    '[attr.aria-label]': 'ariaLabel()',
  },
})
export class Tooltip {
  readonly uiTooltip = input.required<string>();
  private readonly el = inject(ElementRef<HTMLElement>);
  protected ariaLabel(): string | null {
    const host = this.el.nativeElement as HTMLElement;
    return host.textContent?.trim() ? host.getAttribute('aria-label') : this.uiTooltip();
  }
}

/* ---------------------------------------------------------------- Kbd */
@Component({
  selector: 'ui-kbd',
  template: `<ng-content />`,
  styles: `:host { display: inline-grid; place-items: center; min-width: 22px; height: 22px; padding: 0 6px;
    border-radius: 6px; border: 1px solid var(--line-strong); border-bottom-width: 2px;
    font: 600 11.5px var(--font-ui); color: var(--ink-3); background: var(--paper); }`,
})
export class Kbd {}

/* ---------------------------------------------------------------- Chip */
@Component({
  selector: 'button[ui-chip]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { type: 'button', '[attr.aria-pressed]': 'selected() ?? null' },
  template: `<ng-content />`,
  styles: `
    :host { display: inline-flex; align-items: center; gap: 6px; min-height: 34px; padding: 6px 14px;
      border-radius: var(--r-pill); border: 1px solid var(--line-strong); background: var(--paper);
      color: var(--ink-2); font-size: 13.5px; font-weight: 550; cursor: pointer; text-align: left;
      touch-action: manipulation; transition: border-color var(--t-fast) var(--ease), color var(--t-fast) var(--ease), background-color var(--t-fast) var(--ease); }
    :host(:hover) { border-color: var(--brand); color: var(--brand-text); }
    :host(:focus-visible) { outline: none; box-shadow: var(--focus-ring); }
    :host([aria-pressed='true']) { background: var(--brand-soft); border-color: var(--brand); color: var(--brand-text); }
  `,
})
export class Chip {
  readonly selected = input<boolean | undefined>(undefined);
}
