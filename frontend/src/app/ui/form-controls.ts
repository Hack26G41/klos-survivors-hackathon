import {
  ChangeDetectionStrategy,
  Component,
  Directive,
  ViewEncapsulation,
  computed,
  forwardRef,
  inject,
  input,
  model,
  signal,
} from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { I18n } from '../core/i18n.service';
import { Icon, IconName } from './icon';

let nextId = 0;

/** Shared styles for every text-like control. */
const FIELD_STYLES = `
  .ui-field { display: flex; flex-direction: column; gap: 6px; min-width: 0; }
  .ui-field__label { font-size: 13.5px; font-weight: 600; color: var(--ink); }
  .ui-field__hint { font-size: 12.5px; color: var(--ink-3); }
  .ui-field__error { font-size: 12.5px; color: var(--danger); display: flex; gap: 6px; align-items: center; }
  .ui-field__box {
    position: relative; display: flex; align-items: center; gap: 8px;
    min-height: 42px; padding: 0 12px;
    background: var(--paper); border: 1px solid var(--line-strong); border-radius: var(--r-control);
    transition: border-color var(--t-fast) var(--ease), box-shadow var(--t-fast) var(--ease);
  }
  .ui-field__box:hover { border-color: color-mix(in oklab, var(--brand) 45%, var(--line-strong)); }
  .ui-field__box:focus-within { border-color: var(--brand); box-shadow: var(--focus-ring); }
  .ui-field--invalid .ui-field__box { border-color: var(--danger); }
  .ui-field--disabled .ui-field__box { opacity: .55; }
  .ui-field__box > .ui-icon { color: var(--ink-3); }
  .ui-field__control {
    flex: 1; min-width: 0; border: 0; outline: 0; background: transparent;
    font-size: 15px; padding: 10px 0; color: var(--ink);
  }
  .ui-field__control::placeholder { color: var(--ink-3); opacity: 1; }
  textarea.ui-field__control { resize: vertical; min-height: 96px; line-height: 1.5; }
  select.ui-field__control { appearance: none; cursor: pointer; padding-right: 22px; }
  select.ui-field__control option { background: var(--paper); color: var(--ink); }
  .ui-field__chev { position: absolute; right: 12px; pointer-events: none; color: var(--ink-3); }
`;

@Directive()
abstract class ValueControl<T> implements ControlValueAccessor {
  protected readonly tx = inject(I18n).tx;
  readonly value = model<T>(undefined as T);
  readonly disabled = model(false);
  protected onChange: (v: T) => void = () => {};
  protected onTouched: () => void = () => {};
  writeValue(v: T): void {
    this.value.set(v);
  }
  registerOnChange(fn: (v: T) => void): void {
    this.onChange = fn;
  }
  registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }
  setDisabledState(d: boolean): void {
    this.disabled.set(d);
  }
  protected set(v: T): void {
    this.value.set(v);
    this.onChange(v);
  }
}

/* ---------------------------------------------------------------- Input */
@Component({
  selector: 'ui-input',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => Input), multi: true }],
  template: `
    <div class="ui-field" [class.ui-field--invalid]="!!error()" [class.ui-field--disabled]="disabled()">
      @if (label()) { <label class="ui-field__label" [for]="id">{{ tx(label()) }}</label> }
      <div class="ui-field__box">
        @if (icon()) { <ui-icon [name]="icon()!" [size]="17" /> }
        <input class="ui-field__control" [id]="id" [type]="type()" [name]="name() || id"
          [attr.placeholder]="placeholder() || null" [attr.autocomplete]="autocomplete()"
          [attr.inputmode]="inputmode()" [attr.min]="min() || null" [attr.spellcheck]="spellcheck()"
          [attr.aria-invalid]="!!error() || null" [attr.aria-describedby]="describedBy()"
          [value]="value() ?? ''" [disabled]="disabled()"
          (input)="set($any($event.target).value)" (blur)="onTouched()" />
        <ng-content select="[suffix]" />
      </div>
      @if (error()) {
        <p class="ui-field__error" [id]="id + '-err'" aria-live="polite"><ui-icon name="alert" [size]="14" />{{ tx(error()) }}</p>
      } @else if (hint()) {
        <p class="ui-field__hint" [id]="id + '-hint'">{{ tx(hint()) }}</p>
      }
    </div>
  `,
  styles: FIELD_STYLES,
})
export class Input extends ValueControl<string> {
  protected readonly id = `ui-input-${nextId++}`;
  readonly label = input('');
  readonly placeholder = input('');
  readonly hint = input('');
  readonly error = input('');
  readonly min = input('');
  readonly type = input<'text' | 'email' | 'password' | 'search' | 'url' | 'number' | 'tel' | 'date'>('text');
  readonly name = input('');
  readonly icon = input<IconName>();
  readonly autocomplete = input<string>('off');
  readonly inputmode = input<string | null>(null);
  readonly spellcheck = input<boolean | null>(null);
  protected readonly describedBy = computed(() =>
    this.error() ? `${this.id}-err` : this.hint() ? `${this.id}-hint` : null,
  );
}

