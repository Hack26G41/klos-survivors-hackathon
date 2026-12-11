import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Auth, ROLE_HOME } from '../core/auth';

@Component({
  selector: 'app-not-found',
  imports: [Tx, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="nf">
      <h1>Page not found</h1>
      <p>The page you asked for does not exist or has moved.</p>
      <a [routerLink]="home()">{{ 'Go to your dashboard' | tx }}</a>
    </main>
  `,
  styles: `.nf { max-width: 480px; margin: 18vh auto; padding: 24px; text-align: center; } h1 { font-size: 28px; margin-bottom: 8px; } p { color: var(--ink-3); margin-bottom: 16px; } a { font-weight: 600; }`,
})
export class NotFound {
  private readonly auth = inject(Auth);
  protected readonly home = computed(() => (this.auth.role() ? ROLE_HOME[this.auth.role()!] : '/login'));
}
