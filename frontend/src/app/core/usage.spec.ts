import { describe, expect, it } from 'vitest';
import { Message, Usage } from './assistant';
import { sumUsage, usageOf } from './usage';

const u = (over: Partial<Usage> = {}): Usage => ({ toolCalls: 1, toolMs: 10, inputTokens: 100, outputTokens: 20, costEur: 0.5, ...over });
const msg = (meta: Message['meta'], role: Message['role'] = 'assistant'): Message => ({ id: 'x', role, content: '', status: 'COMPLETE', meta });

describe('usage strip totals', () => {
  it('adds up the answers of a conversation, with the answers they replaced', () => {
    const t = sumUsage([msg({ usage: u(), replacedUsage: [u()] }), msg({ usage: u({ toolCalls: 2 }) }), msg(undefined, 'user')].flatMap(usageOf));
    expect(t).toMatchObject({ toolCalls: 4, toolMs: 30, tokens: 360, costEur: 1.5, partial: false });
  });
  it('shows no cost when a price is missing, and marks an unknown call as partial', () => {
    expect(sumUsage([u(), u({ costEur: null })]).costEur).toBeNull();
    expect(sumUsage([]).costEur).toBeNull();
    expect(sumUsage([u(), u({ partial: true })]).partial).toBe(true);
  });
  it('counts tool calls while an answer is still running, without losing the known cost', () => {
    const t = sumUsage([u(), { toolCalls: 1, toolMs: 5, inputTokens: 0, outputTokens: 0 }]);
    expect(t).toMatchObject({ toolCalls: 2, toolMs: 15, costEur: 0.5 });
  });
  it('never invents tokens for an older model answer', () => {
    const t = sumUsage(usageOf(msg({ mode: 'MODEL', steps: [{ tool: 'a', label: 'a', status: 'DONE', durationMs: 7 }] })));
    expect(t).toMatchObject({ toolCalls: 1, toolMs: 7, tokens: 0, partial: true, costEur: null });
  });
});
