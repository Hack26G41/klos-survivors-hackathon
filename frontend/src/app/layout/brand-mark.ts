import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { ThemeService } from '../core/theme.service';

/** Logo mark + app name. The name comes from Settings. */
@Component({
  selector: 'app-brand-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg class="mark" [attr.width]="size()" [attr.height]="size()" viewBox="0 0 32 32" aria-hidden="true">
      <rect width="32" height="32" rx="9" fill="var(--brand)" />
      <path d="M10 21.5 16 10.5l6 11" fill="none" stroke="var(--on-brand)" stroke-width="1.8" stroke-linecap="round" stroke-opacity=".55" />
      <circle cx="10" cy="21.5" r="2.6" fill="var(--on-brand)" />
      <circle cx="22" cy="21.5" r="2.6" fill="var(--on-brand)" />
      <circle cx="16" cy="10.5" r="3.2" fill="var(--accent)" stroke="var(--on-brand)" stroke-width="1.4" />
    </svg>
    @if (showName()) { <span class="name" translate="no">{{ theme.appName() }}</span> }
  `,
  styles: `
    :host { display: inline-flex; align-items: center; gap: 10px; }
    .mark { flex: none; }
    .name { font-family: var(--font-display); font-weight: 700; font-size: 19px; letter-spacing: -0.02em;
      white-space: nowrap; overflow: hidden; text-overflow: ellipsis; max-width: 160px; }
  `,
})
export class BrandMark {
  protected readonly theme = inject(ThemeService);
  readonly size = input(30);
  readonly showName = input(true);
}
