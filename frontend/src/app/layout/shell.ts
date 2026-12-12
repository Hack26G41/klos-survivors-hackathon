import { Tx } from '../core/tx.pipe';
import { I18n, LANGS } from '../core/i18n.service';
import { PageTitle } from '../core/page-title';
import { ChangeDetectionStrategy, Component, computed, effect, inject, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { DatePipe } from '@angular/common';
import { filter } from 'rxjs';
import { Api, PageOf } from '../core/api';
import { Auth, Role, ROLE_PREFIX } from '../core/auth';
import { noticeLink } from '../core/notice-link';
import { ThemeService } from '../core/theme.service';
import { Avatar, Badge, Button, Icon, IconName, Select, Switch, Tooltip } from '../ui';
import { BrandMark } from './brand-mark';
import { CommandPalette } from './command-palette';
import { SessionWarning } from './session-warning';

interface NavItem { path: string; label: string; icon: IconName }
interface Notice { id: string; title: string; body?: string | null; type: string; createdAt: string; readAt: string | null; resourceType: string | null; resourceId: string | null }

const NAV: Record<Role, [string, string, IconName][]> = {
  EMPLOYEE: [['dashboard', 'Dashboard', 'dashboard'], ['training', 'My training', 'history'], ['recommendations', 'Recommendations', 'spark'],
    ['plan', 'My plan', 'list'], ['calendar', 'Calendar', 'calendar'], ['catalogue', 'Catalogue', 'layers'], ['requests', 'Requests', 'file'], ['certifications', 'Certifications', 'shield'],
    ['paths', 'Learning paths', 'graph'], ['career', 'Career path', 'arrowUp'], ['access', 'Platform access', 'globe'], ['assistant', 'Assistant', 'bot']],
  MANAGER: [['dashboard', 'Dashboard', 'dashboard'], ['reports', 'My team', 'users'], ['assignments', 'Assignments', 'list'],
    ['recommendations', 'Recommend', 'spark'], ['approvals', 'Approvals', 'checkCircle'], ['delegations', 'Delegate approvals', 'user'], ['heatmap', 'Team heatmap', 'components'],
    ['compliance', 'Compliance', 'shield'], ['trends', 'Compliance trend', 'graph'], ['analytics', 'Analytics', 'graph'], ['skills', 'Team skills', 'brain'], ['onboarding', 'Onboarding', 'user'], ['assistant', 'Assistant', 'bot']],
  TRAINING: [['executive', 'Executive view', 'dashboard'], ['skills', 'Skills and workforce', 'brain'], ['onboarding', 'Onboarding', 'user'], ['employees', 'Employees', 'users'], ['imports', 'Imports', 'upload'],
    ['ifcam', 'IFCAM sync', 'refresh'], ['catalogue', 'Catalogue', 'layers'], ['assignments', 'Assignments', 'list'],
    ['compliance', 'Compliance', 'shield'], ['certifications', 'Certifications', 'file'], ['paths', 'Learning paths', 'graph'],
    ['approvals', 'Approvals', 'checkCircle'], ['heatmap', 'Team heatmap', 'components'], ['trends', 'Compliance trend', 'graph'], ['budget', 'Budget', 'database'], ['reports', 'Reports', 'database'], ['configuration', 'Configuration', 'settings'],
    ['audit', 'Audit', 'history'], ['assistant', 'Assistant', 'bot']],
  FINANCE: [['approvals', 'Approvals', 'checkCircle'], ['budget', 'Budget', 'database'], ['history', 'History', 'history'], ['assistant', 'Assistant', 'bot']],
};

@Component({
  selector: 'app-shell',
  imports: [Tx, RouterOutlet, RouterLink, RouterLinkActive, Icon, Button, Avatar, Badge, BrandMark, Tooltip, Select, DatePipe, CommandPalette, SessionWarning, Switch],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'navOpen.set(false); bellOpen.set(false)', '(document:keydown)': 'onKey($event)' },
  template: `
    <a class="skip" href="#main">{{ 'Skip to content' | tx }}</a>
    <aside class="rail" [class.open]="navOpen()" id="app-nav" [attr.aria-label]="tx('Main')">
      <div class="rail__brand">
        <a routerLink="/" class="brand-link" [attr.aria-label]="tx('Home')"><app-brand-mark /></a>
        <button ui-button variant="ghost" size="sm" [iconOnly]="true" class="rail__close" [attr.aria-label]="tx('Close menu')" (click)="navOpen.set(false)"><ui-icon name="close" /></button>
      </div>
      <nav class="rail__nav">
        @for (n of nav(); track n.path) {
          <a [routerLink]="n.path" routerLinkActive="active" ariaCurrentWhenActive="page" class="nav-item"><ui-icon [name]="n.icon" [size]="18" />{{ tx(n.label) }}</a>
        }
      </nav>
      <div class="rail__foot">
        <ui-avatar [name]="auth.user()?.name ?? ''" [size]="34" />
        <div class="me"><span class="me-name">{{ auth.user()?.name }}</span><span class="me-mail">{{ auth.user()?.businessUnit }}</span></div>
      </div>
    </aside>
    @if (navOpen()) { <div class="scrim" (click)="navOpen.set(false)" aria-hidden="true"></div> }

    <div class="main-col">
      <header class="topbar">
        <button ui-button variant="ghost" [iconOnly]="true" class="menu-btn" [attr.aria-label]="tx('Open menu')" aria-controls="app-nav" [attr.aria-expanded]="navOpen()" (click)="navOpen.set(true)"><ui-icon name="menu" /></button>
        <ui-badge tone="brand">{{ tx(roleLabel()) }}</ui-badge>
        <div class="top-actions tips-end">
          @if ((auth.roles().length) > 1) {
            <ui-select label="" [options]="roleOptions()" [value]="auth.role() ?? ''" (valueChange)="switchTo($event)" [aria-label]="tx('Switch role')" />
          }
          <ui-select class="lang" label="" [options]="langOptions" [value]="i18n.lang()" (valueChange)="i18n.set($any($event))" [aria-label]="tx('Language')" />
          <button ui-button variant="ghost" [iconOnly]="true" (click)="theme.toggleDark()" [uiTooltip]="tx(theme.isDark() ? 'Light mode' : 'Dark mode')" [attr.aria-label]="tx(theme.isDark() ? 'Light mode' : 'Dark mode')">
            <ui-icon [name]="theme.isDark() ? 'sun' : 'moon'" />
          </button>
          <button ui-button variant="ghost" [iconOnly]="true" class="search-btn" aria-keyshortcuts="Control+K Meta+K" [attr.aria-label]="tx('Search')" aria-haspopup="dialog" [uiTooltip]="tx('Search') + ' (Ctrl+K)'" (click)="searchOpen.set(true)"><ui-icon name="search" /></button>
          <button ui-button variant="ghost" [iconOnly]="true" class="bell" [attr.aria-label]="tx('Notifications') + (unread() > 0 ? ', ' + tx('{n} unread', { n: unread() }) : '')" aria-haspopup="true" [attr.aria-expanded]="bellOpen()" (click)="toggleBell()">
            <ui-icon name="bell" />@if (unread() > 0) { <span class="bell-count" aria-hidden="true">{{ unread() }}</span> }
          </button>
          <button ui-button variant="soft" size="sm" (click)="auth.logout()">{{ 'Sign out' | tx }}</button>
        </div>
        @if (bellOpen()) {
          <section class="drop" [attr.aria-label]="tx('Notifications')">
            <header>
              <strong>{{ tx('Notifications') }}</strong>
              <button ui-button size="sm" variant="ghost" type="button" [disabled]="unread() === 0" (click)="readAll()">{{ tx('Mark all as read') }}</button>
            </header>
            @for (n of notices(); track n.id) {
              <button class="notice" [class.unread]="!n.readAt" (click)="open(n)">
                <span>{{ n.title }}</span>
                @if (n.body) { <span class="nbody">{{ n.body }}</span> }
                <small>{{ n.createdAt | date: 'yyyy-MM-dd HH:mm' }}@if (link(n)) { · {{ tx('Open') }} }</small>
              </button>
            } @empty { <p class="none">{{ tx('No notifications.') }}</p> }
            <footer><ui-switch [label]="tx('Email and Teams reminders')" [hint]="tx('Overdue-deadline reminders are always sent.')" [value]="!optOut()" (valueChange)="setOptOut(!$event)" /></footer>
          </section>
        }
      </header>
      <div class="visually-hidden" role="status" aria-live="polite" aria-atomic="true">{{ announce() }}</div>
      <main id="main" tabindex="-1"><router-outlet /></main>
    </div>
    <app-command-palette [(open)]="searchOpen" [pages]="pages()" />
    <app-session-warning />
  `,
  styles: `
    :host { display: grid; grid-template-columns: var(--rail-w) 1fr; min-height: 100dvh; }
    .skip { position: absolute; left: 12px; top: -48px; z-index: 100; padding: 8px 14px; border-radius: 8px; background: var(--brand); color: var(--on-brand); font-weight: 600; }
    .skip:focus { top: 12px; }
    .rail { position: sticky; top: 0; height: 100dvh; overflow-y: auto; display: flex; flex-direction: column; gap: 16px; padding: 18px 14px 14px; background: var(--surface); border-right: 1px solid var(--line); }
    .rail__brand { display: flex; align-items: center; justify-content: space-between; padding: 2px 8px 6px; }
    .brand-link { color: var(--ink); text-decoration: none; border-radius: 10px; }
    .rail__close { display: none; }
    .rail__nav { display: flex; flex-direction: column; gap: 2px; }
    .nav-item { display: flex; align-items: center; gap: 12px; height: 38px; padding: 0 12px; border-radius: 10px; color: var(--ink-2); text-decoration: none; font-weight: 550; font-size: 14.5px; transition: background-color var(--t-fast) var(--ease), color var(--t-fast) var(--ease); }
    .nav-item:hover { background: var(--surface-2); color: var(--ink); }
    .nav-item:focus-visible { outline: none; box-shadow: var(--focus-ring); }
    .nav-item.active { background: var(--paper); color: var(--brand-text); box-shadow: inset 0 0 0 1px var(--line); }
    .rail__foot { margin-top: auto; display: flex; align-items: center; gap: 10px; padding: 14px 8px 4px; border-top: 1px solid var(--line); }
    .me { display: flex; flex-direction: column; min-width: 0; } .me-name { font-weight: 650; font-size: 14px; } .me-mail { font-size: 12.5px; color: var(--ink-3); }
    .main-col { min-width: 0; display: flex; flex-direction: column; }
    .topbar { position: sticky; top: 0; z-index: 20; height: var(--topbar-h); display: flex; align-items: center; gap: 12px; padding: 0 clamp(12px, 3vw, 32px); background: color-mix(in oklab, var(--paper) 86%, transparent); backdrop-filter: saturate(1.4) blur(10px); border-bottom: 1px solid var(--line); }
    .menu-btn { display: none; }
    .top-actions { margin-left: auto; display: flex; align-items: center; gap: 6px; }
    .bell { position: relative; }
    .bell-count { position: absolute; top: 4px; right: 3px; min-width: 18px; height: 18px; padding: 0 4px; border-radius: 9px; background: var(--danger); color: var(--on-danger, #fff); font-size: 11px; font-weight: 700; display: grid; place-items: center; }
    .drop { position: absolute; right: clamp(12px, 3vw, 32px); top: calc(var(--topbar-h) - 6px); width: min(380px, 92vw); max-height: 70vh; overflow: auto; background: var(--paper); border: 1px solid var(--line); border-radius: 14px; box-shadow: var(--shadow-pop); }
    .drop header { display: flex; align-items: center; justify-content: space-between; padding: 8px 12px 8px 16px; border-bottom: 1px solid var(--line); }
    .drop footer { padding: 12px 16px; }
    .nbody { font-weight: 400; color: var(--ink-2); font-size: 13.5px; }
    .notice { display: flex; flex-direction: column; gap: 2px; width: 100%; text-align: left; padding: 10px 16px; border: 0; border-bottom: 1px solid var(--line); background: none; cursor: pointer; color: var(--ink); }
    .notice.unread { background: var(--brand-softer); font-weight: 600; } .notice small { color: var(--ink-3); font-weight: 400; } .none { padding: 16px; color: var(--ink-3); }
    main { flex: 1; min-width: 0; outline: none; display: flex; flex-direction: column; }
    .scrim { display: none; }
    @media (max-width: 900px) {
      :host { grid-template-columns: 1fr; }
      .rail { position: fixed; z-index: 60; left: 0; top: 0; width: min(300px, 86vw); transform: translateX(-102%); transition: transform var(--t-med) var(--ease); box-shadow: var(--shadow-pop); visibility: hidden; }
      .rail.open { transform: none; visibility: visible; } .rail__close { display: inline-flex; }
      .scrim { display: block; position: fixed; inset: 0; z-index: 50; background: color-mix(in oklab, #04102a 40%, transparent); }
      .menu-btn { display: inline-flex; }
    }
  `,
})
export class Shell {
  protected readonly i18n = inject(I18n);
  protected readonly tx = this.i18n.tx;
  protected readonly langOptions = LANGS.map((l) => ({ value: l.value, label: l.label }));
  /** Announced politely after each navigation so screen-reader users hear the new page. */
  protected readonly announce = inject(PageTitle).current;
  protected readonly auth = inject(Auth);
  protected readonly theme = inject(ThemeService);
  private readonly api = inject(Api);
  protected readonly navOpen = signal(false);
  protected readonly bellOpen = signal(false);
  protected readonly searchOpen = signal(false);
  protected readonly pages = computed(() => this.nav().map((n) => ({ label: n.label, link: n.path })));
  /** Ctrl/Cmd+K opens the global search from anywhere; the browser's own shortcut for it is suppressed. */
  protected onKey(e: KeyboardEvent): void {
    if ((e.ctrlKey || e.metaKey) && !e.altKey && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      // On the Assistant page the same shortcut focuses the composer (the global search stays one click away in the top bar).
      const composer = document.querySelector<HTMLElement>('[data-assistant-composer]');
      if (composer) { composer.focus(); return; }
      this.searchOpen.set(true);
    }
  }
  protected readonly notices = signal<Notice[]>([]);
  protected readonly unread = computed(() => this.notices().filter((n) => !n.readAt).length);
  protected readonly nav = computed<NavItem[]>(() => {
    const r = this.auth.role();
    return r ? NAV[r].map(([p, label, icon]) => ({ path: `/${ROLE_PREFIX[r]}/${p}`, label, icon })) : [];
  });
  protected readonly roleLabel = computed(() => (this.auth.role() ?? '').toLowerCase().replace(/^\w/, (c) => c.toUpperCase()));
  protected readonly roleOptions = computed(() => this.auth.roles().map((r) => ({ value: r, label: this.tx(r.charAt(0) + r.slice(1).toLowerCase()) })));

