import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { Act, idemKey } from '../core/act';
import { Api, PageOf } from '../core/api';
import { FieldErrors, mapServerErrors, validateRequest } from '../core/validators';
import { Button, Input, Modal, Segmented, Select, Textarea } from '../ui';
import { CoursePicker, PickedCourse } from './course-picker';

/** Training request form with inline validation. Cost and duration are entered by the employee (prefilled from the catalogue); the server decides if Finance is needed (cost > 0). */
@Component({
  selector: 'app-request-dialog',
  imports: [Tx, Modal, Input, Textarea, Button, Segmented, Select, CoursePicker],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-modal [(open)]="open" [heading]="free() ? 'Enrol in a free course' : 'Request training'" description="Free courses need no approval. Requests with a cost go to your manager, then Training, then Finance." width="560px">
      <form class="stack" novalidate (submit)="$event.preventDefault(); submit()" aria-label="Request training">
        <ui-segmented label="Request for" [options]="targets" [(value)]="target" />
        @if (target() === 'course') {
          <app-course-picker [(selected)]="course" [error]="show('courseId')" (picked)="onPicked($event)" />
        } @else {
          <ui-select label="Certification" [options]="certOptions()" [(value)]="certificationId" />
          @if (show('certificationId')) { <p class="err" role="alert">{{ show('certificationId') }}</p> }
        }
        <div class="row two">
          <ui-input label="Cost (EUR)" type="number" inputmode="decimal" [(value)]="cost" [error]="show('costEur')" />
          <ui-input label="Duration (hours)" type="number" inputmode="decimal" [(value)]="hours" [error]="show('durationHours')" />
        </div>
        @if (free()) {
          <p class="free" role="status">{{ 'With no cost, there is nothing to approve: you are enrolled straight away. Enter a cost only for something to pay, such as an exam or an external session.' | tx }}</p>
        } @else {
        <ui-textarea label="Justification" [rows]="3" [(value)]="justification" [error]="show('justification')" />
        <ui-input label="Cost centre (optional)" [(value)]="costCenter" />
        }
        <button type="submit" hidden></button>
      </form>
      <div footer>
        <button ui-button variant="ghost" type="button" (click)="open.set(false)">{{ 'Cancel' | tx }}</button>
        <button ui-button variant="primary" type="button" [loading]="busy()" (click)="submit()">{{ (free() ? 'Enrol' : 'Submit request') | tx }}</button>
      </div>
    </ui-modal>
  `,
  styles: `.two { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; } .err { color: var(--danger); font-size: 12.5px; margin-top: -6px; } .free { margin: 0; padding: 10px 12px; border-radius: 8px; background: var(--surface-2); }`,
})
export class RequestDialog {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  readonly open = model(false);
  /** Prefill when opened from a catalogue row. */
  readonly courseId = input('');
  readonly courseTitle = input('');
  readonly defaultCost = input(0);
  readonly defaultHours = input(0);
  readonly done = output<void>();
  protected readonly targets = [{ value: 'course', label: 'A course' }, { value: 'certification', label: 'A certification' }];
  protected readonly target = signal<'course' | 'certification'>('course');
  protected readonly course = signal<PickedCourse | null>(null);
  protected readonly certificationId = signal('');
  protected readonly cost = signal('0'); protected readonly hours = signal('0');
  protected readonly justification = signal(''); protected readonly costCenter = signal('');
  protected readonly busy = signal(false);
  protected readonly attempted = signal(false);
  protected readonly serverErrors = signal<FieldErrors>({});
  private readonly certs = signal<{ value: string; label: string }[]>([]);
  protected readonly certOptions = computed(() => [{ value: '', label: 'Choose a certification…' }, ...this.certs()]);

  /** A free catalogue course bypasses approval: the form enrols instead of submitting a request. */
  protected readonly free = computed(() => this.target() === 'course' && !!this.course() && Number(this.course()!.costEur ?? -1) === 0 && Number(this.cost() || 0) === 0);
  protected readonly errors = computed(() => validateRequest({
    target: this.target(), courseId: this.course()?.id ?? '', certificationId: this.certificationId(), cost: this.cost(), hours: this.hours(), justification: this.justification(),
  }));
  /** Client errors appear after the first submit attempt; server errors appear as soon as they arrive. */
  protected show(k: string): string { return this.serverErrors()[k] ?? (this.attempted() ? this.errors()[k] ?? '' : ''); }

  constructor() {
    effect(() => {
      if (!this.open()) return;
      untracked(() => {
        const id = this.courseId();
        this.target.set('course'); this.certificationId.set(''); this.attempted.set(false); this.serverErrors.set({});
        this.course.set(id ? { id, title: this.courseTitle() || id, costEur: this.defaultCost(), durationHours: this.defaultHours() } : null);
        this.cost.set(String(this.defaultCost() ?? 0)); this.hours.set(String(Math.round((this.defaultHours() ?? 0) * 10) / 10)); this.justification.set(''); this.costCenter.set('');
        this.api.get<PageOf<Record<string, unknown>>>('/certifications', { size: 100 }).subscribe({
          next: (r) => this.certs.set(r.items.map((c) => ({ value: String(c['id']), label: String(c['name']) }))), error: () => this.certs.set([]) });
      });
    });
  }
  protected onPicked(c: PickedCourse): void { this.cost.set(String(c.costEur ?? 0)); this.hours.set(String(Math.round((c.durationHours ?? 0) * 10) / 10)); }

  protected submit(): void {
    this.attempted.set(true); this.serverErrors.set({});
    if (this.free()) {
      this.busy.set(true);
      this.acts.run(this.api.post('/enrolments', { courseId: this.course()!.id }, idemKey()), 'Enrolled — it is listed under My courses in My training',
        () => { this.busy.set(false); this.open.set(false); this.done.emit(); }, () => this.busy.set(false));
      return;
    }
    if (Object.keys(this.errors()).length) return;      // blocked until valid: nothing is sent to the server
    this.busy.set(true);
    const body = { courseId: this.target() === 'course' ? this.course()!.id : null, certificationId: this.target() === 'certification' ? this.certificationId() : null,
      costEur: Number(this.cost()), durationHours: Number(this.hours()), justification: this.justification().trim(), costCenter: this.costCenter() || null };
    this.acts.run(this.api.post('/training-requests', body, idemKey()), 'Request submitted', () => { this.busy.set(false); this.open.set(false); this.done.emit(); },
      (_m, p) => { this.busy.set(false); this.serverErrors.set(mapServerErrors(p.fieldErrors, ['courseId', 'certificationId', 'costEur', 'durationHours', 'justification'])); });
  }
}
