/** Assistant client helpers: types, history grouping, composer parsing and the server-sent-event reader. Pure functions are unit-tested. */

export interface Conv { id: string; title: string; pinned: boolean; role: string; createdAt: string; updatedAt: string }
export interface Step { tool: string; label: string; status: 'RUNNING' | 'DONE' | 'FAILED'; durationMs?: number; records?: number; availability?: string; error?: string }
export interface Col { key: string; label: string; kind: 'text' | 'date' | 'status' | 'number' | 'link' | 'eur' | 'hours' | 'url' }
export type Block =
  | { type: 'stats'; tiles: { label: string; value: string | number; tone?: string }[] }
  | { type: 'table'; title: string; columns: Col[]; rows: Record<string, unknown>[]; total: number; link?: { route: string; label: string } }
  | { type: 'pills'; items: { label: string; date: string; status?: string }[] }
  | { type: 'chips'; title?: string; items: string[] };
export interface FollowUp { kind: 'ask' | 'open'; label: string; route?: string }
export interface SourceRef { label: string; route: string }
export interface ActionRef { id: string; kind: string; title: string; status: 'PROPOSED' | 'CONFIRMED' | 'DISMISSED' | 'FAILED' | 'RESOLVED'; result?: Record<string, unknown> }
/** What the model really reported for one answer. {@code partial}: a call was made and its usage is unknown. */
export interface Usage { toolCalls: number; toolMs: number; inputTokens: number; outputTokens: number; costEur?: number | null; partial?: boolean }
export interface Meta { mode?: string; period?: string; steps?: Step[]; evidenceCount?: number; evidence?: string[]; asOf?: string; refused?: string; suggestions?: string[]; aiModelAvailable?: boolean; lang?: 'en' | 'fr' | 'pt'; usage?: Usage; replacedUsage?: Usage[] }
export interface Message {
  id: string; role: 'user' | 'assistant'; content: string | null; status: string; createdAt?: string; meta?: Meta;
  blocks?: Block[]; followUps?: FollowUp[]; sources?: SourceRef[]; actions?: ActionRef[]; feedback?: { rating: 'UP' | 'DOWN'; reason?: string };
}
export interface Capabilities { role: string; canDo: string[]; cannotDo: string[]; starters: Record<string, string[]>; slashCommands: { command: string; question: string }[]; mentions: boolean; asOf: string; maxInput: number; retentionDays: number }

// ------------------------------------------------------------------ history grouping
export interface Group { label: 'Pinned' | 'Today' | 'Yesterday' | 'Last 7 days' | 'Older'; items: Conv[] }

const day = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();

/** Pinned first, then Today / Yesterday / Last 7 days / Older by last activity. Empty groups are dropped; order inside a group is newest first. */
export function groupConversations(list: Conv[], now: Date = new Date()): Group[] {
  const groups: Group[] = [{ label: 'Pinned', items: [] }, { label: 'Today', items: [] }, { label: 'Yesterday', items: [] }, { label: 'Last 7 days', items: [] }, { label: 'Older', items: [] }];
  const today = day(now), DAY = 86_400_000;
  for (const c of [...list].sort((a, b) => Date.parse(b.updatedAt) - Date.parse(a.updatedAt))) {
    const t = day(new Date(c.updatedAt));
    const g = c.pinned ? 0 : t >= today ? 1 : t >= today - DAY ? 2 : t >= today - 7 * DAY ? 3 : 4;
    groups[g].items.push(c);
  }
  return groups.filter((g) => g.items.length > 0);
}

export function timeLabel(iso: string, now: Date = new Date(), locale?: string): string {
  const d = new Date(iso);
  return day(d) === day(now) ? d.toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit' }) : d.toLocaleDateString(locale, { day: '2-digit', month: 'short' });
}

// ------------------------------------------------------------------ composer
/** "/deadline" (alone, or followed by nothing else) becomes the question defined by the server for the role; anything else is left alone. */
export function expandSlash(text: string, caps: Pick<Capabilities, 'slashCommands'> | null): string | null {
  const t = text.trim();
  const hit = caps?.slashCommands.find((s) => s.command === t.toLowerCase());
  return hit ? hit.question : null;
}

/** Slash commands matching what has been typed so far, shown as a menu while the text starts with "/" and has no space. */
export function slashMatches(text: string, caps: Pick<Capabilities, 'slashCommands'> | null): { command: string; question: string }[] {
  if (!caps || !text.startsWith('/') || /\s/.test(text)) return [];
  return caps.slashCommands.filter((s) => s.command.startsWith(text.toLowerCase()));
}

/** The "@name" being typed at the caret, if any (managers and Training only). */
export function mentionAt(text: string, caret: number): { query: string; start: number } | null {
  const before = text.slice(0, caret);
  // a name may be typed with spaces ("@Adriana Est"): up to two more words still belong to the mention
  const m = /(?:^|\s)@((?:[^\s@]{1,40}(?: [^\s@]{0,40}){0,2})?)$/.exec(before);
  return m ? { query: m[1], start: caret - m[1].length - 1 } : null;
}

export function applyMention(text: string, at: { start: number; query: string }, name: string): { text: string; caret: number } {
  const end = at.start + 1 + at.query.length;
  const inserted = '@' + name.replace(/\s+/g, '') + ' ';
  return { text: text.slice(0, at.start) + inserted + text.slice(end), caret: at.start + inserted.length };
}

