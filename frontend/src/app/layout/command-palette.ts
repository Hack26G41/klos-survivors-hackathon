import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, effect, inject, input, model, signal, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { Api } from '../core/api';
import { Auth, ROLE_PREFIX } from '../core/auth';
import { I18n } from '../core/i18n.service';
import { Icon, Modal } from '../ui';

export interface PaletteItem { group: 'Pages' | 'Courses' | 'People'; label: string; hint?: string; link: string; query?: Record<string, string> }
interface Remote { courses: { id: string; title: string; provider: string; active: boolean; suspended: boolean }[]; people: { id: string; name: string; email: string; businessUnit: string }[] }

/**
 * Global search (Ctrl/Cmd+K). Pages come from the current role's navigation; courses and people come from /search, which applies
 * the same visibility rules as the screens (people only for Manager and Training, and only inside their scope).
 * Combobox pattern: focus stays in the input, arrow keys move the highlighted option, Enter opens it, Esc closes.
 */
@Component({
  selector: 'app-command-palette',
  imports: [Modal, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-modal [(open)]="open" heading="Search" width="620px">
      <div class="box">
        <ui-icon name="search" [size]="18" />
        <input #inp type="text" role="combobox" aria-autocomplete="list" aria-controls="cp-list" autocomplete="off" spellcheck="false"
          [attr.aria-expanded]="items().length > 0" [attr.aria-activedescendant]="items().length ? 'cp-' + active() : null"
          [attr.aria-label]="tx('Search pages, courses and people')" [placeholder]="tx('Search pages, courses and people')"
          [value]="q()" (input)="onInput($any($event.target).value)" (keydown)="onKey($event)" />
      </div>
      <ul id="cp-list" role="listbox" [attr.aria-label]="tx('Results')">
        @for (it of items(); track $index) {
          @if ($index === 0 || items()[$index - 1].group !== it.group) { <li role="presentation" class="grp">{{ tx(it.group) }}</li> }
          <li role="option" [id]="'cp-' + $index" [attr.aria-selected]="$index === active()" [class.on]="$index === active()" (click)="go(it)" (mousemove)="active.set($index)">
            <span class="lab">{{ it.label }}</span>@if (it.hint) { <span class="hint">{{ it.hint }}</span> }
          </li>
        }
      </ul>
      @if (q().trim().length >= 2 && !items().length && !loading()) { <p class="none">{{ tx('No matches.') }}</p> }
      <p class="visually-hidden" role="status" aria-live="polite">{{ status() }}</p>
      <p class="keys">{{ tx('↑ ↓ to move · Enter to open · Esc to close') }}</p>
    </ui-modal>
  `,
  styles: `
    .box { display: flex; align-items: center; gap: 10px; padding: 0 12px; border: 1px solid var(--line); border-radius: 12px; background: var(--surface); }
    .box:focus-within { box-shadow: var(--focus-ring); border-color: var(--brand); }
    input { flex: 1; height: 44px; border: 0; background: transparent; color: var(--ink); font: inherit; outline: none; }
    ul { list-style: none; margin: 10px 0 0; padding: 0; max-height: 50vh; overflow: auto; }
    .grp { padding: 8px 10px 4px; font-size: 12px; font-weight: 700; color: var(--ink-3); text-transform: uppercase; letter-spacing: .04em; }
    [role=option] { display: flex; justify-content: space-between; gap: 12px; padding: 9px 10px; border-radius: 8px; cursor: pointer; }
    [role=option].on { background: var(--brand-softer); box-shadow: inset 0 0 0 1px var(--line); }
    .hint { color: var(--ink-3); font-size: 13px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .none, .keys { margin: 10px 4px 0; color: var(--ink-3); font-size: 13px; }
  `,
})
export class CommandPalette {
  protected readonly tx = inject(I18n).tx;
  private readonly api = inject(Api); private readonly auth = inject(Auth); private readonly router = inject(Router);
  readonly open = model(false);
  /** The current role's pages (label + route), supplied by the shell. */
  readonly pages = input<{ label: string; link: string }[]>([]);
  protected readonly q = signal('');
  protected readonly active = signal(0);
  protected readonly loading = signal(false);
  private readonly remote = signal<Remote>({ courses: [], people: [] });
  private readonly terms = new Subject<string>();
  private readonly inp = viewChild<ElementRef<HTMLInputElement>>('inp');

  protected readonly items = computed<PaletteItem[]>(() => {
    const n = this.q().trim().toLowerCase();
    if (!n) return [];
    const role = this.auth.role(); const prefix = role ? ROLE_PREFIX[role] : '';
    const pages = this.pages().filter((p) => this.tx(p.label).toLowerCase().includes(n) || p.label.toLowerCase().includes(n)).map<PaletteItem>((p) => ({ group: 'Pages', label: this.tx(p.label), link: p.link }));
    const r = this.remote();
    const courseLink = role === 'MANAGER' ? `/${prefix}/recommendations` : `/${prefix}/catalogue`;
    const courses = r.courses.map<PaletteItem>((c) => ({ group: 'Courses', label: c.title, hint: c.provider + (c.suspended ? ' · ' + this.tx('Suspended') : c.active ? '' : ' · ' + this.tx('Inactive')),
      link: courseLink, query: role === 'MANAGER' ? undefined : { q: c.title } }));
    const people = r.people.map<PaletteItem>((p) => ({ group: 'People', label: p.name, hint: p.businessUnit, link: role === 'MANAGER' ? `/${prefix}/reports` : `/${prefix}/employees`, query: { q: p.name } }));
    return [...pages, ...courses, ...people];
  });
  protected readonly status = computed(() => (this.q().trim() ? this.tx('{n} results', { n: this.items().length }) : ''));

  constructor() {
    effect(() => { if (this.open()) { this.q.set(''); this.remote.set({ courses: [], people: [] }); this.active.set(0); setTimeout(() => this.inp()?.nativeElement.focus(), 30); } });
    const sub = this.terms.pipe(debounceTime(200),
      switchMap((t) => { if (t.length < 2 || this.auth.role() === 'FINANCE') { this.loading.set(false); return of<Remote>({ courses: [], people: [] }); }
        this.loading.set(true); return this.api.get<Remote>('/search', { q: t }).pipe(catchError(() => of<Remote>({ courses: [], people: [] }))); }))
      .subscribe((r) => { this.remote.set(r); this.loading.set(false); this.active.set(0); });
    inject(DestroyRef).onDestroy(() => sub.unsubscribe());
  }
  protected onInput(v: string): void { this.q.set(v); this.active.set(0); this.terms.next(v.trim()); }
  protected onKey(e: KeyboardEvent): void {
    const n = this.items().length;
    if (e.key === 'ArrowDown') { e.preventDefault(); if (n) this.active.set((this.active() + 1) % n); this.scroll(); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); if (n) this.active.set((this.active() - 1 + n) % n); this.scroll(); }
    else if (e.key === 'Enter') { e.preventDefault(); const it = this.items()[this.active()]; if (it) this.go(it); }
  }
  private scroll(): void { setTimeout(() => document.getElementById('cp-' + this.active())?.scrollIntoView({ block: 'nearest' })); }
  protected go(it: PaletteItem): void { this.open.set(false); void this.router.navigate([it.link], { queryParams: it.query }); }
}
