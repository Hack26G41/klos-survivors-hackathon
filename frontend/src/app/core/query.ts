import { DestroyRef, effect, inject, signal, untracked } from '@angular/core';
import { Observable, Subscription } from 'rxjs';
import { Problem, toProblem } from './api';
import { Auth } from './auth';

/**
 * Cancellable read with loading/error state. Re-runs when `deps` signals change (call `reload()` for manual refresh).
 * A new run unsubscribes the previous request, and a role switch (Auth.epoch) clears the held data.
 */
export class Query<T> {
  readonly data = signal<T | null>(null);
  readonly loading = signal(false);
  readonly error = signal<Problem | null>(null);
  private sub?: Subscription;
  private readonly tick = signal(0);

  constructor(private readonly loader: () => Observable<T>) {
    const destroy = inject(DestroyRef);
    const auth = inject(Auth);
    let epoch = auth.epoch();
    effect(() => {
      this.tick();
      const e = auth.epoch();
      const obs = this.loader();   // signals read here (filters, page) are tracked, so a change re-runs the query
      untracked(() => {
        if (e !== epoch) { this.data.set(null); epoch = e; }
        this.run(obs);
      });
    });
    destroy.onDestroy(() => this.sub?.unsubscribe());
  }

  private run(obs: Observable<T>): void {
    this.sub?.unsubscribe();
    this.loading.set(true); this.error.set(null);
    this.sub = obs.subscribe({
      next: (v) => { this.data.set(v); this.loading.set(false); },
      error: (e) => { this.error.set(toProblem(e)); this.loading.set(false); },
    });
  }
  reload(): void { this.tick.update((n) => n + 1); }
}
