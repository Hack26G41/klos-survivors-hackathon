import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { Tx } from '../core/tx.pipe';
import { Act, idemKey } from '../core/act';
import { Api } from '../core/api';
import { todayIso, validateAssignment } from '../core/validators';
import { Button, Input, Modal } from '../ui';
import { CoursePicker, PickedCourse } from './course-picker';

/** Assign or recommend one course to the people ticked in a list. Uses the same endpoints and rules as the Assignments page. */
@Component({
  selector: 'app-bulk-dialog',
  imports: [Tx, Modal, Button, Input, CoursePicker],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-modal [(open)]="open" [heading]="mode() === 'MANDATORY' ? 'Assign a mandatory course' : 'Recommend a course'" width="560px">
      <form class="stack" novalidate (submit)="$event.preventDefault(); submit()">
        <p class="count" role="status">{{ 'This will reach {n} people.' | tx: { n: employeeIds().length } }}</p>
        <app-course-picker [(selected)]="course" [error]="shown()['courseId'] ?? ''" />
        @if (mode() === 'MANDATORY') { <ui-input label="Target date" type="date" [min]="today" [(value)]="targetDate" [error]="shown()['targetDate'] ?? ''" /> }
        <button type="submit" hidden></button>
      </form>
      <div footer>
        <button ui-button variant="ghost" type="button" (click)="open.set(false)">{{ 'Cancel' | tx }}</button>
        <button ui-button variant="primary" type="button" [loading]="busy()" (click)="submit()">{{ mode() === 'MANDATORY' ? ('Assign' | tx) : ('Recommend' | tx) }}</button>
      </div>
    </ui-modal>
  `,
  styles: `.count { margin: 0; color: var(--ink-2); font-size: 13.5px; }`,
})
export class BulkDialog {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  readonly open = model(false);
  readonly mode = input<'MANDATORY' | 'RECOMMENDED'>('MANDATORY');
  readonly employeeIds = input<string[]>([]);
  readonly done = output<void>();
  protected readonly today = todayIso();
  protected readonly course = signal<PickedCourse | null>(null); protected readonly targetDate = signal('');
  protected readonly busy = signal(false); protected readonly attempted = signal(false); protected readonly fe = signal<Record<string, string>>({});
  private readonly client = computed(() => validateAssignment({ courseId: this.course()?.id ?? '', type: this.mode(), targetDate: this.targetDate(), today: this.today, targetCount: this.employeeIds().length }));
  protected readonly shown = computed(() => ({ ...(this.attempted() ? this.client() : {}), ...this.fe() }));
  constructor() { effect(() => { if (this.open()) untracked(() => { this.course.set(null); this.targetDate.set(''); this.attempted.set(false); this.fe.set({}); }); }); }
  protected submit(): void {
    this.attempted.set(true); this.fe.set({});
    if (Object.keys(this.client()).length) return;
    const ids = this.employeeIds(), c = this.course()!;
    const req = this.mode() === 'MANDATORY'
      ? this.api.post('/assignments', { courseId: c.id, type: 'MANDATORY', targetDate: this.targetDate(), employeeIds: ids }, idemKey())
      : this.api.post('/recommendations', { employeeIds: ids, courseIds: [c.id] }, idemKey());
    this.busy.set(true);
    this.acts.run(req, this.mode() === 'MANDATORY' ? 'Assignment created' : 'Recommendation sent', () => { this.busy.set(false); this.open.set(false); this.done.emit(); },
      (_m, p) => { this.busy.set(false); this.fe.set({ ...(p.fieldErrors ?? {}) }); });
  }
}