// ------------------------------------------------------------------ light markdown
/** Answers may use bold, code, links and lists. They are parsed into plain parts and rendered by the template: never as HTML. */
export interface MdSpan { t: 'text' | 'b' | 'code' | 'a' | 'link'; v: string; href?: string }
export interface MdBlock { t: 'p' | 'ul' | 'ol' | 'table'; items: MdSpan[][]; head?: MdSpan[][]; rows?: MdSpan[][][] }

/** A path inside this app: one leading slash, so never another host, a protocol or a backslash trick. */
export function isInternalPath(href: string): boolean { return /^\/(?![\/\\])[\w\-./?=&%:]*$/.test(href); }

export function mdSpans(line: string): MdSpan[] {
  const out: MdSpan[] = []; const re = /\*\*([^*]+)\*\*|`([^`]+)`|\[([^\]]+)\]\(([^\s)]+)\)/g; let last = 0; let m: RegExpExecArray | null;
  const text = (v: string) => { const prev = out.at(-1); if (prev?.t === 'text') prev.v += v; else if (v) out.push({ t: 'text', v }); };
  while ((m = re.exec(line))) {
    text(line.slice(last, m.index));
    if (m[1]) out.push({ t: 'b', v: m[1] });
    else if (m[2]) out.push({ t: 'code', v: m[2] });
    else if (/^https?:\/\//.test(m[4])) out.push({ t: 'a', v: m[3], href: m[4] });
    else if (isInternalPath(m[4])) out.push({ t: 'link', v: m[3], href: m[4] });
    else text(m[0]);   // javascript:, data:, //host… stay plain text
    last = re.lastIndex;
  }
  text(line.slice(last));
  return out;
}

const cells = (line: string): string[] => line.trim().replace(/^\||\|$/g, '').split(/(?<!\\)\|/).map((c) => c.trim().replace(/\\\|/g, '|'));
const isDivider = (line: string | undefined): boolean => !!line && line.includes('|') && cells(line).every((c) => /^:?-{2,}:?$/.test(c));

export function mdBlocks(text: string): MdBlock[] {
  const out: MdBlock[] = [];
  const lines = text.split('\n');
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].replace(/^#{1,6}\s+/, '').trimEnd(); if (!line.trim()) continue;
    // a table is a header row, a |---| divider and the rows under it
    if (line.trim().startsWith('|') && isDivider(lines[i + 1])) {
      const head = cells(line).map(mdSpans), rows: MdSpan[][][] = [];
      for (i += 2; i < lines.length && lines[i].trim().startsWith('|'); i++) { const r = cells(lines[i]); rows.push(head.map((_, n) => mdSpans(r[n] ?? ''))); }
      i--; out.push({ t: 'table', items: [], head, rows }); continue;
    }
    const ul = /^\s*[-*•]\s+(.*)$/.exec(line), ol = /^\s*\d{1,2}[.)]\s+(.*)$/.exec(line);
    const t = ul ? 'ul' : ol ? 'ol' : 'p', item = mdSpans(ul?.[1] ?? ol?.[1] ?? line);
    const prev = out.at(-1);
    if (t !== 'p' && prev?.t === t) prev.items.push(item); else out.push({ t, items: [item] });
  }
  return out;
}

// ------------------------------------------------------------------ SSE
export interface StreamEvent { event: string; data: any }

/** Incremental parser: feed text chunks, get the complete events and keep the unfinished tail for the next chunk. */
export function parseSse(buffer: string): { events: StreamEvent[]; rest: string } {
  const events: StreamEvent[] = [];
  const frames = buffer.replace(/\r\n/g, '\n').split('\n\n');
  const rest = frames.pop() ?? '';
  for (const f of frames) {
    let event = 'message'; const data: string[] = [];
    for (const line of f.split('\n')) {
      if (line.startsWith('event:')) event = line.slice(6).trim();
      else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''));
    }
    if (data.length) { try { events.push({ event, data: JSON.parse(data.join('\n')) }); } catch { /* ignore a malformed frame */ } }
  }
  return { events, rest };
}

export class StreamError extends Error { constructor(public status: number, public code: string, message: string) { super(message); } }

/** POSTs and reads the event stream. Resolves when the stream ends; rejects with StreamError for an HTTP problem. Abort through the signal. */
export async function readStream(url: string, token: () => string | null, refresh: () => Promise<boolean>, body: unknown, signal: AbortSignal, onEvent: (e: StreamEvent) => void): Promise<void> {
  const go = () => fetch(url, { method: 'POST', signal, headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream', Authorization: `Bearer ${token()}` }, body: JSON.stringify(body) });
  let res = await go();
  if (res.status === 401 && await refresh()) res = await go();
  if (!res.ok || !res.body) {
    let p: any = null; try { p = await res.json(); } catch { /* not json */ }
    throw new StreamError(res.status, p?.code ?? 'ERROR', p?.detail ?? res.statusText);
  }
  const reader = res.body.getReader(); const dec = new TextDecoder(); let buf = '';
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    buf += dec.decode(value, { stream: true });
    const r = parseSse(buf); buf = r.rest; r.events.forEach(onEvent);
  }
}

export const prefersReducedMotion = (): boolean => typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
