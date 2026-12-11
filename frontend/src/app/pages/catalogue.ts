import { Tx } from '../core/tx.pipe';
import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Act, idemKey } from '../core/act';
import { mapServerErrors, validateCourse } from '../core/validators';
import { Api, PageOf } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { UrlState } from '../core/url-state';
import { PageFrame } from '../shared/page';
import { Grid, GridCol, Row } from '../shared/grid';
import { RequestDialog } from '../shared/request-dialog';
import { Button, Checkbox, Input, Modal, Panel, Select, Textarea } from '../ui';

@Component({
  selector: 'app-catalogue',
  imports: [Tx, PageFrame, Grid, Panel, Input, Button, Modal, Textarea, Select, Checkbox, RequestDialog],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Catalogue" [subtitle]="isTraining() ? 'Maintain courses; deactivated courses are kept for history.' : 'Enrol directly in free courses, or request any course for approval.'" [loading]="q.loading()" [error]="q.error()" [hasData]="q.data() !== null" [retryable]="true" (retry)="q.reload()">
      @if (isTraining()) { <div actions><button ui-button variant="primary" (click)="edit(null)">{{ 'New course' | tx }}</button></div> }
      <div class="row filters">
        <ui-input label="Search" icon="search" type="search" [(value)]="search" />
        <ui-select label="Provider" [options]="providers" [(value)]="provider" />
        <ui-checkbox label="Free only" [(value)]="freeOnly" />
      </div>
      <ui-panel [flush]="true">
        <app-grid [cols]="cols" [rows]="rows()" caption="Courses" [actionsTpl]="act" [loading]="q.loading()" [exportRows]="exportAll"
          [filtered]="u.filtered(['page', 'size', 'sort'])" (clearFilters)="u.clear(['size', 'sort'])" [(sort)]="sort"
          [page]="page()" [size]="size()" [total]="q.data()?.total ?? 0" (pageChange)="page.set($event)" [sizeable]="true" (sizeChange)="size.set($event)" />
      </ui-panel>
    </app-page>
    <ng-template #act let-r>
      <div class="row">
        @if (isEmployee()) {
          @if (r['free']) { <button ui-button size="sm" variant="soft" [disabled]="!orderable(r)" [attr.title]="orderable(r) ? null : 'This offer is suspended'" (click)="enrol(r)">{{ 'Enrol' | tx }}</button> }
          <button ui-button size="sm" variant="primary" [disabled]="!orderable(r)" [attr.title]="orderable(r) ? null : 'This offer is suspended'" (click)="request(r)">{{ 'Request' | tx }}</button>
        }
        @if (isTraining()) {
          <button ui-button size="sm" (click)="edit(r)">{{ 'Edit' | tx }}</button>
          @if (r['active']) { <button ui-button size="sm" variant="ghost" (click)="deactivate(r)">{{ 'Deactivate' | tx }}</button> }
        }
      </div>
    </ng-template>

    <app-request-dialog [(open)]="reqOpen" [courseId]="'' + (sel()?.['id'] ?? '')" [courseTitle]="'' + (sel()?.['title'] ?? '')" [defaultCost]="+(sel()?.['costEur'] ?? 0)" [defaultHours]="+(sel()?.['durationHours'] ?? 0)" />

    <ui-modal [(open)]="editOpen" [heading]="editing() ? 'Edit course' : 'New course'" width="560px">
      <form class="stack" novalidate (submit)="$event.preventDefault(); save()" aria-label="Course">
        <ui-input label="Title" [(value)]="f.title" [error]="shown()['title'] ?? ''" />
        <ui-select label="Provider" [options]="providers.slice(1)" [(value)]="f.provider" />
        @if (shown()['provider']) { <p class="err" role="alert">{{ shown()['provider'] | tx }}</p> }
        <ui-input label="Provider content id" [(value)]="f.providerContentId" />
        <ui-input label="Category" [(value)]="f.category" [error]="shown()['category'] ?? ''" />
        <div class="row"><ui-input label="Duration (hours)" type="number" [(value)]="f.durationHours" [error]="shown()['durationHours'] ?? ''" /><ui-input label="Cost (EUR)" type="number" [(value)]="f.costEur" [error]="shown()['costEur'] ?? ''" /></div>
        <ui-input label="URL" type="url" placeholder="https://" [(value)]="f.url" [error]="shown()['url'] ?? ''" />
        <ui-textarea label="Description" [rows]="3" [(value)]="f.description" />
        <button type="submit" hidden></button>
      </form>
      <div footer><button ui-button variant="ghost" (click)="editOpen.set(false)">{{ 'Cancel' | tx }}</button><button ui-button variant="primary" type="button" [loading]="busy()" (click)="save()">{{ 'Save' | tx }}</button></div>
    </ui-modal>
  `,
  styles: `.filters { align-items: flex-end; flex-wrap: wrap; } .err { color: var(--danger); font-size: 12.5px; margin-top: -6px; }`,
})
export class Catalogue {
  private readonly api = inject(Api); private readonly auth = inject(Auth); private readonly acts = inject(Act);
  protected readonly isEmployee = computed(() => this.auth.role() === 'EMPLOYEE');
  protected readonly isTraining = computed(() => this.auth.role() === 'TRAINING');
  /** Search, filters, sort and page live in the URL (shareable; restored on reload and back/forward). */
  protected readonly u = new UrlState({ q: '', provider: '', free: false, page: 0, size: 25, sort: '' }, { pageKey: 'page', textKeys: ['q'], keepPage: ['sort'] });
  protected readonly search = this.u.v.q; protected readonly provider = this.u.v.provider; protected readonly freeOnly = this.u.v.free;
  protected readonly page = this.u.v.page; protected readonly size = this.u.v.size; protected readonly sort = this.u.v.sort;
  protected readonly providers = [{ value: '', label: 'All providers' }, { value: 'IFCAM', label: 'IFCAM' }, { value: 'LinkedIn', label: 'LinkedIn' }, { value: 'Pluralsight', label: 'Pluralsight' }, { value: 'Supplementary', label: 'Supplementary' }];
  protected readonly cols: GridCol[] = [
    { key: 'title', label: 'Title', sortable: true }, { key: 'provider', label: 'Provider' }, { key: 'category', label: 'Category' },
    { key: 'durationHours', label: 'Hours', kind: 'num', align: 'end' }, { key: 'costEur', label: 'Cost', kind: 'eur', align: 'end' }, { key: 'availability', label: 'Active', kind: 'badge' },
  ];
  /** Suspended offers ("[Offre suspendue]") are shown with a badge and cannot be enrolled in or requested. */
  protected readonly rows = computed(() => (this.q.data()?.items ?? []).map((r) => ({ ...r, availability: r['suspended'] ? 'SUSPENDED' : r['active'] ? 'ACTIVE' : 'INACTIVE' })));
  private params() { return { q: this.search(), provider: this.provider(), free: this.freeOnly() || undefined }; }
  protected readonly q = new Query(() => this.api.get<PageOf<Row>>('/courses', { ...this.params(), page: this.page(), size: this.size() }));
  protected readonly exportAll = async () => (await this.api.fetchAll<Row>('/courses', this.params())).map((r) => ({ ...r, availability: r['suspended'] ? 'SUSPENDED' : r['active'] ? 'ACTIVE' : 'INACTIVE' }));
  protected orderable(r: Row): boolean { return !!r['active'] && !r['suspended']; }
  protected readonly busy = signal(false);
  protected readonly sel = signal<Row | null>(null);
  protected readonly reqOpen = signal(false);
  private editVersion = 1;
  protected readonly editOpen = signal(false); protected readonly editing = signal<string | null>(null); protected readonly fe = signal<Record<string, string>>({});
  protected readonly f = { title: signal(''), provider: signal('Supplementary'), providerContentId: signal(''), category: signal(''), durationHours: signal(''), costEur: signal('0'), url: signal(''), description: signal('') };

  protected enrol(r: Row): void { this.acts.run(this.api.post('/enrolments', { courseId: r['id'] }, idemKey()), 'Enrolled — it now appears in My training'); }
  protected request(r: Row): void { this.sel.set(r); this.reqOpen.set(true); }
  protected edit(r: Row | null): void {
    this.editing.set(r ? String(r['id']) : null); this.editVersion = Number(r?.['version'] ?? 1); this.fe.set({}); this.attempted.set(false);
    this.f.title.set(String(r?.['title'] ?? '')); this.f.provider.set(String(r?.['provider'] ?? 'Supplementary')); this.f.providerContentId.set(String(r?.['providerContentId'] ?? ''));
    this.f.category.set(String(r?.['category'] ?? '')); this.f.durationHours.set(String(r?.['durationHours'] ?? '')); this.f.costEur.set(String(r?.['costEur'] ?? '0'));
    this.f.url.set(String(r?.['url'] ?? '')); this.f.description.set(String(r?.['description'] ?? ''));
    this.editOpen.set(true);
  }
  protected readonly attempted = signal(false);
  protected readonly clientErrors = computed(() => validateCourse({ title: this.f.title(), provider: this.f.provider(), category: this.f.category(), durationHours: this.f.durationHours(), costEur: this.f.costEur(), url: this.f.url() }));
  /** Inline errors show after the first save attempt; server field errors are merged on top. */
  protected readonly shown = computed(() => ({ ...(this.attempted() ? this.clientErrors() : {}), ...this.fe() }));
  protected save(): void {
    this.attempted.set(true); this.fe.set({});
    if (Object.keys(this.clientErrors()).length) return;      // blocked until valid: nothing is sent
    const body = { title: this.f.title(), provider: this.f.provider(), providerContentId: this.f.providerContentId() || null, category: this.f.category() || null,
      durationHours: this.f.durationHours() === '' ? null : Number(this.f.durationHours()), costEur: Number(this.f.costEur() || 0), url: this.f.url() || null, description: this.f.description() || null };
    this.busy.set(true);
    const id = this.editing();
    this.acts.run(id ? this.api.put(`/courses/${id}`, body, { 'If-Match': String(this.editVersion) }) : this.api.post('/courses', body, idemKey()), 'Course saved',
      () => { this.busy.set(false); this.editOpen.set(false); this.q.reload(); },
      (_m, p) => { this.busy.set(false); this.fe.set(mapServerErrors(p.fieldErrors, ['title', 'provider', 'category', 'durationHours', 'costEur', 'url'])); });
  }
  protected deactivate(r: Row): void { this.acts.run(this.api.post(`/courses/${r['id']}/deactivate`), 'Course deactivated', () => this.q.reload()); }
}
