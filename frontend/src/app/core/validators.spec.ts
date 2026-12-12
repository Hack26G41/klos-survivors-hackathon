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

import { validateAssignment, validateConfig, validateCourse, validateDateRange, validateIfcamDate, validateLogin, isUrl, isIsoDate } from './validators';

describe('item 1.1a: course form', () => {
  const ok = { title: 'T', provider: 'IFCAM', category: 'Mgmt', durationHours: '2', costEur: '0', url: '' };
  it('accepts a complete form and an empty optional URL', () => expect(validateCourse(ok)).toEqual({}));
  it('flags every missing field with an inline message', () => {
    const e = validateCourse({ title: '', provider: '', category: '', durationHours: '', costEur: '', url: '' });
    expect(Object.keys(e).sort()).toEqual(['category', 'costEur', 'durationHours', 'provider', 'title']);
  });
  it('rejects negative numbers and malformed URLs', () => {
    expect(validateCourse({ ...ok, durationHours: '-1' })['durationHours']).toBeTruthy();
    expect(validateCourse({ ...ok, costEur: '-0.5' })['costEur']).toBeTruthy();
    expect(validateCourse({ ...ok, url: 'not a url' })['url']).toBeTruthy();
    expect(validateCourse({ ...ok, url: 'ftp://x.y' })['url']).toBeTruthy();
    expect(validateCourse({ ...ok, url: 'https://example.com/a?b=1' })).toEqual({});
  });
  it('url and date helpers', () => { expect(isUrl('http://a.b')).toBe(true); expect(isIsoDate('2026-02-30')).toBe(false); expect(isIsoDate('2026-02-28')).toBe(true); });
});

describe('item 1.1b: assignment form', () => {
  const ok = { courseId: 'C1', type: 'MANDATORY', targetDate: '2027-01-01', today: '2026-12-11', targetCount: 2 };
  it('accepts a valid mandatory assignment', () => expect(validateAssignment(ok)).toEqual({}));
  it('requires a course and at least one target', () => {
    const e = validateAssignment({ ...ok, courseId: '', targetCount: 0 });
    expect(e['courseId']).toBeTruthy(); expect(e['targets']).toBeTruthy();
  });
  it('requires a target date for Mandatory, today or later', () => {
    expect(validateAssignment({ ...ok, targetDate: '' })['targetDate']).toBeTruthy();
    expect(validateAssignment({ ...ok, targetDate: '2026-12-10' })['targetDate']).toMatch(/today or later/);
    expect(validateAssignment({ ...ok, targetDate: '2026-12-11' })).toEqual({});
  });
  it('does not need a date for Recommended', () => expect(validateAssignment({ ...ok, type: 'RECOMMENDED', targetDate: '' })).toEqual({}));
});

describe('item 1.1c: IFCAM date', () => {
  it('allows empty and real dates only', () => {
    expect(validateIfcamDate('')).toEqual({});
    expect(validateIfcamDate('2026-12-10')).toEqual({});
    expect(validateIfcamDate('2026-13-45')['referenceDate']).toBeTruthy();
    expect(validateIfcamDate('tomorrow')['referenceDate']).toBeTruthy();
  });
});

describe('item 1.1d: configuration', () => {
  const ok = { referenceDate: '2026-12-10', intervalStart: '2026-01-01', intervalEnd: '2026-12-31', shortHours: '2', warningShortDays: '5', warningLongDays: '30', warningCertDays: '60', initialDeadlineDays: '30', reminderDays: '7', trainingApproverEmail: '', financeApproverEmail: 'a@b.co' };
  it('accepts a valid configuration', () => expect(validateConfig(ok)).toEqual({}));
  it('rejects negative or non-numeric numbers', () => {
    expect(validateConfig({ ...ok, warningShortDays: '-1' })['warningShortDays']).toBeTruthy();
    expect(validateConfig({ ...ok, reminderDays: 'x' })['reminderDays']).toBeTruthy();
    expect(validateConfig({ ...ok, shortHours: '0' })['shortHours']).toMatch(/greater than 0/);
  });
  it('rejects an interval end before its start', () => expect(validateConfig({ ...ok, intervalEnd: '2025-12-31' })['intervalEnd']).toMatch(/before/));
  it('validates optional emails', () => {
    expect(validateConfig({ ...ok, trainingApproverEmail: 'nope' })['trainingApproverEmail']).toBeTruthy();
    expect(validateConfig({ ...ok, financeApproverEmail: '' })).toEqual({});
  });
});

describe('item 1.1e: other forms', () => {
  it('date ranges', () => {
    expect(validateDateRange('', '')).toEqual({});
    expect(validateDateRange('2026-02-01', '2026-01-01')['to']).toBeTruthy();
    expect(validateDateRange('bad', '')['from']).toBeTruthy();
  });
  it('login needs both fields', () => { expect(Object.keys(validateLogin('', '')).sort()).toEqual(['login', 'password']); expect(validateLogin('a', 'b')).toEqual({}); });
});
