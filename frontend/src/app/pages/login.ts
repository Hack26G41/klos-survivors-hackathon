import { validateLogin } from '../core/validators';
import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Auth, ROLE_HOME, Role } from '../core/auth';
import { toProblem } from '../core/api';
import { BrandMark } from '../layout/brand-mark';
import { Button, Input, Segmented } from '../ui';

const DEMO: { role: Role; label: string; login: string; hint: string }[] = [
  { role: 'EMPLOYEE', label: 'Employee', login: 'adriana.esteves.00279@example.invalid', hint: 'My trainings, requests, certifications' },
  { role: 'MANAGER', label: 'Manager', login: 'adriana.ramos.01875@example.invalid', hint: 'My team, approvals, compliance' },
  { role: 'TRAINING', label: 'Training', login: 'pedro.almeida.luar.00030@example.invalid', hint: 'Catalogue, imports, IFCAM, configuration' },
  { role: 'FINANCE', label: 'Finance', login: 'pedro.almeida.luar.00030@example.invalid', hint: 'Paid-request approvals' },
];

@Component({
  selector: 'app-login',
  imports: [Tx, FormsModule, Input, Button, Segmented, BrandMark],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main class="wrap blueprint">
      <form class="card" novalidate (ngSubmit)="submit()" aria-labelledby="h">
        <app-brand-mark [size]="34" />
        <h1 id="h">Sign in</h1>
        <p class="sub">Choose the role you want to work as. A session holds one role at a time.</p>
        <ui-segmented label="Role" [options]="roles" [value]="role()" (valueChange)="pick($any($event))" />
        <p class="hint">{{ hint() }}</p>
        @if (auth.notice()) { <p class="notice" role="status">{{ auth.notice() | tx }}</p> }
        <ui-input label="Login" name="login" autocomplete="username" [(value)]="login" [error]="shown()['login'] ?? ''" />
        <ui-input label="Password" type="password" name="password" autocomplete="current-password" [(value)]="password" [error]="shown()['password'] ?? error()" />
        <button ui-button variant="primary" size="lg" [block]="true" [loading]="busy()" type="submit">{{ 'Sign in' | tx }}</button>
        <p class="demo">Demo data is synthetic. Demo password comes from the server's <code>KLX_DEMO_PASSWORD</code> setting.</p>
      </form>
    </main>
  `,
  styles: `
    .wrap { min-height: 100dvh; display: grid; place-items: center; padding: 24px; }
    .card { width: min(440px, 100%); display: flex; flex-direction: column; gap: 14px; padding: 28px; background: var(--paper);
      border: 1px solid var(--line); border-radius: var(--r-panel); box-shadow: var(--shadow-pop); }
    h1 { font-size: 28px; } .sub, .hint, .demo { color: var(--ink-2); font-size: 14px; } .hint { color: var(--ink-3); margin-top: -6px; }
    .demo { font-size: 12.5px; color: var(--ink-3); }
    .notice { padding: 10px 12px; border-radius: 10px; background: var(--warning-soft, var(--surface-2)); border: 1px solid var(--warning); color: var(--ink); font-size: 14px; }
  `,
})
export class Login {
  protected readonly auth = inject(Auth);
  private readonly router = inject(Router);
  protected readonly roles = DEMO.map((d) => ({ value: d.role, label: d.label }));
  protected readonly role = signal<Role>('EMPLOYEE');
  protected readonly login = signal(DEMO[0].login);
  protected readonly password = signal('');
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly attempted = signal(false);
  protected readonly shown = computed<Record<string, string>>(() => (this.attempted() ? validateLogin(this.login(), this.password()) : {}));
  protected hint() { return DEMO.find((d) => d.role === this.role())!.hint; }
  protected pick(r: Role): void { this.role.set(r); this.login.set(DEMO.find((d) => d.role === r)!.login); }
  protected submit(): void {
    this.attempted.set(true);
    if (Object.keys(validateLogin(this.login(), this.password())).length) return;      // blocked until valid
    this.busy.set(true); this.error.set('');
    this.auth.login(this.login(), this.password(), this.role()).subscribe({
      next: (r) => { this.busy.set(false); this.auth.notice.set(''); this.router.navigateByUrl(ROLE_HOME[r.role]); },
      error: (e) => { this.busy.set(false); this.error.set(toProblem(e).detail); },
    });
  }
}