  constructor() {
    inject(Router).events.pipe(filter((e) => e instanceof NavigationEnd)).subscribe(() => { this.navOpen.set(false); this.bellOpen.set(false); });
    effect(() => { if (this.auth.token()) { this.loadNotices(); } });
  }
  protected readonly optOut = signal(false);
  private readonly router = inject(Router);
  private loadNotices(): void {
    this.api.get<{ items: Notice[] }>('/notifications', { size: 20 }).subscribe({ next: (r) => this.notices.set(r.items), error: () => this.notices.set([]) });
  }
  protected toggleBell(): void {
    this.bellOpen.update((v) => !v);
    if (this.bellOpen()) { this.loadNotices(); this.api.get<{ emailOptOut: boolean }>('/notifications/preferences').subscribe({ next: (p) => this.optOut.set(p.emailOptOut), error: () => undefined }); }
  }
  protected link(n: Notice): string[] | null { return noticeLink(n.type, n.resourceType, n.resourceId, this.auth.role()); }
  /** Marks the notification read and goes to the item it is about. */
  protected open(n: Notice): void {
    const go = (): void => { const l = this.link(n); if (l) { this.bellOpen.set(false); void this.router.navigate(l); } };
    if (n.readAt) { go(); return; }
    this.api.post(`/notifications/${n.id}/read`).subscribe({ next: () => { this.loadNotices(); go(); }, error: go });
  }
  protected readAll(): void { this.api.post('/notifications/read-all').subscribe(() => this.loadNotices()); }
  protected setOptOut(v: boolean): void {
    this.optOut.set(v);
    this.api.put('/notifications/preferences', { emailOptOut: v }).subscribe({ error: () => this.optOut.set(!v) });
  }
  protected switchTo(r: string): void {
    if (r && r !== this.auth.role()) this.auth.switchRole(r as Role).subscribe();
  }
}
void ({} as PageOf<unknown>);
