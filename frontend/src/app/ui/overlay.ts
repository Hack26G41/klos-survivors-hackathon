import { NgTemplateOutlet } from '@angular/common';
import {
  ChangeDetectionStrategy,
  TemplateRef,
  Component,
  ElementRef,
  Injectable,
  computed,
  effect,
  inject,
  input,
  model,
  signal,
  viewChild,
} from '@angular/core';
import { I18n } from '../core/i18n.service';
import { Button } from './button';
import { Icon, IconName } from './icon';

/* ---------------------------------------------------------------- Modal
   Uses the native <dialog>, so focus trapping, Esc and the backdrop are
   handled by the browser.
   <ui-modal [(open)]="show" heading="Delete agent?">
     …body…
     <div footer> <button ui-button>Cancel</button> … </div>
   </ui-modal>                                                           */
@Component({
  selector: 'ui-modal',
  imports: [Icon, Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <dialog #dlg [attr.aria-labelledby]="id" [attr.aria-describedby]="description() ? id + '-d' : null" (close)="onClosed()" (click)="onBackdrop($event)"
      [style.--w]="width()">
      <header>
        <div>
          <h2 [id]="id">{{ tx(heading()) }}</h2>
          @if (description()) { <p [id]="id + '-d'">{{ tx(description()) }}</p> }
        </div>
        <button ui-button variant="ghost" size="sm" [iconOnly]="true" [attr.aria-label]="t('ui.closeDialog')" (click)="open.set(false)">
          <ui-icon name="close" />
        </button>
      </header>
      <div class="body"><ng-content /></div>
      <footer><ng-content select="[footer]" /></footer>
    </dialog>
  `,
  styles: `
    dialog { width: min(var(--w, 520px), calc(100vw - 24px)); max-height: calc(100dvh - 48px); padding: 0;
      border: 1px solid var(--line); border-radius: 20px; background: var(--paper); color: var(--ink);
      box-shadow: var(--shadow-pop); overscroll-behavior: contain; }
    dialog[open] { animation: pop var(--t-med) var(--ease); }
    dialog::backdrop { background: color-mix(in oklab, #04102a 45%, transparent); backdrop-filter: blur(3px); }
    header { display: flex; justify-content: space-between; gap: 16px; padding: 22px 22px 0; }
    h2 { font-size: 21px; }
    header p { color: var(--ink-2); margin-top: 6px; font-size: 14.5px; }
    .body { padding: 16px 22px; }
    footer { display: flex; justify-content: flex-end; flex-wrap: wrap; gap: 8px; padding: 0 22px 22px; }
    footer:empty { display: none; }
    @keyframes pop { from { opacity: 0; transform: translateY(8px) scale(.98); } }
  `,
})
export class Modal {
  protected readonly tx = inject(I18n).tx;
  private static seq = 0;
  protected readonly id = `ui-modal-${Modal.seq++}`;
  protected readonly t = inject(I18n).t;
  readonly open = model(false);
  readonly heading = input('');
  readonly description = input('');
  readonly width = input('520px');
  private readonly dlg = viewChild.required<ElementRef<HTMLDialogElement>>('dlg');
  /** Where focus was when the dialog opened; restored on close (Esc, backdrop, buttons, or a programmatic close). */
  private opener: HTMLElement | null = null;
  protected onClosed(): void {
    this.open.set(false);
    const o = this.opener; this.opener = null;
    if (o && document.contains(o)) queueMicrotask(() => o.focus());
  }

  constructor() {
    effect(() => {
      const d = this.dlg().nativeElement;
      if (this.open() && !d.open) { this.opener = document.activeElement as HTMLElement | null; d.showModal(); }
      if (!this.open() && d.open) d.close();
    });
  }

  protected onBackdrop(e: MouseEvent): void {
    if (e.target === this.dlg().nativeElement) this.open.set(false);
  }
}

/* --------------------------------------------------------------- Toasts
   inject(ToastService).show({ title: 'Agent deployed', tone: 'success' })
   Put <ui-toast-host /> once in the root component.                     */
export type ToastTone = 'info' | 'success' | 'warning' | 'danger';
export interface Toast {
  id: number;
  title: string;
  text?: string;
  tone: ToastTone;
  action?: { label: string; run: () => void };
}

@Injectable({ providedIn: 'root' })
export class ToastService {
  private seq = 0;
  readonly toasts = signal<Toast[]>([]);

  show(t: Omit<Toast, 'id' | 'tone'> & { tone?: ToastTone; duration?: number }): number {
    const id = ++this.seq;
    this.toasts.update((list) => [...list.slice(-3), { tone: 'info', ...t, id }]);
    const ms = t.duration ?? 4500;
    if (ms > 0) setTimeout(() => this.dismiss(id), ms);
    return id;
  }

  dismiss(id: number): void {
    this.toasts.update((list) => list.filter((t) => t.id !== id));
  }
}

@Component({
  selector: 'ui-toast-host',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ol #host class="host" popover="manual" aria-live="polite" aria-atomic="false" aria-relevant="additions" [attr.aria-label]="tr('ui.notifications')">
      @for (t of svc.toasts(); track t.id) {
        <li class="toast" [attr.data-tone]="t.tone">
          <ui-icon class="ic" [name]="icon(t.tone)" [size]="18" />
          <div class="txt">
            <p class="title">{{ tx(t.title) }}</p>
            @if (t.text) { <p class="sub">{{ tx(t.text!) }}</p> }
          </div>
          @if (t.action) {
            <button type="button" class="act" (click)="t.action.run(); svc.dismiss(t.id)">{{ t.action.label }}</button>
          }
          <button type="button" class="x" [attr.aria-label]="tr('ui.dismiss')" (click)="svc.dismiss(t.id)">
            <ui-icon name="close" [size]="15" />
          </button>
        </li>
      }
    </ol>
  `,
  styles: `
    .host { position: fixed; z-index: 1000; inset: auto; overflow: visible; border: 0; background: transparent; color: inherit; right: max(16px, env(safe-area-inset-right)); bottom: max(16px, env(safe-area-inset-bottom));
      display: flex; flex-direction: column; gap: 8px; margin: 0; padding: 0; list-style: none; width: min(380px, calc(100vw - 32px)); }
    .toast { --c: var(--brand-text); display: flex; align-items: flex-start; gap: 10px; padding: 12px 12px 12px 14px;
      background: var(--paper); border: 1px solid var(--line); border-left: 3px solid var(--c); border-radius: 12px;
      box-shadow: var(--shadow-pop); animation: in var(--t-med) var(--ease); }
    .toast[data-tone='success'] { --c: var(--success); }
    .toast[data-tone='warning'] { --c: var(--warning); }
    .toast[data-tone='danger'] { --c: var(--danger); }
    .ic { color: var(--c); margin-top: 1px; }
    .txt { flex: 1; min-width: 0; }
    .title { font-weight: 650; font-size: 14.5px; }
    .sub { font-size: 13.5px; color: var(--ink-2); margin-top: 2px; }
    .act { border: 0; background: none; color: var(--brand-text); font-weight: 650; cursor: pointer; padding: 2px 6px; border-radius: 6px; }
    .x { border: 0; background: none; color: var(--ink-3); cursor: pointer; padding: 2px; border-radius: 6px; line-height: 0; }
    .x:hover, .act:hover { background: var(--surface-2); }
    @keyframes in { from { opacity: 0; transform: translateY(10px); } }
  `,
})
export class ToastHost {
  protected readonly tx = inject(I18n).tx;
  protected readonly svc = inject(ToastService);
  private readonly host = viewChild.required<ElementRef<HTMLElement>>('host');
  constructor() {
    // Modals use the browser top layer, which no z-index can beat. Re-showing this popover after every change puts it
    // above any open dialog, so errors raised from inside a modal stay visible.
    effect(() => {
      const n = this.svc.toasts().length;
      const el = this.host().nativeElement as HTMLElement & { showPopover?: () => void; hidePopover?: () => void };
      try { el.hidePopover?.(); if (n > 0) el.showPopover?.(); } catch { /* popover unsupported or already in state */ }
    });
  }
  protected readonly tr = inject(I18n).t;
  protected icon(t: ToastTone): IconName {
    return t === 'success' ? 'checkCircle' : t === 'danger' ? 'x' : t === 'warning' ? 'alert' : 'info';
  }
}

/* ---------------------------------------------------------------- Table
   <ui-table [columns]="cols" [rows]="data" [cellTpl]="cell" />
   Column `key` reads the row field; use a template for custom cells.    */
export interface TableColumn<T = Record<string, unknown>> {
  key: keyof T & string;
  label: string;
  align?: 'start' | 'end';
  sortable?: boolean;
  width?: string;
}

@Component({
  selector: 'ui-table',
  imports: [NgTemplateOutlet, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wrap">
      <table>
        <caption class="visually-hidden">{{ tx(caption()) || t('ui.table') }}</caption>
        <thead>
          <tr>
            @for (c of columns(); track c.key) {
              <th scope="col" [class.end]="c.align === 'end'" [class.sticky]="c.key === '_actions'" [style.width]="c.width"
                [attr.aria-sort]="sortKey() === c.key ? (sortDir() === 1 ? 'ascending' : 'descending') : (c.sortable ? 'none' : null)">
                @if (c.sortable) {
                  <button type="button" class="sort" (click)="sortBy(c.key)">
                    {{ tx(c.label) }}
                    <ui-icon name="chevronDown" [size]="14" [class.flip]="sortKey() === c.key && sortDir() === 1"
                      [class.idle]="sortKey() !== c.key" />
                  </button>
                } @else { {{ tx(c.label) }} }
              </th>
            }
          </tr>
        </thead>
        <tbody>
          @for (r of rows(); track $index) {
            <tr [class.clickable]="clickable()">
              @for (c of columns(); track c.key) {
                <td [class.end]="c.align === 'end'" [class.sticky]="c.key === '_actions'" [attr.data-label]="c.key === '_actions' ? null : tx(c.label)">
                  @if (cellTpl()) {
                    <ng-container *ngTemplateOutlet="cellTpl()!; context: { $implicit: r, key: c.key, value: r[c.key] }" />
                  } @else { {{ r[c.key] }} }
                </td>
              }
            </tr>
          } @empty {
            @if (loading()) {
              @for (i of skeletonRows; track i) {
                <tr class="skel" aria-hidden="true">@for (c of columns(); track c.key) { <td [attr.data-label]="c.key === '_actions' ? null : tx(c.label)"><span class="bar"></span></td> }</tr>
              }
            } @else {
              <tr><td class="empty" [attr.colspan]="columns().length"><ng-content select="[empty]" />@if (!hasEmptySlot()) { {{ tx(emptyText()) || t('ui.noRows') }} }</td></tr>
            }
          }
        </tbody>
      </table>
    </div>
  `,
  styles: `
    :host { display: block; min-width: 0; }
    .wrap { overflow: auto; max-height: min(72vh, 720px); }
    /* The header stays visible while the rows scroll inside the table frame. */
    thead th { position: sticky; top: 0; z-index: 2; background: var(--paper); }
    thead th.sticky { z-index: 3; }
    .skel .bar { display: block; height: 12px; width: 70%; border-radius: 6px; background: linear-gradient(90deg, var(--surface-2), var(--line), var(--surface-2)); background-size: 200% 100%; animation: shimmer 1.4s linear infinite; }
    .skel td:first-child .bar { width: 45%; }
    @keyframes shimmer { to { background-position: -200% 0; } }
    table { width: 100%; border-collapse: collapse; font-size: 14.5px; }
    th { text-align: left; font-weight: 600; font-size: 13px; color: var(--ink-3); padding: 10px 16px;
      border-bottom: 1px solid var(--line); white-space: nowrap; }
    td { padding: 12px 16px; border-bottom: 1px solid var(--line); vertical-align: middle; }
    tbody tr:last-child td { border-bottom: 0; }
    tbody tr { transition: background-color var(--t-fast) var(--ease); }
    tbody tr:hover { background: var(--brand-softer); }
    /* Actions stay visible when the table scrolls sideways on narrow screens. */
    .sticky { position: sticky; right: 0; background: var(--paper); box-shadow: -8px 0 8px -8px rgba(0,0,0,.18); white-space: nowrap; }
    tbody tr:hover .sticky { background: var(--brand-softer); }
    @media (min-width: 801px) and (max-width: 1280px) { th, td { padding-left: 10px; padding-right: 10px; } table { font-size: 14px; } }
    /* Narrow screens: each row becomes a card with labelled values, so no column (Actions included) is ever hidden. */
    @media (max-width: 800px) {
      table, tbody, tr, td { display: block; width: 100%; }
      thead { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
      tbody tr { padding: 10px 14px; border-bottom: 1px solid var(--line); }
      td { display: flex; justify-content: space-between; gap: 16px; padding: 6px 0; border: 0; text-align: right; }
      td[data-label]::before { content: attr(data-label); color: var(--ink-3); font-size: 12.5px; font-weight: 600; text-align: left; flex: none; }
      td.sticky { position: static; box-shadow: none; justify-content: flex-end; background: transparent; }
      .wrap { overflow: visible; max-height: none; }
      thead th { position: static; }
    }
    .end { text-align: right; font-variant-numeric: tabular-nums; }
    .sort { display: inline-flex; align-items: center; gap: 4px; border: 0; background: none; padding: 0;
      font: inherit; color: inherit; cursor: pointer; border-radius: 4px; }
    .sort:hover { color: var(--ink); }
    .flip { transform: rotate(180deg); }
    .idle { opacity: .35; }
    .empty { text-align: center; color: var(--ink-3); padding: 32px; }
  `,
})
export class Table<T extends Record<string, unknown>> {
  protected readonly tx = inject(I18n).tx;
  readonly columns = input<TableColumn<T>[]>([]);
  /** Rows exactly as they should appear: the parent owns sorting (client or server) and this table only renders and reports clicks. */
  readonly rows = input<T[]>([]);
  protected readonly t = inject(I18n).t;
  readonly caption = input('');
  readonly emptyText = input('');
  readonly loading = input(false);
  readonly clickable = input(false);
  readonly hasEmptySlot = input(false);
  readonly cellTpl = input<TemplateRef<{ $implicit: T; key: string; value: unknown }> | null>(null);
  /** "key:asc" | "key:desc" | "" */
  readonly sort = model('');
  protected readonly skeletonRows = [0, 1, 2, 3, 4];
  protected readonly sortKey = computed(() => this.sort().split(':')[0] || null);
  protected readonly sortDir = computed<1 | -1>(() => (this.sort().endsWith(':desc') ? -1 : 1));
  protected sortBy(k: string): void {
    if (this.sortKey() !== k) this.sort.set(`${k}:asc`);
    else if (this.sortDir() === 1) this.sort.set(`${k}:desc`);
    else this.sort.set('');
  }
}
