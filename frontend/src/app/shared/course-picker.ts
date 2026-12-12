import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { Subscription, debounceTime, Subject, switchMap, of } from 'rxjs';
import { Api, PageOf } from '../core/api';
import { Button, Input } from '../ui';

export interface PickedCourse { id: string; title: string; costEur: number; durationHours: number }

/** Searchable course picker over the catalogue. Suspended and inactive offers are never offered. */
@Component({
  selector: 'app-course-picker',
  imports: [Tx, Input, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (selected(); as c) {
      <div class="chosen" role="group" aria-label="Selected course">
        <span class="lbl">Course</span>
        <div class="row"><strong>{{ c.title }}</strong><code>{{ c.id }}</code>
          <button ui-button size="sm" variant="ghost" type="button" (click)="clear()">{{ 'Change' | tx }}</button></div>
        @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
      </div>
    } @else {
      <ui-input label="Course" icon="search" type="search" placeholder="Search the catalogue by title or category" [(value)]="term" [error]="error()" hint="Type at least 2 letters, then pick a result." />
      @if (results().length) {
        <ul class="res" role="listbox" aria-label="Matching courses">
          @for (r of results(); track r.id) {
            <li role="option"><button type="button" (click)="pick(r)"><span>{{ r.title }}</span><small>{{ r.id }} · {{ r.durationHours ?? 0 }} h · {{ r.costEur ?? 0 }} €</small></button></li>
          }
        </ul>
      } @else if (term().trim().length >= 2 && !loading()) { <p class="none">No active course matches “{{ term() }}”.</p> }
    }
  `,
  styles: `
    .lbl { font-size: 13.5px; font-weight: 600; } .chosen { display: flex; flex-direction: column; gap: 6px; } .row { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
    code { font-family: var(--font-mono); font-size: 12.5px; color: var(--ink-3); } .err { color: var(--danger); font-size: 12.5px; }
    .res { list-style: none; padding: 0; margin: 6px 0 0; border: 1px solid var(--line); border-radius: 12px; max-height: 220px; overflow: auto; }
    .res button { display: flex; flex-direction: column; align-items: flex-start; width: 100%; padding: 8px 12px; border: 0; border-bottom: 1px solid var(--line); background: var(--paper); color: var(--ink); text-align: left; cursor: pointer; }
    .res button:hover, .res button:focus-visible { background: var(--brand-softer); outline: none; } small { color: var(--ink-3); } .none { color: var(--ink-3); font-size: 13.5px; margin-top: 6px; }
  `,
})
export class CoursePicker {
  private readonly api = inject(Api);
  readonly selected = model<PickedCourse | null>(null);
  readonly error = input('');
  readonly picked = output<PickedCourse>();
  protected readonly term = signal('');
  protected readonly results = signal<PickedCourse[]>([]);
  protected readonly loading = signal(false);
  private readonly search$ = new Subject<string>();
  private sub: Subscription;

  constructor() {
    this.sub = this.search$.pipe(debounceTime(250), switchMap((q) => {
      if (q.trim().length < 2) { this.results.set([]); return of(null); }
      this.loading.set(true);
      return this.api.get<PageOf<Record<string, unknown>>>('/courses', { q: q.trim(), active: true, size: 15 });
    })).subscribe({ next: (r) => { this.loading.set(false); if (r) this.results.set(r.items.filter((c) => !c['suspended']).map(toPicked).slice(0, 8)); }, error: () => this.loading.set(false) });
    effect(() => { const t = this.term(); untracked(() => this.search$.next(t)); });
  }
  ngOnDestroy(): void { this.sub.unsubscribe(); }
  protected pick(c: PickedCourse): void { this.selected.set(c); this.picked.emit(c); this.results.set([]); this.term.set(''); }
  protected clear(): void { this.selected.set(null); }
}
const toPicked = (c: Record<string, unknown>): PickedCourse => ({ id: String(c['id']), title: String(c['title']), costEur: Number(c['costEur'] ?? 0), durationHours: Number(c['durationHours'] ?? 0) });
