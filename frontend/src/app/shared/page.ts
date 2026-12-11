import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Problem } from '../core/api';
import { Spinner } from '../ui';

@Component({
  selector: 'app-page',
  imports: [Spinner],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <div class="page-head">
        <div><h1>{{ title() }}</h1>@if (subtitle()) { <p>{{ subtitle() }}</p> }</div>
        <div class="row"><ng-content select="[actions]" /></div>
      </div>
      @if (error(); as e) {
        <div class="err" role="alert">
          <strong>{{ e.code }}</strong> {{ e.detail }}
          @if (e.correlationId) { <span class="cid">ref {{ e.correlationId }}</span> }
        </div>
      }
      @if (loading()) { <div class="load"><ui-spinner [size]="20" label="Loading" /></div> }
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
  readonly title = input.required<string>();
  readonly subtitle = input('');
  readonly loading = input(false);
  readonly error = input<Problem | null>(null);
}
