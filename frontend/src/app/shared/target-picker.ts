import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, signal, untracked } from '@angular/core';
import { Observable, Subject, debounceTime, of, switchMap, catchError } from 'rxjs';
import { Api, PageOf } from '../core/api';
import { I18n } from '../core/i18n.service';
import { Input, Segmented } from '../ui';

export interface TargetItem { value: string; label: string; hint?: string }
export interface TargetSelection { kind: 'EMPLOYEE' | 'BU' | 'DEPARTMENT' | 'ROLE'; items: TargetItem[] }

/** Typed target picker: choose what to target (People, Business unit, Team, Role), then search and select chips. */
@Component({
  selector: 'app-target-picker',
  imports: [Input, Segmented],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <fieldset class="tp">
      <legend>{{ tx('Assign to') }}</legend>
      @if (kinds().length > 1) { <ui-segmented [label]="tx('Target kind')" [options]="kindOptions()" [value]="selection().kind" (valueChange)="setKind($any($event))" /> }
      <ui-input [label]="tx('Search')" icon="search" type="search" [(value)]="term" [placeholder]="placeholder()" [error]="error()" />
      @if (results().length) {
        <ul class="res" role="listbox" [attr.aria-label]="tx('Matches')">
          @for (r of results(); track r.value) {
            <li role="option" [attr.aria-selected]="has(r.value)"><button type="button" (click)="add(r)" [disabled]="has(r.value)"><span>{{ r.label }}</span>@if (r.hint) { <small>{{ r.hint }}</small> }</button></li>
          }
        </ul>
      } @else if (term().trim().length >= 2 && !loading()) { <p class="none">{{ tx('No match for “{q}”.', { q: term() }) }}</p> }
      @if (selection().items.length) {
        <ul class="chips" [attr.aria-label]="tx('Selected')">
          @for (i of selection().items; track i.value) {
            <li class="chip">{{ i.label }}<button type="button" [attr.aria-label]="tx('Remove {name}', { name: i.label })" (click)="remove(i.value)">×</button></li>
          }
        </ul>
      }
    </fieldset>
  `,
  styles: `
    .tp { border: 0; padding: 0; margin: 0; display: grid; gap: 10px; min-width: 0; } legend { font-weight: 600; font-size: 13.5px; padding: 0; margin-bottom: 4px; }
    .res { list-style: none; padding: 0; margin: 0; border: 1px solid var(--line); border-radius: 12px; max-height: 190px; overflow: auto; }
    .res button { display: flex; justify-content: space-between; gap: 12px; width: 100%; padding: 8px 12px; border: 0; border-bottom: 1px solid var(--line); background: var(--paper); color: var(--ink); text-align: left; cursor: pointer; }
    .res button:hover:not(:disabled), .res button:focus-visible { background: var(--brand-softer); outline: none; } .res button:disabled { opacity: .5; cursor: default; }
    small { color: var(--ink-3); } .none { color: var(--ink-3); font-size: 13.5px; margin: 0; }
    .chips { list-style: none; padding: 0; margin: 0; display: flex; flex-wrap: wrap; gap: 6px; }
    .chip { display: inline-flex; align-items: center; gap: 6px; padding: 3px 4px 3px 10px; border-radius: 999px; background: var(--brand-soft); color: var(--brand-text); font-size: 13px; font-weight: 600; }
    .chip button { border: 0; background: transparent; color: inherit; cursor: pointer; font-size: 16px; line-height: 1; padding: 2px 6px; border-radius: 999px; } .chip button:focus-visible { outline: 2px solid var(--brand); }
  `,
})
export class TargetPicker {
  private readonly api = inject(Api);
  protected readonly tx = inject(I18n).tx;
  /** Training can target groups; a manager can only pick direct reports. */
  readonly kinds = input<TargetSelection['kind'][]>(['EMPLOYEE']);
  readonly error = input('');
  readonly selection = model<TargetSelection>({ kind: 'EMPLOYEE', items: [] });
  protected readonly term = signal('');
  protected readonly results = signal<TargetItem[]>([]);
  protected readonly loading = signal(false);
  private readonly search$ = new Subject<{ kind: TargetSelection['kind']; q: string }>();
  private static readonly LABEL: Record<string, string> = { EMPLOYEE: 'People', BU: 'Business unit', DEPARTMENT: 'Team', ROLE: 'Role' };
  protected readonly kindOptions = computed(() => this.kinds().map((k) => ({ value: k, label: this.tx(TargetPicker.LABEL[k]) })));
  protected readonly placeholder = computed(() => this.tx(this.selection().kind === 'EMPLOYEE' ? 'Search by name or email' : 'Search by name'));

  constructor() {
    this.search$.pipe(debounceTime(200), switchMap(({ kind, q }) => {
      if (kind === 'EMPLOYEE' ? q.trim().length < 2 : false) { this.results.set([]); return of(null); }
      this.loading.set(true);
      const req: Observable<PageOf<Record<string, unknown>> | Record<string, unknown>[]> = kind === 'EMPLOYEE'
        ? this.api.get<PageOf<Record<string, unknown>>>('/employees', { q: q.trim(), activeOnly: true, size: 8 })
        : this.api.get<Record<string, unknown>[]>('/assignments/target-values', { kind, q: q.trim() });
      return req.pipe(catchError(() => of(null)));
    })).subscribe((r) => {
      this.loading.set(false);
      if (!r) { this.results.set([]); return; }
      const kind = this.selection().kind;
      this.results.set((Array.isArray(r) ? r : r.items).slice(0, 12).map((x) => kind === 'EMPLOYEE'
        ? { value: String(x['id']), label: String(x['name']), hint: String(x['team'] ?? x['businessUnit'] ?? '') }
        : { value: String(x['value']), label: String(x['value']), hint: this.tx('{n} people', { n: Number(x['people']) }) }));
    });
    effect(() => { const q = this.term(); const kind = this.selection().kind; untracked(() => this.search$.next({ kind, q })); });
  }
  protected has(v: string): boolean { return this.selection().items.some((i) => i.value === v); }
  protected add(i: TargetItem): void { if (!this.has(i.value)) this.selection.update((s) => ({ ...s, items: [...s.items, i] })); }
  protected remove(v: string): void { this.selection.update((s) => ({ ...s, items: s.items.filter((i) => i.value !== v) })); }
  protected setKind(k: TargetSelection['kind']): void { this.term.set(''); this.results.set([]); this.selection.set({ kind: k, items: [] }); }
}
