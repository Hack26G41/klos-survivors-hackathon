import { Injectable, effect, inject, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';
import { I18n } from './i18n.service';

export const APP_NAME = 'KLX Learning Hub';

/** Keeps document.title as "<Page> - KLX Learning Hub", in the active language, and exposes it for the live region. */
@Injectable({ providedIn: 'root' })
export class PageTitle extends TitleStrategy {
  private readonly doc = inject(Title);
  private readonly i18n = inject(I18n);
  private readonly key = signal<string | undefined>(undefined);   // plain state, read only inside apply()
  readonly current = signal('');

  constructor() {
    super();
    // Re-translate the title when the language changes (the effect also covers the first render).
    effect(() => { this.i18n.lang(); this.apply(); });
  }

  private apply(): void {
    const k = this.key();
    const text = k ? `${this.i18n.tx(k)} - ${APP_NAME}` : APP_NAME;
    this.doc.setTitle(text);
    this.current.set(k ? this.i18n.tx(k) : '');
  }

  override updateTitle(snapshot: RouterStateSnapshot): void {
    this.key.set(this.buildTitle(snapshot));
    this.apply();      // set immediately; do not wait for an effect flush
  }
}
