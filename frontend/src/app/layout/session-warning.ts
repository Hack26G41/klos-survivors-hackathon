import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, effect, untracked } from '@angular/core';
import { Auth } from '../core/auth';
import { I18n } from '../core/i18n.service';
import { SNOOZE_SECONDS, mmss, sessionPhase } from '../core/session';
import { toProblem } from '../core/api';
import { Button, Modal, ToastService } from '../ui';

/**
 * Warns shortly before the session ends and offers "Stay signed in". Ignoring it is safe: at zero the user is signed out
 * and told why on the login page. The countdown is visual only; the dialog itself is announced once when it opens.
 */
@Component({
  selector: 'app-session-warning',
  imports: [Modal, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-modal [open]="open()" (openChange)="onOpenChange($event)" heading="Your session is about to expire"
      [description]="tx('For your security you will be signed out soon. Stay signed in to keep working.')" width="440px">
      <p class="count" aria-hidden="true">{{ left() }}</p>
      @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
      <div footer>
        <button ui-button variant="ghost" type="button" (click)="signOut()">{{ tx('Sign out') }}</button>
        <button ui-button variant="primary" type="button" [loading]="busy()" [disabled]="capped()" (click)="stay()">{{ tx('Stay signed in') }}</button>
      </div>
    </ui-modal>
  `,
  styles: `.count { font-size: 40px; font-weight: 700; text-align: center; font-variant-numeric: tabular-nums; margin: 4px 0; } .err { color: var(--danger); text-align: center; }`,
})
export class SessionWarning {
  protected readonly tx = inject(I18n).tx;
  private readonly auth = inject(Auth);
  private readonly toast = inject(ToastService);
  private readonly now = signal(Date.now());
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly capped = signal(false);
  private snoozedUntil = 0;
  private readonly state = computed(() => sessionPhase(this.auth.sessionExpiresAt(), this.now()));
  protected readonly left = computed(() => mmss(this.state().remaining));

  constructor() {
    const id = setInterval(() => this.now.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(id));
    effect(() => {
      const { phase } = this.state(); const t = this.now();
      untracked(() => {
        if (!this.auth.loggedIn()) { this.open.set(false); return; }
        if (phase === 'expired') { this.open.set(false); void this.expireIfReallyOver(); }
        else if (phase === 'warn') { if (!this.open() && t >= this.snoozedUntil) this.open.set(true); }
        else this.open.set(false);
      });
    });
  }
  private checking = false;
  /** Signs out only if the server agrees the session is over; otherwise the refreshed deadline is adopted (another tab extended it). */
  private async expireIfReallyOver(): Promise<void> {
    if (this.checking) return;
    this.checking = true;
    try { if (!(await this.auth.stillValid())) this.auth.expire(); } finally { this.checking = false; }
  }
  protected onOpenChange(o: boolean): void {
    if (!o && this.open()) this.snoozedUntil = Date.now() + SNOOZE_SECONDS * 1000;   // dismissed without choosing: ask again shortly
    this.open.set(o);
  }
  protected stay(): void {
    this.busy.set(true); this.error.set('');
    const before = this.auth.sessionExpiresAt() ?? 0;
    this.auth.extend().subscribe({
      next: (r) => {
        this.busy.set(false);
        const gained = (this.auth.sessionExpiresAt() ?? 0) - before;
        if (gained < 60_000) {            // at the absolute cap: say so instead of closing and reopening in a loop
          const at = new Date(this.auth.sessionExpiresAt() ?? Date.now());
          this.error.set(this.tx('The maximum session length has been reached. You will be signed out at {time}.', { time: at.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) }));
          this.capped.set(true);
          return;
        }
        this.open.set(false); this.toast.show({ title: 'Session extended', tone: 'success' });
        void r;
      },
      error: (e) => { this.busy.set(false); this.error.set(toProblem(e).detail); },
    });
  }
  protected signOut(): void { this.open.set(false); this.auth.logout(); }
}
