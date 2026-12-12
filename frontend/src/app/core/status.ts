import { BadgeTone } from '../ui';

const TONES: Record<string, BadgeTone> = {
  WITHDRAWN: 'neutral', RESOLVED: 'neutral',
  COMPLIANT: 'success', COMPLETED: 'success', APPROVED: 'success', VALIDATED: 'success', AVAILABLE: 'success', Active: 'success', ACTIVE: 'success', COMPLETE: 'success', VALID: 'success', SUSPENDED: 'warning',
  AT_RISK: 'warning', PENDING: 'warning', IN_PROGRESS: 'accent', UNRESOLVED: 'warning', PARTIAL: 'warning', MANDATORY: 'brand', PENDING_STAGE: 'warning',
  NON_COMPLIANT: 'danger', NOT_COMPLETED: 'danger', REJECTED: 'danger', EXPIRED: 'danger', FAILED: 'danger', ERROR: 'danger', UNAVAILABLE: 'danger', DENIED: 'danger',
  // training and requests
  NOT_STARTED: 'warning', VOLUNTARY: 'success', ENROLLED: 'success', RECOMMENDED: 'accent', ASSIGNED: 'brand', REQUESTED: 'warning', ACCEPTED: 'success', NOT_COMPLETE: 'warning',
  FREE: 'success', NEEDS_A_REQUEST: 'warning', NOT_ASSIGNED: 'warning',
  // approvals: the stage a request waits at, and its SLA
  MANAGER: 'brand', TRAINING: 'brand', FINANCE: 'brand', ESCALATED: 'danger', DELEGATED: 'accent', ON_TIME: 'success',
  // budget, audit, imports
  OK: 'success', OVER_BUDGET: 'danger', NO_BUDGET: 'warning', WARNING: 'warning', INFO: 'neutral',
  // workforce signals
  HIRE_SENIORS: 'danger', TRAIN_TO_SENIOR: 'warning', PROMOTE: 'brand', GROW_JUNIORS: 'accent', BALANCED: 'success',
};
/** Codes whose plain-English label is not just the code in sentence case. */
const LABELS: Record<string, string> = {
  HIRE_SENIORS: 'Hire seniors', TRAIN_TO_SENIOR: 'Train towards senior', PROMOTE: 'Review for promotion', GROW_JUNIORS: 'Hire juniors', OK: 'OK', ON_TIME: 'On time',
};
export function tone(s: string | null | undefined): BadgeTone { return (s && TONES[s]) || 'neutral'; }
export function label(s: string | null | undefined): string {
  if (!s) return '—';
  if (LABELS[s]) return translate(LABELS[s]);
  return translate(s.replace(/_/g, ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase()));
}
export function pct(v: { display?: string; available?: boolean } | null | undefined): string {
  return v && v.available !== false ? `${v.display}%` : 'N/A';
}

/** Set once by I18n so the static label() helper returns translated text. Templates stay reactive because tx reads the language signal. */
let translate: (s: string) => string = (s) => s;
export function bindTranslator(fn: (s: string) => string): void { translate = fn; }
