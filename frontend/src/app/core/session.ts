/** Seconds before expiry at which the "Stay signed in" dialog appears. */
export const WARN_SECONDS = 120;
/** If the dialog is dismissed without a choice it returns after this many seconds (while time remains). */
export const SNOOZE_SECONDS = 30;

export type SessionPhase = 'ok' | 'warn' | 'expired';

export function sessionPhase(expiresAtMs: number | null, nowMs: number): { phase: SessionPhase; remaining: number } {
  if (expiresAtMs === null) return { phase: 'ok', remaining: Infinity };
  const remaining = Math.max(0, Math.ceil((expiresAtMs - nowMs) / 1000));
  return { phase: remaining <= 0 ? 'expired' : remaining <= WARN_SECONDS ? 'warn' : 'ok', remaining };
}
export function mmss(seconds: number): string {
  const s = Math.max(0, Math.floor(seconds));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
}
