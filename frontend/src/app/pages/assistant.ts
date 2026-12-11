import { Tx } from '../core/tx.pipe';
import { shouldSend } from '../core/validators';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, effect, inject, signal, viewChild } from '@angular/core';
import { Api, toProblem } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { Badge, Button, Icon, Panel, Spinner, Textarea } from '../ui';

interface Msg { role: 'user' | 'assistant'; content: string; status?: string; mode?: string; steps?: { tool: string; availability: string }[]; evidence?: string[]; executionId?: string; period?: string }
interface Execution { id: string; conversationId: string; status: string; answer?: string; mode?: string; steps?: { tool: string; availability: string }[]; evidence?: string[]; period?: string; aiModelAvailable?: boolean; error?: string }

const SUGGESTIONS: Record<string, string[]> = {
  EMPLOYEE: ['What is my next deadline?', 'Which mandatory trainings am I missing?', 'Do I have certifications expiring soon?'],
  MANAGER: ['Who in my team is non-compliant?', 'Which team members have overdue mandatory training?', 'How is my team doing overall?'],
  TRAINING: ['What is the overall compliance rate?', 'Which business units have the lowest compliance?', 'How many training requests are pending?'],
};

/** Chat with the grounded assistant. Answers are numbers-checked on the server; each shows the tools used and evidence ids. */
@Component({
  selector: 'app-assistant',
  imports: [Tx, PageFrame, Panel, Textarea, Button, Icon, Badge, Spinner],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Assistant" subtitle="Ask about your own scope. Answers come from the same data and permissions as the screens, never from guesses.">
      <div actions><button ui-button (click)="newChat()">{{ 'New conversation' | tx }}</button></div>
      <ui-panel>
        <div class="log" role="log" aria-live="polite" aria-label="Conversation" #log>
          @for (m of msgs(); track $index) {
            <div class="msg" [class.me]="m.role === 'user'">
              <div class="bubble">
                <p>{{ m.content }}</p>
                @if (m.role === 'assistant' && m.status === 'COMPLETE') {
                  <details>
                    <summary>How was this answered?</summary>
                    <p class="meta">Mode: <ui-badge [tone]="m.mode === 'MODEL' ? 'accent' : 'neutral'">{{ m.mode === 'MODEL' ? 'Model-phrased' : 'Deterministic' }}</ui-badge>
                      @if (m.period) { · Period: {{ m.period }} }</p>
                    @if (m.steps?.length) { <p class="meta">Tools: @for (s of m.steps; track s.tool) { <code>{{ s.tool }}</code> }</p> }
                    @if (m.evidence?.length) { <p class="meta">Evidence: {{ m.evidence!.length }} record(s)</p> }
                  </details>
                }
              </div>
            </div>
          } @empty {
            <div class="sugg"><p>Try one of these:</p>
              @for (s of suggestions(); track s) { <button ui-button variant="soft" size="sm" (click)="ask(s)">{{ s }}</button> }
            </div>
          }
          @if (busy()) { <div class="msg"><div class="bubble"><ui-spinner [size]="16" label="Working" /> Working on it…
            <button ui-button size="sm" variant="ghost" (click)="cancel()">{{ 'Cancel' | tx }}</button></div></div> }
        </div>
        <form class="compose" (submit)="$event.preventDefault(); ask(text())">
          <ui-textarea label="Your question" [rows]="2" [(value)]="text" hint="Enter to send, Shift+Enter for a new line" (keydown)="onKey($event)" />
          <button ui-button variant="primary" type="submit" [disabled]="!text().trim() || busy()"><ui-icon name="send" [size]="16" /> Send</button>
        </form>
        @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
      </ui-panel>
    </app-page>
  `,
  styles: `
    .log { display: flex; flex-direction: column; gap: 12px; min-height: 260px; max-height: 56vh; overflow: auto; padding-bottom: 8px; }
    .msg { display: flex; } .msg.me { justify-content: flex-end; }
    .bubble { max-width: min(640px, 92%); padding: 10px 14px; border-radius: 14px; background: var(--surface); border: 1px solid var(--line); }
    .me .bubble { background: var(--brand); color: var(--on-brand); border-color: transparent; }
    .meta { font-size: 13px; color: var(--ink-3); margin-top: 6px; } code { font-family: var(--font-mono); font-size: 12px; margin-right: 6px; }
    details { margin-top: 8px; } summary { cursor: pointer; font-size: 13px; color: var(--ink-3); }
    .sugg { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; color: var(--ink-3); }
    .compose { display: flex; gap: 12px; align-items: flex-end; margin-top: 12px; } .compose ui-textarea { flex: 1; }
    .err { color: var(--danger); margin-top: 8px; }
  `,
})
export class Assistant {
  protected onKey(e: KeyboardEvent): void {
    if (!shouldSend(e)) return;
    e.preventDefault();
    if (this.text().trim() && !this.busy()) this.ask(this.text());
  }
  private readonly api = inject(Api); private readonly auth = inject(Auth);
  protected readonly msgs = signal<Msg[]>([]); protected readonly text = signal(''); protected readonly busy = signal(false); protected readonly error = signal('');
  private conversationId: string | null = null; private currentExec: string | null = null; private timer: ReturnType<typeof setTimeout> | null = null;
  private readonly log = viewChild<ElementRef<HTMLElement>>('log');
  protected suggestions = () => SUGGESTIONS[this.auth.role() ?? 'EMPLOYEE'] ?? [];

  constructor() {
    inject(DestroyRef).onDestroy(() => this.stopPoll());
    effect(() => { this.auth.epoch(); this.newChat(); });   // a role switch must never leave another role's conversation on screen
    effect(() => { this.msgs(); queueMicrotask(() => { const el = this.log()?.nativeElement; if (el) el.scrollTop = el.scrollHeight; }); });
  }
  protected newChat(): void { this.stopPoll(); this.msgs.set([]); this.conversationId = null; this.currentExec = null; this.busy.set(false); this.error.set(''); }
  private stopPoll(): void { if (this.timer) clearTimeout(this.timer); this.timer = null; }

  protected ask(q: string): void {
    const message = q.trim();
    if (!message || this.busy()) return;
    this.msgs.update((m) => [...m, { role: 'user', content: message }]); this.text.set(''); this.busy.set(true); this.error.set('');
    this.api.post<{ executionId: string; conversationId: string }>('/ai/chat', { message, conversationId: this.conversationId }).subscribe({
      next: (r) => { this.conversationId = r.conversationId; this.currentExec = r.executionId; this.poll(r.executionId, 0); },
      error: (e) => { this.busy.set(false); this.error.set(toProblem(e).detail); },
    });
  }
  private poll(id: string, n: number): void {
    this.timer = setTimeout(() => this.api.get<Execution>(`/ai/executions/${id}`).subscribe({
      next: (e) => {
        if (id !== this.currentExec) return;
        if (e.status === 'PENDING' || e.status === 'RUNNING') { if (n > 120) { this.busy.set(false); this.error.set('The assistant is taking too long. Try again.'); } else this.poll(id, n + 1); return; }
        this.busy.set(false);
        if (e.status === 'COMPLETE') this.msgs.update((m) => [...m, { role: 'assistant', content: e.answer ?? '', status: 'COMPLETE', mode: e.mode, steps: e.steps, evidence: e.evidence, period: e.period, executionId: e.id }]);
        else this.error.set(e.status === 'CANCELLED' ? 'Cancelled.' : (e.error ?? 'The assistant could not answer. Try rephrasing.'));
      },
      error: (er) => { this.busy.set(false); this.error.set(toProblem(er).detail); },
    }), n === 0 ? 150 : 600);
  }
  protected cancel(): void {
    if (!this.currentExec) return;
    const id = this.currentExec; this.currentExec = null; this.stopPoll(); this.busy.set(false);
    this.api.post(`/ai/executions/${id}/cancel`).subscribe({ error: () => undefined });
  }
}
void [Query];
