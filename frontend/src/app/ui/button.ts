import { ChangeDetectionStrategy, Component, ViewEncapsulation, input } from '@angular/core';
import { Spinner } from './spinner';

export type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'soft' | 'danger';
export type ButtonSize = 'sm' | 'md' | 'lg';

/**
 * Attribute component, so the host stays a real <button> or <a>.
 *   <button ui-button variant="primary">Save changes</button>
 *   <a ui-button variant="ghost" routerLink="/settings">Settings</a>
 */
@Component({
  selector: 'button[ui-button], a[ui-button]',
  imports: [Spinner],
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  host: {
    class: 'ui-btn',
    '[class.ui-btn--primary]': "variant() === 'primary'",
    '[class.ui-btn--secondary]': "variant() === 'secondary'",
    '[class.ui-btn--ghost]': "variant() === 'ghost'",
    '[class.ui-btn--soft]': "variant() === 'soft'",
    '[class.ui-btn--danger]': "variant() === 'danger'",
    '[class.ui-btn--sm]': "size() === 'sm'",
    '[class.ui-btn--lg]': "size() === 'lg'",
    '[class.ui-btn--icon]': 'iconOnly()',
    '[class.ui-btn--block]': 'block()',
    '[attr.aria-busy]': 'loading() || null',
  },
  template: `
    @if (loading()) {
      <ui-spinner [size]="size() === 'sm' ? 14 : 16" />
    }
    <ng-content />
  `,
  styles: `
    .ui-btn {
      --_h: 40px;
      --_px: 16px;
      position: relative;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      gap: 8px;
      height: var(--_h);
      padding: 0 var(--_px);
      border-radius: var(--r-control);
      border: 1px solid transparent;
      font-family: var(--font-ui);
      font-size: 14.5px;
      font-weight: 600;
      line-height: 1;
      white-space: nowrap;
      text-decoration: none;
      cursor: pointer;
      user-select: none;
      touch-action: manipulation;
      -webkit-tap-highlight-color: transparent;
      transition: background-color var(--t-fast) var(--ease), border-color var(--t-fast) var(--ease),
        color var(--t-fast) var(--ease), box-shadow var(--t-fast) var(--ease), transform var(--t-fast) var(--ease);
    }
    .ui-btn:focus-visible { outline: none; box-shadow: var(--focus-ring); }
    .ui-btn:active:not(:disabled) { transform: translateY(1px); }
    .ui-btn:disabled, .ui-btn[aria-disabled='true'] { opacity: 0.5; cursor: not-allowed; }
    .ui-btn[aria-busy='true'] { cursor: progress; }

    .ui-btn--sm { --_h: 32px; --_px: 12px; font-size: 13.5px; border-radius: 8px; gap: 6px; }
    .ui-btn--lg { --_h: 48px; --_px: 22px; font-size: 15.5px; }
    .ui-btn--icon { padding: 0; width: var(--_h); }
    .ui-btn--block { display: flex; width: 100%; }

    .ui-btn--primary { background: var(--brand); color: var(--on-brand); }
    .ui-btn--primary:hover:not(:disabled) { background: var(--brand-hover); }

    .ui-btn--secondary { background: var(--paper); color: var(--ink); border-color: var(--line-strong); }
    .ui-btn--secondary:hover:not(:disabled) { border-color: var(--brand); color: var(--brand-text); }

    .ui-btn--ghost { background: transparent; color: var(--ink-2); }
    .ui-btn--ghost:hover:not(:disabled) { background: var(--surface-2); color: var(--ink); }

    .ui-btn--soft { background: var(--brand-soft); color: var(--brand-text); }
    .ui-btn--soft:hover:not(:disabled) { background: color-mix(in oklab, var(--brand) 18%, var(--paper)); }

    .ui-btn--danger { background: var(--danger); color: var(--on-danger, #fff); }
    .ui-btn--danger:hover:not(:disabled) { background: color-mix(in oklab, var(--danger) 86%, #000); }
  `,
})
export class Button {
  readonly variant = input<ButtonVariant>('secondary');
  readonly size = input<ButtonSize>('md');
  readonly loading = input(false);
  readonly iconOnly = input(false);
  readonly block = input(false);
}
