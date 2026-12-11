import { TestBed } from '@angular/core/testing';
import { describe, expect, it, beforeEach } from 'vitest';
import { I18n } from './i18n.service';
import { label } from './status';

describe('item 1.5: language handling', () => {
  let i18n: I18n;
  beforeEach(() => { try { localStorage.clear(); } catch { /* */ } TestBed.configureTestingModule({}); i18n = TestBed.inject(I18n); });

  it('falls back to the English text when a string has no translation', () => { i18n.set('fr'); expect(i18n.tx('Some brand new string')).toBe('Some brand new string'); });
  it('translates and fills placeholders', () => {
    i18n.set('pt-PT'); expect(i18n.tx('Catalogue')).toBe('Catálogo');
    i18n.set('fr'); expect(i18n.tx('{n} people', { n: 3 })).toBe('3 personnes');
  });
  it('translates status labels through label()', () => { i18n.set('fr'); expect(label('NON_COMPLIANT')).toBe('Non conforme'); i18n.set('en'); expect(label('NON_COMPLIANT')).toBe('Non compliant'); });
  it('uses the kit dictionary with English fallback key by key', () => { i18n.set('fr'); expect(i18n.t('ui.dismiss')).toBe('Fermer la notification'); expect(i18n.t('nav.settings')).toBe('Settings'); });
});
