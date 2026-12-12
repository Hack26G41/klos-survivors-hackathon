import { BadgeTone } from '../ui';

const TONES: Record<string, BadgeTone> = {
  WITHDRAWN: 'neutral', RESOLVED: 'neutral',
  COMPLIANT: 'success', COMPLETED: 'success', APPROVED: 'success', VALIDATED: 'success', AVAILABLE: 'success', Active: 'success', ACTIVE: 'success', COMPLETE: 'success', VALID: 'success', SUSPENDED: 'warning',
  AT_RISK: 'warning', PENDING: 'warning', IN_PROGRESS: 'accent', UNRESOLVED: 'warning', PARTIAL: 'warning', MANDATORY: 'brand', PENDING_STAGE: 'warning',
  NON_COMPLIANT: 'danger', NOT_COMPLETED: 'danger', REJECTED: 'danger', EXPIRED: 'danger', FAILED: 'danger', ERROR: 'danger', UNAVAILABLE: 'danger', DENIED: 'danger',
};
export function tone(s: string | null | undefined): BadgeTone { return (s && TONES[s]) || 'neutral'; }
export function label(s: string | null | undefined): string {
  if (!s) return '—';
  return translate(s.replace(/_/g, ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase()));
}
export function pct(v: { display?: string; available?: boolean } | null | undefined): string {
  return v && v.available !== false ? `${v.display}%` : 'N/A';
}

/** Set once by I18n so the static label() helper returns translated text. Templates stay reactive because tx reads the language signal. */
let translate: (s: string) => string = (s) => s;
export function bindTranslator(fn: (s: string) => string): void { translate = fn; }