/* ------------------------------------------------------------- Textarea */
@Component({
  selector: 'ui-textarea',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => Textarea), multi: true }],
  template: `
    <div class="ui-field" [class.ui-field--invalid]="!!error()">
      @if (label()) { <label class="ui-field__label" [for]="id">{{ tx(label()) }}</label> }
      <div class="ui-field__box">
        <textarea class="ui-field__control" [id]="id" [rows]="rows()" [attr.placeholder]="placeholder() || null"
          [value]="value() ?? ''" [disabled]="disabled()" [attr.aria-invalid]="!!error() || null"
          (input)="set($any($event.target).value)" (blur)="onTouched()"></textarea>
      </div>
      @if (error()) { <p class="ui-field__error">{{ tx(error()) }}</p> }
      @else if (hint()) { <p class="ui-field__hint">{{ tx(hint()) }}</p> }
    </div>
  `,
  styles: FIELD_STYLES,
})
export class Textarea extends ValueControl<string> {
  protected readonly id = `ui-textarea-${nextId++}`;
  readonly label = input('');
  readonly placeholder = input('');
  readonly hint = input('');
  readonly error = input('');
  readonly rows = input(4);
}

/* --------------------------------------------------------------- Select */
export interface SelectOption {
  value: string;
  label: string;
}

@Component({
  selector: 'ui-select',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => Select), multi: true }],
  template: `
    <div class="ui-field">
      @if (label()) { <label class="ui-field__label" [for]="id">{{ tx(label()) }}</label> }
      <div class="ui-field__box">
        <select class="ui-field__control" [id]="id" [disabled]="disabled()" [attr.aria-label]="label() ? null : (ariaLabel() || null)"
          (change)="set($any($event.target).value)" (blur)="onTouched()">
          @for (o of options(); track o.value) {
            <option [value]="o.value" [selected]="o.value === value()">{{ tx(o.label) }}</option>
          }
        </select>
        <ui-icon class="ui-field__chev" name="chevronDown" [size]="16" />
      </div>
      @if (hint()) { <p class="ui-field__hint">{{ tx(hint()) }}</p> }
    </div>
  `,
  styles: FIELD_STYLES,
})
export class Select extends ValueControl<string> {
  protected readonly id = `ui-select-${nextId++}`;
  /** Accessible name for a select without a visible label. Moved onto the inner element so assistive tech sees it. */
  readonly ariaLabel = input('', { alias: 'aria-label' });
  readonly label = input('');
  readonly hint = input('');
  readonly options = input<SelectOption[]>([]);
}

/* --------------------------------------------------------------- Switch */
@Component({
  selector: 'ui-switch',
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => Switch), multi: true }],
  template: `
    <label class="sw">
      <span class="sw__text">
        <span class="sw__label">{{ tx(label()) }}</span>
        @if (hint()) { <span class="sw__hint">{{ hint() }}</span> }
      </span>
      <button type="button" role="switch" class="sw__track" [attr.aria-checked]="!!value()"
        [disabled]="disabled()" (click)="set(!value())" (blur)="onTouched()">
        <span class="sw__thumb"></span>
        <span class="visually-hidden">{{ label() }}</span>
      </button>
    </label>
  `,
  styles: `
    .sw { display: flex; align-items: center; justify-content: space-between; gap: 16px; cursor: pointer; }
    .sw__text { display: flex; flex-direction: column; }
    .sw__label { font-weight: 600; font-size: 14.5px; }
    .sw__hint { font-size: 13px; color: var(--ink-3); }
    .sw__track {
      flex: none; position: relative; width: 44px; height: 26px; padding: 0; border-radius: var(--r-pill);
      border: 1px solid var(--line-strong); background: var(--surface-2); cursor: pointer;
      transition: background-color var(--t-fast) var(--ease), border-color var(--t-fast) var(--ease);
    }
    .sw__track:focus-visible { outline: none; box-shadow: var(--focus-ring); }
    .sw__thumb {
      position: absolute; top: 2px; left: 2px; width: 20px; height: 20px; border-radius: 50%;
      background: var(--paper); box-shadow: 0 1px 3px rgb(10 31 68 / .25);
      transition: transform var(--t-med) var(--ease);
    }
    .sw__track[aria-checked='true'] { background: var(--brand); border-color: var(--brand); }
    .sw__track[aria-checked='true'] .sw__thumb { transform: translateX(18px); background: var(--on-brand); }
  `,
})
export class Switch extends ValueControl<boolean> {
  readonly label = input('');
  readonly hint = input('');
}

