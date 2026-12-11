import { Pipe, PipeTransform, inject } from '@angular/core';
import { I18n, TParams } from './i18n.service';

/** {{ 'Save' | tx }} or {{ 'Show all {n}' | tx: { n: total } }}. Impure on purpose: it must re-run when the language signal changes. */
@Pipe({ name: 'tx', pure: false })
export class Tx implements PipeTransform {
  private readonly i18n = inject(I18n);
  transform(text: string | null | undefined, params?: TParams): string { return this.i18n.tx(text ?? '', params); }
}
