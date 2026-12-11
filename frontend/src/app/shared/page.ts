import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { I18n } from '../core/i18n.service';
import { Problem } from '../core/api';
import { humanizeCode } from '../core/validators';
import { Spinner } from '../ui';

@Component({
  selector: 'app-page',
  imports: [Spinner],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <div class="page-head">
        <div><h1>{{ tx(title()) }}</h1>@if (subtitle()) { <p>{{ tx(subtitle()) }}</p> }</div>
        <div class="row"><ng-content select="[actions]" /></div>
      </div>
      @if (error(); as e) {
        <div class="err" role="alert">
          <strong>{{ tx(errorTitle(e)) }}</strong> {{ e.detail }}
          @if (e.correlationId) { <span class="cid">ref {{ e.correlationId }}</span> }
        </div>
      }
      @if (loading()) { <div class="load"><ui-spinner [size]="20" [label]="tx('Loading')" /></div> }
      <div class="stack"><ng-content /></div>
    </div>
  `,
  styles: `
    .err { margin-bottom: 16px; padding: 12px 16px; border-radius: 12px; background: var(--danger-soft); color: var(--ink); border: 1px solid var(--danger); }
    .cid { margin-left: 8px; font-family: var(--font-mono); font-size: 12px; color: var(--ink-3); }
    .load { padding: 8px 0 16px; color: var(--ink-3); }
  `,
})
export class PageFrame {
  protected readonly tx = inject(I18n).tx;
  protected errorTitle(e: Problem): string { return humanizeCode(e.code); }
  readonly title = input.required<string>();
  readonly subtitle = input('');
  readonly loading = input(false);
  readonly error = input<Problem | null>(null);
}
