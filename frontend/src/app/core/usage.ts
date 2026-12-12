import { Message, Usage } from './assistant';

export interface UsageTotals { toolCalls: number; toolMs: number; tokens: number; inputTokens: number; outputTokens: number; costEur: number | null; partial: boolean }

/** What one stored answer spent, including any answer it replaced (regenerate, edit). */
export function usageOf(m: Message): Usage[] {
  if (m.role !== 'assistant') return [];
  const meta = m.meta;
  const own: Usage[] = meta?.usage ? [meta.usage]
    // answers saved before usage was recorded: the tools are known, the tokens of a model answer are not
    : meta?.steps?.length ? [{ toolCalls: meta.steps.length, toolMs: meta.steps.reduce((n, s) => n + (s.durationMs ?? 0), 0), inputTokens: 0, outputTokens: 0, costEur: null, partial: meta.mode === 'MODEL' }] : [];
  return [...(meta?.replacedUsage ?? []), ...own];
}

/** Totals for a conversation. The cost is unknown (null) as soon as one entry has no price; it is never guessed. */
export function sumUsage(list: Usage[]): UsageTotals {
  const t: UsageTotals = { toolCalls: 0, toolMs: 0, tokens: 0, inputTokens: 0, outputTokens: 0, costEur: null, partial: false };
  let cost = 0, priced = 0, unpriced = false;
  for (const u of list) {
    t.toolCalls += u.toolCalls ?? 0; t.toolMs += u.toolMs ?? 0; t.inputTokens += u.inputTokens ?? 0; t.outputTokens += u.outputTokens ?? 0;
    t.partial ||= !!u.partial;
    if (u.costEur === undefined) continue;   // still running: no price yet
    if (u.costEur === null) unpriced = true; else { cost += Number(u.costEur); priced++; }
  }
  t.tokens = t.inputTokens + t.outputTokens;
  t.costEur = priced && !unpriced ? cost : null;
  return t;
}
