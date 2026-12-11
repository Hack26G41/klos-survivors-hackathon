/** Pure form rules shared by components and tests. Messages are shown inline next to the field. */
export type FieldErrors = Record<string, string>;

const NUMBER = /^\d+(\.\d+)?$/;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

export function isNonNegativeNumber(v: string): boolean {
  return NUMBER.test((v ?? '').trim());
}

export interface RequestForm {
  target: 'course' | 'certification';
  courseId: string;
  certificationId: string;
  cost: string;
  hours: string;
  justification: string;
}

/** Exactly one of course or certification; justification required; cost and duration numbers >= 0. */
export function validateRequest(f: RequestForm): FieldErrors {
  const e: FieldErrors = {};
  const course = (f.courseId ?? '').trim(), cert = (f.certificationId ?? '').trim();
  if (f.target === 'course') { if (!course) e['courseId'] = 'Choose a course from the catalogue.'; if (cert) e['courseId'] = 'Choose either a course or a certification, not both.'; }
  else { if (!cert) e['certificationId'] = 'Choose one of your certifications.'; if (course) e['certificationId'] = 'Choose either a course or a certification, not both.'; }
  if (!(f.justification ?? '').trim()) e['justification'] = 'Explain why you need this training.';
  if (!isNonNegativeNumber(f.cost)) e['costEur'] = 'Enter a number, 0 or more.';
  if (!isNonNegativeNumber(f.hours)) e['durationHours'] = 'Enter a number of hours, 0 or more.';
  return e;
}

export interface CertificationForm { name: string; issuer: string; obtained: string; expires: string; evidence: string }

export function validateCertification(f: CertificationForm): FieldErrors {
  const e: FieldErrors = {};
  if (!(f.name ?? '').trim()) e['name'] = 'Enter the certification name.';
  if (!(f.issuer ?? '').trim()) e['issuer'] = 'Enter who issued it.';
  if (!ISO_DATE.test(f.obtained ?? '')) e['obtainedDate'] = 'Choose the date it was obtained.';
  if (!ISO_DATE.test(f.expires ?? '')) e['expirationDate'] = 'Choose the expiry date.';
  else if (ISO_DATE.test(f.obtained ?? '') && f.expires < f.obtained) e['expirationDate'] = 'The expiry date cannot be before the obtained date.';
  if (!(f.evidence ?? '').trim()) e['evidenceReference'] = 'Enter a reference to the evidence.';
  return e;
}

const CODE_TEXT: Record<string, string> = {
  VALIDATION_FAILED: 'Some fields need your attention. Please check the highlighted fields.',
  REQUIRED_FIELDS_MISSING: 'Some required fields are missing.',
  COURSE_SUSPENDED: 'This offer is suspended and cannot be requested or enrolled in.',
  COURSE_INACTIVE: 'This course is not active.',
  COURSE_NOT_FREE: 'Only free courses allow direct enrolment. Submit a training request instead.',
  ALREADY_ENROLLED: 'You are already enrolled in this course.',
  STALE_VERSION: 'This item changed while you were editing. Reload it and try again.',
  STALE_REVISION: 'The configuration changed. Reload and try again.',
  APPROVAL_STAGE_MISMATCH: 'This request is not at your approval stage.',
  TARGET_DATE_REQUIRED: 'A mandatory assignment needs a target date.',
  NO_TARGETS: 'Select at least one person.',
  UNAUTHENTICATED: 'Your session has ended. Please sign in again.',
  NETWORK: 'The server is unreachable. Check your connection and try again.',
  INTERNAL_ERROR: 'Something went wrong on our side. Please try again.',
};

/** Human-readable text for an API error code; never shows a raw code. */
export function humanizeCode(code: string, detail?: string): string {
  if (CODE_TEXT[code]) return CODE_TEXT[code];
  if (detail && !/^[A-Z0-9_]+$/.test(detail)) return detail;
  return code.replace(/_/g, ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) + '.';
}

/** Maps server field names onto form field names (server uses costEur, expirationDate...). */
export function mapServerErrors(server: FieldErrors | undefined, known: string[], alias: Record<string, string> = {}): FieldErrors {
  const out: FieldErrors = {};
  for (const [k, v] of Object.entries(server ?? {})) {
    const key = alias[k] ?? k;
    if (known.includes(key)) out[key] = v.charAt(0).toUpperCase() + v.slice(1) + (/[.!?]$/.test(v) ? '' : '.');
  }
  return out;
}

/** Enter sends, Shift+Enter inserts a newline, Ctrl/Cmd+Enter also sends. Never while an IME is composing. */
export function shouldSend(e: { key: string; shiftKey: boolean; ctrlKey: boolean; metaKey: boolean; isComposing?: boolean }): boolean {
  if (e.key !== 'Enter' || e.isComposing) return false;
  if (e.ctrlKey || e.metaKey) return true;
  return !e.shiftKey;
}

export function formatDateTime(iso: string | null | undefined, locale?: string): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return String(iso);
  return new Intl.DateTimeFormat(locale, { year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false }).format(d);
}