/* ------------------------------------------------------------- Checkbox */
@Component({
  selector: 'ui-checkbox',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => Checkbox), multi: true }],
  template: `
    <label class="cb">
      <input type="checkbox" [checked]="!!value()" [disabled]="disabled()"
        (change)="set($any($event.target).checked)" (blur)="onTouched()" />
      <span class="cb__box"><ui-icon name="check" [size]="14" [stroke]="3" /></span>
      <span>{{ tx(label()) }}</span>
    </label>
  `,
  styles: `
    .cb { display: inline-flex; align-items: center; gap: 10px; cursor: pointer; font-size: 14.5px; }
    input { position: absolute; opacity: 0; width: 1px; height: 1px; }
    .cb__box {
      display: grid; place-items: center; width: 20px; height: 20px; border-radius: 6px;
      border: 1.5px solid var(--line-strong); background: var(--paper); color: transparent;
      transition: background-color var(--t-fast) var(--ease), border-color var(--t-fast) var(--ease);
    }
    input:checked + .cb__box { background: var(--brand); border-color: var(--brand); color: var(--on-brand); }
    input:focus-visible + .cb__box { box-shadow: var(--focus-ring); }
  `,
})
export class Checkbox extends ValueControl<boolean> {
  readonly label = input('');
}

/* ------------------------------------------------------------ Segmented */
export interface SegmentOption<T extends string = string> {
  value: T;
  label: string;
  icon?: IconName;
}

@Component({
  selector: 'ui-segmented',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="seg" role="radiogroup" [attr.aria-label]="label() || t('ui.options')">
      @for (o of options(); track o.value) {
        <button type="button" role="radio" class="seg__opt" [attr.aria-checked]="o.value === value()"
          (click)="value.set(o.value)">
          @if (o.icon) { <ui-icon [name]="o.icon" [size]="16" /> }
          {{ o.label }}
        </button>
      }
    </div>
  `,
  styles: `
    .seg { display: inline-flex; padding: 3px; gap: 2px; background: var(--surface-2);
      border: 1px solid var(--line); border-radius: 12px; }
    .seg__opt {
      display: inline-flex; align-items: center; gap: 6px; height: 34px; padding: 0 14px;
      border: 0; border-radius: 9px; background: transparent; color: var(--ink-2);
      font-size: 14px; font-weight: 600; cursor: pointer; touch-action: manipulation;
      transition: background-color var(--t-fast) var(--ease), color var(--t-fast) var(--ease);
    }
    .seg__opt:hover { color: var(--ink); }
    .seg__opt:focus-visible { outline: none; box-shadow: var(--focus-ring); }
    .seg__opt[aria-checked='true'] { background: var(--paper); color: var(--brand-text);
      box-shadow: 0 1px 2px rgb(10 31 68 / .12); }
  `,
})
export class Segmented {
  readonly options = input<SegmentOption[]>([]);
  readonly value = model<string>('');
  readonly label = input('');
  protected readonly t = inject(I18n).t;
}

/* ---------------------------------------------------------- Color field */
@Component({
  selector: 'ui-color-field',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  template: `
    <div class="ui-field" [class.ui-field--invalid]="invalid()">
      <label class="ui-field__label" [for]="id">{{ tx(label()) }}</label>
      <div class="ui-field__box cf">
        <span class="cf__swatch" [style.background]="valid() ? draft() : 'transparent'">
          <input type="color" [value]="valid() ? draft() : '#000000'" [attr.aria-label]="t('ui.colorPicker', { label: label() })"
            (input)="commit($any($event.target).value)" />
        </span>
        <input class="ui-field__control tabular" [id]="id" [value]="draft()" maxlength="7" spellcheck="false"
          autocomplete="off" [attr.aria-invalid]="invalid() || null" [attr.aria-describedby]="id + '-msg'"
          (input)="onText($any($event.target).value)" />
      </div>
      <p class="ui-field__hint" [class.ui-field__error]="invalid()" [id]="id + '-msg'">
        {{ invalid() ? t('ui.hexError') : hint() }}
      </p>
    </div>
  `,
  styles: `
    .cf { padding-left: 6px; }
    .cf__swatch { position: relative; width: 30px; height: 30px; border-radius: 8px; flex: none;
      border: 1px solid color-mix(in oklab, var(--ink) 15%, transparent); overflow: hidden; }
    .cf__swatch input { position: absolute; inset: -8px; width: 46px; height: 46px; opacity: 0; cursor: pointer; }
    .cf__swatch:has(input:focus-visible) { box-shadow: var(--focus-ring); }
    .cf .ui-field__control { text-transform: uppercase; font-family: var(--font-mono); font-size: 14px; }
  `,
})
export class ColorField {
  protected readonly tx = inject(I18n).tx;
  protected readonly id = `ui-color-${nextId++}`;
  readonly label = input('Color');
  protected readonly t = inject(I18n).t;
  readonly hint = input('');
  readonly value = model('#1F4FE0');
  protected readonly typing = signal<string | null>(null);
  protected readonly draft = computed(() => this.typing() ?? this.value().toUpperCase());
  protected readonly valid = computed(() => /^#[0-9a-f]{6}$/i.test(this.draft()));
  protected readonly invalid = computed(() => !this.valid());

  protected onText(raw: string): void {
    let v = raw.trim();
    if (v && !v.startsWith('#')) v = '#' + v;
    this.typing.set(v.toUpperCase());
    if (/^#[0-9a-f]{6}$/i.test(v)) {
      this.value.set(v.toUpperCase());
      this.typing.set(null);
    }
  }

  protected commit(v: string): void {
    this.typing.set(null);
    this.value.set(v.toUpperCase());
  }
}
