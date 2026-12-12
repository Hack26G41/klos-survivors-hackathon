import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Problem, toProblem } from './api';
import { ToastService } from '../ui';

/** Runs a mutation, toasts the outcome (including server error code), and calls `done` on success. */
@Injectable({ providedIn: 'root' })
export class Act {
  private readonly toast = inject(ToastService);
  run<T>(obs: Observable<T>, ok: string, done?: (r: T) => void, fail?: (msg: string, problem: Problem) => void): void {
    obs.subscribe({
      next: (r) => { this.toast.show({ title: ok, tone: 'success' }); done?.(r); },
      error: (e) => {
        const p = toProblem(e);
        const fe = p.fieldErrors ? ' ' + Object.entries(p.fieldErrors).map(([k, v]) => `${k}: ${v}`).join('; ') : '';
        this.toast.show({ title: p.code, text: p.detail + fe, tone: 'danger', duration: 8000 });
        fail?.(p.detail + fe, p);
      },
    });
  }
}
export const idemKey = (): Record<string, string> => ({ 'Idempotency-Key': crypto.randomUUID() });
