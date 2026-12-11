import { ChangeDetectionStrategy, Component, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { Act, idemKey } from '../core/act';
import { Api } from '../core/api';
import { Button, Input, Modal, Textarea } from '../ui';

/** Training request form. Cost and duration are entered by the employee (prefilled from the catalogue); the server decides if Finance is needed (cost > 0). */
@Component({
  selector: 'app-request-dialog',
  imports: [Modal, Input, Textarea, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-modal [(open)]="open" heading="Request training" description="Goes to your manager, then Training. Requests with a cost above 0 also go to Finance." width="560px">
      <div class="stack">
        <ui-input label="Course id" [(value)]="course" [error]="fe()['courseId'] ?? ''" hint="Pick it from the catalogue, e.g. C00005." />
        <div class="row">
          <ui-input label="Cost (EUR)" type="number" [(value)]="cost" [error]="fe()['costEur'] ?? ''" />
          <ui-input label="Duration (hours)" type="number" [(value)]="hours" [error]="fe()['durationHours'] ?? ''" />
        </div>
        <ui-textarea label="Justification" [rows]="3" [(value)]="justification" [error]="fe()['justification'] ?? ''" />
        <ui-input label="Cost centre (optional)" [(value)]="costCenter" />
      </div>
      <div footer><button ui-button variant="ghost" (click)="open.set(false)">Cancel</button><button ui-button variant="primary" [loading]="busy()" (click)="submit()">Submit request</button></div>
    </ui-modal>
  `,
})
export class RequestDialog {
  private readonly api = inject(Api); private readonly acts = inject(Act);
  readonly open = model(false);
  readonly courseId = input('');
  readonly defaultCost = input(0);
  readonly defaultHours = input(0);
  readonly done = output<void>();
  protected readonly course = signal(''); protected readonly cost = signal('0'); protected readonly hours = signal('0');
  protected readonly justification = signal(''); protected readonly costCenter = signal('');
  protected readonly busy = signal(false); protected readonly fe = signal<Record<string, string>>({});
  constructor() {
    effect(() => { if (this.open()) untracked(() => { this.course.set(this.courseId()); this.cost.set(String(this.defaultCost() ?? 0)); this.hours.set(String(Math.round((this.defaultHours() ?? 0) * 10) / 10)); this.justification.set(''); this.fe.set({}); }); });
  }
  protected submit(): void {
    this.busy.set(true); this.fe.set({});
    const body = { courseId: this.course().trim(), costEur: Number(this.cost() || 0), durationHours: Number(this.hours() || 0), justification: this.justification(), costCenter: this.costCenter() || null };
    this.acts.run(this.api.post('/training-requests', body, idemKey()), 'Request submitted', () => { this.busy.set(false); this.open.set(false); this.done.emit(); },
      () => this.busy.set(false));
  }
}
