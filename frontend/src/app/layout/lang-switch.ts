import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { I18n, LANGS } from '../core/i18n.service';
import { Button, Icon, Tooltip } from '../ui';

/** Quick language toggle (EN ⇄ PT) for top bars. The full picker is in Settings. */
@Component({
  selector: 'app-lang-switch',
  imports: [Button, Icon, Tooltip],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button ui-button variant="ghost" class="lang" (click)="i18n.toggle()" [uiTooltip]="label()" [attr.aria-label]="label()">
      <ui-icon name="globe" [size]="17" />
      <span class="code" aria-hidden="true">{{ current().short }}</span>
    </button>
  `,
  styles: `
    .lang { --_px: 10px; gap: 6px; }
    .code { font-size: 13px; font-weight: 700; letter-spacing: .02em; }
  `,
})
export class LangSwitch {
  protected readonly i18n = inject(I18n);
  protected readonly current = computed(() => LANGS.find((l) => l.value === this.i18n.lang()) ?? LANGS[0]);
  protected readonly label = computed(() => {
    const i = LANGS.findIndex((l) => l.value === this.i18n.lang());
    const next = LANGS[(i + 1) % LANGS.length];
    return this.i18n.t('lang.switchTo', { lang: next.label });
  });
}
