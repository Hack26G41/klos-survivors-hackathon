import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Act, idemKey } from '../core/act';
import { Api, PageOf } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { RequestDialog } from '../shared/request-dialog';
import { Button, Checkbox, Input, Modal, Panel, Select, Textarea } from '../ui';

@Component({
  selector: 'app-catalogue',
  imports: [PageFrame, Grid, Panel, Input, Button, Modal, Textarea, Select, Checkbox, RequestDialog],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Catalogue" [subtitle]="isTraining() ? 'Maintain courses; deactivated courses are kept for history.' : 'Enrol directly in free courses, or request any course for approval.'" [loading]="q.loading()" [error]="q.error()">
      @if (isTraining()) { <div actions><button ui-button variant="primary" (click)="edit(null)">New course</button></div> }
      <div class="row filters">
        <ui-input label="Search" icon="search" type="search" [(value)]="search" />
        <ui-select label="Provider" [options]="providers" [(value)]="provider" />
        <ui-checkbox label="Free only" [(value)]="freeOnly" />
      </div>
      <ui-panel [flush]="true">
        <app-grid [cols]="cols" [rows]="rows()" caption="Courses" [actionsTpl]="act"
          [page]="page()" [size]="25" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r>
      <div class="row">
        @if (isEmployee()) {
          @if (r['free']) { <button ui-button size="sm" variant="soft" [disabled]="!orderable(r)" [attr.title]="orderable(r) ? null : 'This offer is suspended'" (click)="enrol(r)">Enrol</button> }
          <button ui-button size="sm" variant="primary" [disabled]="!orderable(r)" [attr.title]="orderable(r) ? null : 'This offer is suspended'" (click)="request(r)">Request</button>
        }
        @if (isTraining()) {
          <button ui-button size="sm" (click)="edit(r)">Edit</button>
          @if (r['active']) { <button ui-button size="sm" variant="ghost" (click)="deactivate(r)">Deactivate</button> }
        }
      </div>
    </ng-template>

    <app-request-dialog [(open)]="reqOpen" [courseId]="'' + (sel()?.['id'] ?? '')" [courseTitle]="'' + (sel()?.['title'] ?? '')" [defaultCost]="+(sel()?.['costEur'] ?? 0)" [defaultHours]="+(sel()?.['durationHours'] ?? 0)" />

    <ui-modal [(open)]="editOpen" [heading]="editing() ? 'Edit course' : 'New course'" width="560px">
      <div class="stack">
        <ui-input label="Title" [(value)]="f.title" [error]="fe()['title'] ?? ''" />
        <ui-select label="Provider" [options]="providers.slice(1)" [(value)]="f.provider" />
        <ui-input label="Provider content id" [(value)]="f.providerContentId" />
        <ui-input label="Category" [(value)]="f.category" />
        <div class="row"><ui-input label="Duration (hours)" type="number" [(value)]="f.durationHours" [error]="fe()['durationHours'] ?? ''" /><ui-input label="Cost (EUR)" type="number" [(value)]="f.costEur" [error]="fe()['costEur'] ?? ''" /></div>
        <ui-input label="URL" [(value)]="f.url" />
        <ui-textarea label="Description" [rows]="3" [(value)]="f.description" />
      </div>
      <div footer><button ui-button variant="ghost" (click)="editOpen.set(false)">Cancel</button><button ui-button variant="primary" [loading]="busy()" (click)="save()">Save</button></div>
    </ui-modal>
  `,
  styles: `.filters { align-items: flex-end; flex-wrap: wrap; }`,
})
export class Catalogue {
  private readonly api = inject(Api); private readonly auth = inject(Auth); private readonly acts = inject(Act);
  protected readonly isEmployee = computed(() => this.auth.role() === 'EMPLOYEE');
  protected readonly isTraining = computed(() => this.auth.role() === 'TRAINING');
  protected readonly search = signal(''); protected readonly provider = signal(''); protected readonly freeOnly = signal(false); protected readonly page = signal(0);
  protected readonly providers = [{ value: '', label: 'All providers' }, { value: 'IFCAM', label: 'IFCAM' }, { value: 'LinkedIn', label: 'LinkedIn' }, { value: 'Pluralsight', label: 'Pluralsight' }, { value: 'Supplementary', label: 'Supplementary' }];
  protected readonly cols: GridCol[] = [
    { key: 'title', label: 'Title', sortable: true }, { key: 'provider', label: 'Provider' }, { key: 'category', label: 'Category' },
    { key: 'durationHours', label: 'Hours', kind: 'num', align: 'end' }, { key: 'costEur', label: 'Cost', kind: 'eur', align: 'end' }, { key: 'availability', label: 'Active', kind: 'badge' },
  ];
  /** Suspended offers ("[Offre suspendue]") are shown with a badge and cannot be enrolled in or requested. */
  protected readonly rows = computed(() => (this.q.data()?.items ?? []).map((r) => ({ ...r, availability: r['suspended'] ? 'SUSPENDED' : r['active'] ? 'ACTIVE' : 'INACTIVE' })));
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/courses', { q: this.search(), provider: this.provider(), free: this.freeOnly() || undefined, page: this.page() }));
  protected orderable(r: Row): boolean { return !!r['active'] && !r['suspended']; }
  protected readonly busy = signal(false);
  protected readonly sel = signal<Row | null>(null);
  protected readonly reqOpen = signal(false);
  private editVersion = 1;
  protected readonly editOpen = signal(false); protected readonly editing = signal<string | null>(null); protected readonly fe = signal<Record<string, string>>({});
  protected readonly f = { title: signal(''), provider: signal('Supplementary'), providerContentId: signal(''), category: signal(''), durationHours: signal(''), costEur: signal('0'), url: signal(''), description: signal('') };

  constructor() { effect(() => { this.search(); this.provider(); this.freeOnly(); untracked(() => this.page.set(0)); }); }

  protected enrol(r: Row): void { this.acts.run(this.api.post('/enrolments', { courseId: r['id'] }, idemKey()), 'Enrolled — it now appears in My training'); }
  protected request(r: Row): void { this.sel.set(r); this.reqOpen.set(true); }
  protected edit(r: Row | null): void {
    this.editing.set(r ? String(r['id']) : null); this.editVersion = Number(r?.['version'] ?? 1); this.fe.set({});
    this.f.title.set(String(r?.['title'] ?? '')); this.f.provider.set(String(r?.['provider'] ?? 'Supplementary')); this.f.providerContentId.set(String(r?.['providerContentId'] ?? ''));
    this.f.category.set(String(r?.['category'] ?? '')); this.f.durationHours.set(String(r?.['durationHours'] ?? '')); this.f.costEur.set(String(r?.['costEur'] ?? '0'));
    this.f.url.set(String(r?.['url'] ?? '')); this.f.description.set(String(r?.['description'] ?? ''));
    this.editOpen.set(true);
  }
  protected save(): void {
    const body = { title: this.f.title(), provider: this.f.provider(), providerContentId: this.f.providerContentId() || null, category: this.f.category() || null,
      durationHours: this.f.durationHours() === '' ? null : Number(this.f.durationHours()), costEur: Number(this.f.costEur() || 0), url: this.f.url() || null, description: this.f.description() || null };
    this.busy.set(true);
    const id = this.editing();
    this.acts.run(id ? this.api.put(`/courses/${id}`, body, { 'If-Match': String(this.editVersion) }) : this.api.post('/courses', body, idemKey()), 'Course saved',
      () => { this.busy.set(false); this.editOpen.set(false); this.q.reload(); }, () => this.busy.set(false));
  }
  protected deactivate(r: Row): void { this.acts.run(this.api.post(`/courses/${r['id']}/deactivate`), 'Course deactivated', () => this.q.reload()); }
}
