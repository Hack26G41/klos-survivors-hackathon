import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Problem, toProblem } from './api';
import { humanizeCode } from './validators';
import { ToastService } from '../ui';

/** Runs a mutation and toasts the outcome in plain language (never a raw error code). `fail` receives the problem so forms can show field errors. */
@Injectable({ providedIn: 'root' })
export class Act {
  private readonly toast = inject(ToastService);
  run<T>(obs: Observable<T>, ok: string, done?: (r: T) => void, fail?: (msg: string, problem: Problem) => void): void {
    obs.subscribe({
      next: (r) => { this.toast.show({ title: ok, tone: 'success' }); done?.(r); },
      error: (e) => {
        const p = toProblem(e);
        const msg = humanizeCode(p.code, p.detail);
        const hasFields = p.fieldErrors && Object.keys(p.fieldErrors).length > 0;
        this.toast.show({ title: hasFields ? 'Please check the highlighted fields' : msg, text: hasFields ? msg : undefined, tone: 'danger', duration: 8000 });
        fail?.(msg, p);
      },
    });
  }
}
export const idemKey = (): Record<string, string> => ({ 'Idempotency-Key': crypto.randomUUID() });
