import { describe, expect, it } from 'vitest';
import { formatDateTime, humanizeCode, mapServerErrors, shouldSend, validateCertification, validateRequest } from './validators';

const okRequest = { target: 'course' as const, courseId: 'C00005', certificationId: '', cost: '10', hours: '2', justification: 'Needed' };

describe('item 7: request training validation', () => {
  it('accepts a complete course request', () => expect(validateRequest(okRequest)).toEqual({}));
  it('requires exactly one of course or certification', () => {
    expect(validateRequest({ ...okRequest, courseId: '' })['courseId']).toBeTruthy();
    expect(validateRequest({ ...okRequest, certificationId: 'CERT1' })['courseId']).toMatch(/not both/);
    expect(validateRequest({ ...okRequest, target: 'certification', courseId: '' })['certificationId']).toBeTruthy();
    expect(validateRequest({ ...okRequest, target: 'certification', courseId: '', certificationId: 'CERT1' })).toEqual({});
  });
  it('requires a justification', () => expect(validateRequest({ ...okRequest, justification: '   ' })['justification']).toBeTruthy());
  it('requires cost and duration to be numbers >= 0', () => {
    for (const bad of ['', '-1', 'abc', '1,5']) {
      expect(validateRequest({ ...okRequest, cost: bad })['costEur']).toBeTruthy();
      expect(validateRequest({ ...okRequest, hours: bad })['durationHours']).toBeTruthy();
    }
    expect(validateRequest({ ...okRequest, cost: '0', hours: '0.5' })).toEqual({});
  });
});

describe('item 7: certification validation', () => {
  const ok = { name: 'AWS', issuer: 'Amazon', obtained: '2026-01-10', expires: '2027-01-10', evidence: 'evidence://x' };
  it('accepts a complete form', () => expect(validateCertification(ok)).toEqual({}));
  it('requires every field', () => {
    const e = validateCertification({ name: '', issuer: '', obtained: '', expires: '', evidence: '' });
    expect(Object.keys(e).sort()).toEqual(['evidenceReference', 'expirationDate', 'issuer', 'name', 'obtainedDate']);
  });
  it('rejects expiry before obtained and accepts the same day', () => {
    expect(validateCertification({ ...ok, expires: '2025-12-31' })['expirationDate']).toMatch(/before/);
    expect(validateCertification({ ...ok, expires: ok.obtained })).toEqual({});
  });
});

describe('item 8: server error presentation', () => {
  it('never shows the raw VALIDATION_FAILED code', () => {
    expect(humanizeCode('VALIDATION_FAILED')).not.toContain('VALIDATION_FAILED');
    expect(humanizeCode('SOMETHING_ODD_HAPPENED')).toBe('Something odd happened.');
  });
  it('prefers a readable server detail for unknown codes', () => expect(humanizeCode('X_Y', 'Your request was refused.')).toBe('Your request was refused.'));
  it('maps server field errors onto form fields', () => {
    const m = mapServerErrors({ costEur: 'must be >= 0', unknown: 'x' }, ['cost', 'justification'], { costEur: 'cost' });
    expect(m).toEqual({ cost: 'Must be >= 0.' });
  });
});

describe('item 6: assistant keyboard', () => {
  const key = (o: object) => ({ key: 'Enter', shiftKey: false, ctrlKey: false, metaKey: false, ...o });
  it('Enter sends', () => expect(shouldSend(key({}))).toBe(true));
  it('Shift+Enter does not send', () => expect(shouldSend(key({ shiftKey: true }))).toBe(false));
  it('Ctrl+Enter and Cmd+Enter send', () => { expect(shouldSend(key({ ctrlKey: true }))).toBe(true); expect(shouldSend(key({ metaKey: true }))).toBe(true); });
  it('ignores other keys and IME composition', () => { expect(shouldSend({ ...key({}), key: 'a' })).toBe(false); expect(shouldSend(key({ isComposing: true }))).toBe(false); });
});

describe('item 19: audit time', () => {
  it('shows date and time', () => expect(formatDateTime('2026-12-11T20:09:59.594Z', 'en-GB')).toMatch(/\d{2}\/\d{2}\/\d{4}.*\d{2}:\d{2}:\d{2}/));
  it('handles empty and invalid input', () => { expect(formatDateTime(null)).toBe('—'); expect(formatDateTime('nope')).toBe('nope'); });
});
