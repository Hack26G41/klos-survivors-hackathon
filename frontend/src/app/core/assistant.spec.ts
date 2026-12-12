import { describe, expect, it } from 'vitest';
import { Conv, applyMention, expandSlash, groupConversations, isInternalPath, mdBlocks, mdSpans, mentionAt, parseSse, slashMatches, timeLabel } from './assistant';

const NOW = new Date(2026, 11, 12, 10, 0, 0);
const at = (daysAgo: number, h = 9) => new Date(2026, 11, 12 - daysAgo, h, 0, 0).toISOString();
const c = (id: string, daysAgo: number, pinned = false): Conv => ({ id, title: id, pinned, role: 'EMPLOYEE', createdAt: at(daysAgo), updatedAt: at(daysAgo) });

describe('4.1 history grouping', () => {
  it('groups into Pinned, Today, Yesterday, Last 7 days and Older, dropping empty groups', () => {
    const g = groupConversations([c('old', 30), c('week', 4), c('yday', 1), c('today', 0), c('pin', 20, true)], NOW);
    expect(g.map((x) => x.label)).toEqual(['Pinned', 'Today', 'Yesterday', 'Last 7 days', 'Older']);
    expect(g.map((x) => x.items[0].id)).toEqual(['pin', 'today', 'yday', 'week', 'old']);
    expect(groupConversations([c('a', 0)], NOW).map((x) => x.label)).toEqual(['Today']);
    expect(groupConversations([], NOW)).toEqual([]);
  });
  it('sorts newest first inside a group and treats 7 days ago as the last-7-days group', () => {
    const g = groupConversations([c('a', 0, false), { ...c('b', 0), updatedAt: at(0, 12) }], NOW);
    expect(g[0].items.map((x) => x.id)).toEqual(['b', 'a']);
    expect(groupConversations([c('edge', 7)], NOW)[0].label).toBe('Last 7 days');
    expect(groupConversations([c('edge', 8)], NOW)[0].label).toBe('Older');
  });
  it('shows a time for today and a date for earlier days', () => {
    expect(timeLabel(at(0, 9), NOW, 'en-GB')).toMatch(/09:00/);
    expect(timeLabel(at(3), NOW, 'en-GB')).toMatch(/09 Dec/);
  });
});

describe('4.2 composer: slash commands and mentions', () => {
  const caps = { slashCommands: [{ command: '/deadline', question: 'What is my next deadline?' }, { command: '/missing', question: 'Which mandatory trainings am I missing?' }] };
  it('expands only an exact command', () => {
    expect(expandSlash('/deadline', caps)).toBe('What is my next deadline?');
    expect(expandSlash(' /DEADLINE ', caps)).toBe('What is my next deadline?');
    expect(expandSlash('/deadline now', caps)).toBeNull();
    expect(expandSlash('/unknown', caps)).toBeNull();
    expect(expandSlash('hello', null)).toBeNull();
  });
  it('lists matching commands while typing the first word', () => {
    expect(slashMatches('/', caps).length).toBe(2);
    expect(slashMatches('/d', caps).map((s) => s.command)).toEqual(['/deadline']);
    expect(slashMatches('/deadline ', caps)).toEqual([]);
    expect(slashMatches('hi /d', caps)).toEqual([]);
  });
  it('finds the mention being typed at the caret and replaces it with the picked name', () => {
    expect(mentionAt('How is @ad', 10)).toEqual({ query: 'ad', start: 7 });
    expect(mentionAt('mail a@b.com', 12)).toBeNull();
    expect(mentionAt('no mention', 5)).toBeNull();
    expect(mentionAt('show @Adriana Est', 17)).toEqual({ query: 'Adriana Est', start: 5 });
    const at1 = mentionAt('How is @ad doing', 10)!;
    const r = applyMention('How is @ad doing', at1, 'Adriana Ramos');
    expect(r.text.startsWith('How is @AdrianaRamos ')).toBe(true);
    expect(r.text.endsWith('doing')).toBe(true);
  });
});

describe('4.3 stream parser', () => {
  it('parses complete frames and keeps a partial frame for the next chunk', () => {
    const a = parseSse('event:phase\ndata: {"id":"UNDERSTAND"}\n\nevent:token\ndata: {"te');
    expect(a.events).toEqual([{ event: 'phase', data: { id: 'UNDERSTAND' } }]);
    const b = parseSse(a.rest + 'xt":"Hi "}\n\n');
    expect(b.events).toEqual([{ event: 'token', data: { text: 'Hi ' } }]);
    expect(b.rest).toBe('');
  });
  it('handles CRLF, a missing space after the colon, and ignores malformed or empty frames', () => {
    const r = parseSse('event:done\r\ndata:{"ok":true}\r\n\r\nevent:x\ndata: not json\n\n: comment\n\n');
    expect(r.events).toEqual([{ event: 'done', data: { ok: true } }]);
  });
  it('joins multi-line data', () => {
    expect(parseSse('event:a\ndata: {"x":\ndata: 1}\n\n').events[0].data).toEqual({ x: 1 });
  });
});

describe('markdown tables and links', () => {
  it('turns a pipe table into a table block and keeps the text around it', () => {
    const b = mdBlocks('Courses:\n| Course | Hours |\n|---|---:|\n| **Python** | 5 |\n| Java | 3 |\nDone.');
    expect(b.map((x) => x.t)).toEqual(['p', 'table', 'p']);
    expect(b[1].head!.map((h) => h[0].v)).toEqual(['Course', 'Hours']);
    expect(b[1].rows!.map((r) => r.map((c) => c[0].v))).toEqual([['Python', '5'], ['Java', '3']]);
    expect(b[1].rows![0][0][0].t).toBe('b');
  });
  it('leaves a lone pipe line as text', () => { expect(mdBlocks('| not a table |')[0].t).toBe('p'); });
  it('links inside the app, and nowhere else by a trick', () => {
    expect(mdSpans('see [my team](/manager/team?status=AT_RISK)')[1]).toEqual({ t: 'link', v: 'my team', href: '/manager/team?status=AT_RISK' });
    expect(mdSpans('[docs](https://example.com/a)')[0].t).toBe('a');
    for (const href of ['//evil.example', '/\\evil.example', 'javascript:alert(1)', 'data:text/html,x']) {
      expect(isInternalPath(href)).toBe(false);
      expect(mdSpans(`[x](${href})`).some((s) => s.t === 'a' || s.t === 'link')).toBe(false);
    }
  });
});
