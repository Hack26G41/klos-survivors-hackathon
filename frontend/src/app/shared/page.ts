import { ChangeDetectionStrategy, Component, inject, input, output } from '@angular/core';
import { I18n } from '../core/i18n.service';
import { Problem } from '../core/api';
import { humanizeCode } from '../core/validators';
import { Button, Spinner } from '../ui';

@Component({
  selector: 'app-page',
  imports: [Spinner, Button],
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
          @if (retryable()) { <button ui-button size="sm" variant="soft" type="button" class="retry" (click)="retry.emit()">{{ tx('Try again') }}</button> }
        </div>
      }
      @if (loading() && hasData() === false) {
        <div class="skeleton" role="status" [attr.aria-label]="tx('Loading')">
          <span class="s s1"></span><span class="s s2"></span><span class="s s3"></span>
        </div>
      } @else if (loading()) { <div class="load"><ui-spinner [size]="20" [label]="tx('Loading')" /></div> }
      <div class="stack"><ng-content /></div>
    </div>
  `,
  styles: `
    .err { margin-bottom: 16px; padding: 12px 16px; border-radius: 12px; background: var(--danger-soft); color: var(--ink); border: 1px solid var(--danger); }
    .cid { margin-left: 8px; font-family: var(--font-mono); font-size: 12px; color: var(--ink-3); }
    .load { padding: 8px 0 16px; color: var(--ink-3); }
    .retry { margin-left: 12px; }
    .skeleton { display: grid; gap: 12px; padding: 4px 0 16px; }
    .s { display: block; border-radius: 12px; background: linear-gradient(90deg, var(--surface-2), var(--line), var(--surface-2)); background-size: 200% 100%; animation: shimmer 1.4s linear infinite; }
    .s1 { height: 84px; } .s2 { height: 220px; } .s3 { height: 120px; }
    @keyframes shimmer { to { background-position: -200% 0; } }
  `,
})
export class PageFrame {
  protected readonly tx = inject(I18n).tx;
  protected errorTitle(e: Problem): string { return humanizeCode(e.code); }
  readonly title = input.required<string>();
  readonly subtitle = input('');
  readonly loading = input(false);
  readonly error = input<Problem | null>(null);
  /** First load with nothing to show yet: a skeleton instead of a bare spinner. Pass `[hasData]="!!q.data()"`. Leave unset for the spinner. */
  readonly hasData = input<boolean | undefined>(undefined);
  /** Shows "Try again" on a failed load; bind (retry) to the query's reload. */
  readonly retryable = input(false);
  readonly retry = output<void>();
}
