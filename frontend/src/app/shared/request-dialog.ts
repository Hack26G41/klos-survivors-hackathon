import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { of } from 'rxjs';
import { Act, idemKey } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Query } from '../core/query';
import { Button, Input, Modal, Select, Textarea } from '../ui';

export interface RequestCourse {
  id: string;
  title: string;
  costEur: number | null;
  durationHours: number | null;
}

/** Training request form. Cost and duration are entered by the employee (prefilled from the catalogue); the server decides if Finance is needed (cost > 0). */
@Component({
  selector: 'app-request-dialog',
  imports: [Modal, Input, Textarea, Button, Select],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ui-modal [(open)]="open" heading="Request training" description="Goes to your manager, then Training. Requests with a cost above 0 also go to Finance." width="560px">
      <div class="stack">
        <ui-input label="Search catalogue" type="search" placeholder="Course title or ID" [(value)]="search" [disabled]="busy()" />
        <ui-select label="Course" [options]="courseOptions()" [value]="course()?.id ?? ''"
          [disabled]="busy() || courses.loading()" (valueChange)="chooseCourse($event)" />
        @if (fe()['courseId']; as error) {
          <p class="ui-field__error" role="alert">{{ error }}</p>
        }
        @if (courses.loading()) {
          <p role="status">Loading courses…</p>
        } @else if (courses.error()) {
          <div class="row">
            <p role="status">Could not load courses.</p>
            <button ui-button variant="ghost" size="sm" (click)="courses.reload()">Retry</button>
          </div>
        } @else if (courses.data(); as results) {
          @if (!results.items.length) {
            <p role="status">No active courses match your search.</p>
          } @else if (results.total > results.items.length) {
            <p role="status">Showing {{ results.items.length }} of {{ results.total }} courses. Refine your search to see other results.</p>
          }
        }
        <div class="row">
          <ui-input label="Cost (EUR)" type="number" [(value)]="cost" [error]="fe()['costEur'] ?? ''" />
          <ui-input label="Duration (hours)" type="number" [(value)]="hours" [error]="fe()['durationHours'] ?? ''" />
        </div>
        <ui-textarea label="Justification" [rows]="3" [(value)]="justification" [error]="fe()['justification'] ?? ''" />
        <ui-input label="Cost centre (optional)" [(value)]="costCenter" />
      </div>
      <div footer>
        <button ui-button variant="ghost" (click)="open.set(false)">Cancel</button>
        <button ui-button variant="primary" [disabled]="busy() || !course()" [loading]="busy()" (click)="submit()">Submit request</button>
      </div>
    </ui-modal>
  `,
})
export class RequestDialog {
  private readonly api = inject(Api);
  private readonly acts = inject(Act);
  readonly open = model(false);
  readonly initialCourse = input<RequestCourse | null>(null);
  readonly done = output<void>();
  protected readonly search = signal('');
  protected readonly course = signal<RequestCourse | null>(null);
  protected readonly cost = signal('0');
  protected readonly hours = signal('0');
  protected readonly justification = signal('');
  protected readonly costCenter = signal('');
  protected readonly busy = signal(false);
  protected readonly fe = signal<Record<string, string>>({});
  protected readonly courses = new Query(() => this.open()
    ? this.api.get<PageOf<RequestCourse>>('/courses', { active: true, q: this.search().trim(), size: 100 })
    : of(null));
  protected readonly courseOptions = computed(() => {
    const selected = this.course();
    const courses = this.courses.error() ? [] : this.courses.data()?.items ?? [];
    const options = [{ value: '', label: 'Select a course' }];
    if (selected && !courses.some(({ id }) => id === selected.id)) {
      options.push({ value: selected.id, label: `${selected.title} (${selected.id})` });
    }
    return options.concat(courses.map(({ id, title }) => ({ value: id, label: `${title} (${id})` })));
  });

  constructor() {
    effect(() => {
      if (!this.open()) return;
      untracked(() => {
        this.search.set('');
        this.setCourse(this.initialCourse());
        this.justification.set('');
        this.fe.set({});
      });
    });
  }

  protected chooseCourse(id: string): void {
    if (id === this.course()?.id) return;
    this.setCourse(this.courses.data()?.items.find((course) => course.id === id) ?? null);
    this.fe.update((errors) => ({ ...errors, courseId: '' }));
  }

  private setCourse(course: RequestCourse | null): void {
    this.course.set(course);
    this.cost.set(String(course?.costEur ?? 0));
    this.hours.set(String(Math.round((course?.durationHours ?? 0) * 10) / 10));
  }

  protected submit(): void {
    const course = this.course();
    if (!course || this.busy()) return;
    this.busy.set(true);
    this.fe.set({});
    const body = {
      courseId: course.id,
      costEur: Number(this.cost() || 0),
      durationHours: Number(this.hours() || 0),
      justification: this.justification(),
      costCenter: this.costCenter() || null,
    };
    this.acts.run(this.api.post('/training-requests', body, idemKey()), 'Request submitted', () => {
      this.busy.set(false);
      this.open.set(false);
      this.done.emit();
    }, (_message, problem) => {
      this.busy.set(false);
      if (problem.code === 'COURSE_INACTIVE') {
        this.course.set(null);
        this.fe.set({ courseId: 'This course is no longer available. Select another course.' });
        this.courses.reload();
      } else {
        this.fe.set(problem.fieldErrors ?? {});
      }
    });
  }
}
