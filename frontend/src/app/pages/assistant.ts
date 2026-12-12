import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, effect, inject, signal, viewChild } from '@angular/core';
import { Observable, Subscription, of } from 'rxjs';
import { idemKey } from '../core/act';
import { Api, toProblem } from '../core/api';
import { Auth } from '../core/auth';
import { Query } from '../core/query';
import { PageFrame } from '../shared/page';
import { RequestCourse, RequestDialog } from '../shared/request-dialog';
import { Badge, Button, Icon, Modal, Panel, Spinner, Textarea } from '../ui';

type MessageRole = 'user' | 'assistant';
interface Msg {
  role: MessageRole;
  content: string;
  status?: string;
  mode?: string;
  tools?: string;
  evidence?: string[];
  period?: string;
  courses?: CatalogueCourse[];
  action?: ProposedAction;
}
interface AnswerDetails {
  mode?: string;
  steps?: { tool: string }[];
  evidence?: string[];
  period?: string;
  courses?: CatalogueCourse[];
  action?: ProposedAction;
}
interface CatalogueCourse extends RequestCourse { provider: string }
type ProposedAction = { kind: 'REQUEST_TRAINING' } | { kind: 'APPROVE_REQUEST' | 'DECLINE_REQUEST'; requestId: string };
interface ApprovalRequest {
  id: string;
  courseTitle: string | null;
  certificationId: string | null;
  employeeName: string | null;
  justification: string;
  costEur: number;
  version: number;
  state: string;
  currentStage: string;
}
interface ApprovalDraft {
  request: ApprovalRequest;
  decision: 'APPROVED' | 'REJECTED';
}
interface SavedConversation { id: string; title: string | null; createdAt: string }
interface SavedMessage {
  id: string;
  role: MessageRole;
  content: string | null;
  status: string;
  meta: string | null;
}
interface SubmittedChat { executionId: string; conversationId: string }

const SUGGESTIONS: Record<string, string[]> = {
  EMPLOYEE: ['What is my next deadline?', 'Which mandatory trainings am I missing?', 'Suggest courses to improve my project management skills'],
  MANAGER: ['Who in my team is non-compliant?', 'Which team members have overdue mandatory training?', 'How is my team doing overall?'],
  TRAINING: ['What is the overall compliance rate?', 'Which business units have the lowest compliance?', 'How many training requests are pending?'],
};

/** Chat with role-scoped Learning Hub evidence. */
@Component({
  selector: 'app-assistant',
  imports: [DatePipe, PageFrame, Panel, Textarea, Button, Icon, Badge, Spinner, RequestDialog, Modal],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <app-page title="Assistant" subtitle="Ask about training, the catalogue, or other Learning Hub records your role can access.">
      <div actions><button ui-button [disabled]="saving()" (click)="newChat()">New conversation</button></div>
      <div class="assistant-layout">
        <aside aria-labelledby="history-heading">
          <ui-panel>
            <h2 id="history-heading">Conversation history</h2>
            @if (history.error()) {
              <p class="history-status" role="status">Could not load your conversations.</p>
              <button ui-button size="sm" (click)="history.reload()">Retry</button>
            } @else if (history.loading() && !history.data()) {
              <p class="history-status" role="status">Loading conversations…</p>
            } @else {
              <ul class="history">
                @for (conversation of history.data(); track conversation.id) {
                  <li>
                    <button class="history-item" type="button" [disabled]="saving()"
                      [attr.aria-current]="conversation.id === conversationId() ? 'true' : null"
                      (click)="openConversation(conversation.id)">
                      <span>{{ conversation.title || 'Conversation' }}</span>
                      <time [attr.datetime]="conversation.createdAt">{{ conversation.createdAt | date:'MMM d, HH:mm' }}</time>
                    </button>
                  </li>
                } @empty {
                  <li class="history-status">No saved conversations yet.</li>
                }
              </ul>
            }
          </ui-panel>
        </aside>
      <ui-panel>
        <div class="log" role="log" aria-live="polite" aria-label="Conversation" #log>
          @for (m of msgs(); track $index) {
            <div class="msg" [class.me]="m.role === 'user'">
              <div class="bubble">
                <p>{{ m.content }}</p>
                @if (m.role === 'assistant' && m.status === 'COMPLETE') {
                  @if (m.courses; as courses) {
                    @if (courses.length) {
                      <ol class="course-results">
                        @for (course of courses; track course.id) {
                          <li>
                            <strong>{{ courses.length > 1 ? ($index + 1) + '. ' : '' }}{{ course.title }}</strong>
                            <p class="meta">{{ course.provider }} · {{ course.id }}
                              @if (course.durationHours !== null) { · {{ course.durationHours }} h }
                              @if (course.costEur === 0) { · Free }
                              @else if (course.costEur !== null) { · €{{ course.costEur }} }
                            </p>
                            @if (auth.role() === 'EMPLOYEE') {
                              @if (courseRequests()[course.id]; as requestId) {
                                <p class="meta">Request {{ requestId }} submitted</p>
                              } @else {
                                <button ui-button size="sm" type="button" [disabled]="actionBusy()" (click)="requestCourse(course)"
                                  [attr.aria-label]="'Request ' + course.title">Request course</button>
                              }
                            }
                          </li>
                        }
                      </ol>
                    }
                  }
                  @if (m.action; as action) {
                    @if (action.kind === 'REQUEST_TRAINING') {
                      @if (auth.role() === 'EMPLOYEE' && !m.courses?.length) {
                        <button ui-button size="sm" type="button" (click)="openRequest()">Review training request</button>
                      }
                    } @else if (auth.role() === 'MANAGER' || auth.role() === 'TRAINING') {
                      <button ui-button size="sm" type="button" [disabled]="actionBusy()" (click)="reviewDecision(action)">
                        Review {{ action.kind === 'APPROVE_REQUEST' ? 'approval' : 'rejection' }}
                      </button>
                    }
                  }
                  @if (m.tools || m.evidence?.length) {
                    <details>
                      <summary>How was this answered?</summary>
                      <p class="meta">Mode: <ui-badge [tone]="m.mode === 'DETERMINISTIC' ? 'neutral' : 'accent'">{{ m.mode === 'OPENAI_ROUTED' ? 'OpenAI routing' : m.mode === 'OPENAI_CATALOGUE' ? 'OpenAI phrasing' : m.mode === 'MODEL' ? 'Model-phrased' : 'Deterministic' }}</ui-badge>
                        @if (m.period) { · Period: {{ m.period }} }</p>
                      @if (m.tools) { <p class="meta">Tools: <code>{{ m.tools }}</code></p> }
                      @if (m.evidence?.length) { <p class="meta">Evidence: {{ m.evidence!.length }} record(s)</p> }
                    </details>
                  } @else if (m.mode === 'OPENAI_ROUTED' || m.mode === 'MODEL') {
                    <p class="meta">{{ m.mode === 'OPENAI_ROUTED' ? 'OpenAI routing' : 'Model-generated answer' }}</p>
                  }
                }
              </div>
            </div>
          } @empty {
            @if (!conversationId() && !loadingConversation()) {
              <div class="sugg"><p>Try one of these:</p>
                @for (s of suggestions(); track s) { <button ui-button variant="soft" size="sm" (click)="ask(s)">{{ s }}</button> }
              </div>
            }
          }
          @if (loadingConversation()) {
            <p class="meta">Loading conversation…</p>
          } @else if (conversationError()) {
            <p class="err" role="alert">{{ conversationError() }}</p>
            <div><button ui-button size="sm" (click)="retryConversation()">Retry</button></div>
          } @else if (busy()) {
            <div class="msg"><div class="bubble"><ui-spinner [size]="16" label="Working" /> Working on it…
              <button ui-button size="sm" variant="ghost" [disabled]="saving()" (click)="cancel()">Cancel</button>
            </div></div>
          }
        </div>
        <form class="compose" (submit)="$event.preventDefault(); ask(text())">
          <ui-textarea label="Your question" [rows]="2" [(value)]="text" [disabled]="loadingConversation() || saving()" />
          <button ui-button variant="primary" type="submit" [disabled]="!text().trim() || busy() || loadingConversation() || !!conversationError()">
            <ui-icon name="send" [size]="16" /> Send
          </button>
        </form>
        @if (error()) { <p class="err" role="alert">{{ error() }}</p> }
        @if (actionError() && !approvalOpen()) { <p class="err" role="alert">{{ actionError() }}</p> }
        @if (actionNotice()) { <p role="status">{{ actionNotice() }}</p> }
      </ui-panel>
      </div>
      <app-request-dialog [(open)]="requestOpen" (done)="actionNotice.set('Training request submitted.')" />
      <ui-modal [(open)]="approvalOpen" [heading]="approval()?.decision === 'APPROVED' ? 'Review approval' : 'Review rejection'">
        @if (approval(); as draft) {
          <dl class="approval-details">
            <dt>Request</dt><dd>{{ draft.request.id }}</dd>
            <dt>Employee</dt><dd>{{ draft.request.employeeName ?? '—' }}</dd>
            <dt>Training</dt><dd>{{ draft.request.courseTitle ?? draft.request.certificationId ?? '—' }}</dd>
            <dt>Cost</dt><dd>€{{ draft.request.costEur }}</dd>
            <dt>Justification</dt><dd>{{ draft.request.justification }}</dd>
          </dl>
          <ui-textarea label="Comment (optional)" [rows]="2" [(value)]="approvalComment" [disabled]="actionBusy()" />
          @if (actionError()) { <p class="err" role="alert">{{ actionError() }}</p> }
        }
        <div footer>
          <button ui-button variant="ghost" type="button" [disabled]="actionBusy()" (click)="approvalOpen.set(false)">Cancel</button>
          <button ui-button type="button" [variant]="approval()?.decision === 'APPROVED' ? 'primary' : 'danger'"
            [disabled]="actionBusy() || !approval()" [loading]="actionBusy()" (click)="confirmDecision()">
            Confirm {{ approval()?.decision === 'APPROVED' ? 'approval' : 'rejection' }}
          </button>
        </div>
      </ui-modal>
    </app-page>
  `,
  styles: `
    .assistant-layout { display: grid; grid-template-columns: minmax(0, 15rem) minmax(0, 1fr); align-items: start; gap: 16px; }
    @media (max-width: 1000px) { .assistant-layout { grid-template-columns: minmax(0, 1fr); } }
    #history-heading { font-size: 15px; margin: 0 0 12px; }
    .history { list-style: none; padding: 0; margin: 0; max-height: 48vh; overflow-y: auto; }
    @media (max-width: 1000px) { .history { max-height: 12rem; } }
    .history-status { color: var(--ink-3); font-size: 13px; margin: 0 0 8px; }
    .history-item { display: grid; gap: 3px; width: 100%; padding: 8px 10px; text-align: left; font: inherit; font-size: 14px;
      color: var(--ink); background: transparent; border: 1px solid transparent; border-radius: var(--r-control); cursor: pointer; }
    .history-item:hover, .history-item[aria-current="true"] { background: var(--surface-2); border-color: var(--line); }
    .history-item:disabled { opacity: .6; cursor: default; }
    .history-item span { overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
    .history-item time { color: var(--ink-3); font-size: 12px; }
    .log { display: flex; flex-direction: column; gap: 12px; min-height: 260px; max-height: 56vh; overflow: auto; padding-bottom: 8px; }
    .msg { display: flex; } .msg.me { justify-content: flex-end; }
    .bubble { max-width: min(640px, 92%); padding: 10px 14px; border-radius: 14px; background: var(--surface); border: 1px solid var(--line); }
    .me .bubble { background: var(--brand); color: var(--on-brand); border-color: transparent; }
    .meta { font-size: 13px; color: var(--ink-3); margin-top: 6px; } code { font-family: var(--font-mono); font-size: 12px; }
    details { margin-top: 8px; } summary { cursor: pointer; font-size: 13px; color: var(--ink-3); }
    .sugg { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; color: var(--ink-3); }
    .compose { display: flex; gap: 12px; align-items: flex-end; margin-top: 12px; } .compose ui-textarea { flex: 1; }
    .err { color: var(--danger); margin-top: 8px; }
    .course-results { display: grid; gap: 8px; padding: 0; list-style: none; margin: 10px 0; }
    .course-results li { border: 1px solid var(--line); border-radius: var(--r-control); padding: 8px; }
    .course-results button { margin-top: 6px; }
    .approval-details { display: grid; grid-template-columns: auto minmax(0, 1fr); gap: 5px 12px; margin: 0 0 12px; }
    .approval-details dt { color: var(--ink-3); } .approval-details dd { margin: 0; overflow-wrap: anywhere; }
  `,
})
export class Assistant {
  private readonly api = inject(Api);
  protected readonly auth = inject(Auth);
  protected readonly history = new Query(() => this.auth.loggedIn()
    ? this.api.get<SavedConversation[]>('/ai/conversations')
    : of([]));
  protected readonly msgs = signal<Msg[]>([]);
  protected readonly text = signal('');
  protected readonly busy = signal(false);
  protected readonly saving = signal(false);
  protected readonly loadingConversation = signal(false);
  protected readonly conversationError = signal('');
  protected readonly error = signal('');
  protected readonly conversationId = signal<string | null>(null);
  protected readonly requestOpen = signal(false);
  protected readonly courseRequests = signal<Record<string, string>>({});
  protected readonly approvalOpen = signal(false);
  protected readonly approval = signal<ApprovalDraft | null>(null);
  protected readonly approvalComment = signal('');
  protected readonly actionBusy = signal(false);
  protected readonly actionError = signal('');
  protected readonly actionNotice = signal('');
  private lastDecision?: { comment: string | null; headers: Record<string, string> };
  private viewRequests = new Subscription();
  private currentExec: string | null = null;
  private pollRequest?: Subscription;
  private timer: ReturnType<typeof setTimeout> | null = null;
  private readonly log = viewChild<ElementRef<HTMLElement>>('log');
  protected suggestions = () => SUGGESTIONS[this.auth.role() ?? 'EMPLOYEE'] ?? [];

  constructor() {
    inject(DestroyRef).onDestroy(() => this.stopView());
    effect(() => { this.auth.epoch(); this.resetView(null); });   // A role switch clears the conversation and draft.
    effect(() => { this.msgs(); queueMicrotask(() => { const el = this.log()?.nativeElement; if (el) el.scrollTop = el.scrollHeight; }); });
  }
  protected newChat(): void {
    if (!this.saving()) this.resetView(null);
  }

  protected openConversation(id: string): void {
    if (this.saving() || this.conversationId() === id) return;
    this.resetView(id);
    this.loadConversation(id, this.auth.epoch());
  }

  protected retryConversation(): void {
    const id = this.conversationId();
    if (id) this.loadConversation(id, this.auth.epoch());
  }

  private resetView(id: string | null): void {
    this.stopView();
    this.viewRequests = new Subscription();
    this.conversationId.set(id);
    this.currentExec = null;
    this.msgs.set([]);
    this.text.set('');
    this.busy.set(false);
    this.saving.set(false);
    this.loadingConversation.set(false);
    this.conversationError.set('');
    this.error.set('');
    this.requestOpen.set(false);
    this.courseRequests.set({});
    this.approvalOpen.set(false);
    this.approval.set(null);
    this.actionBusy.set(false);
    this.actionError.set('');
    this.actionNotice.set('');
  }

  private stopView(): void {
    this.stopPoll();
    this.viewRequests.unsubscribe();
  }

  private stopPoll(): void {
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
    this.pollRequest?.unsubscribe();
    this.pollRequest = undefined;
  }

  private loadConversation(id: string, epoch: number): void {
    this.loadingConversation.set(true);
    this.conversationError.set('');
    this.viewRequests.add(this.api.get<SavedMessage[]>(`/ai/conversations/${id}/messages`).subscribe({
      next: (messages) => {
        if (epoch !== this.auth.epoch()) return;
        this.loadingConversation.set(false);
        const pending = messages.filter((message) => message.role === 'assistant' && this.isPending(message.status)).at(-1);
        this.msgs.set(messages.filter((message) => !this.isPending(message.status)).map((message) => this.restoreMessage(message)));
        this.currentExec = pending?.id ?? null;
        this.busy.set(!!pending);
        if (pending) this.poll(id, pending.id, epoch, 0);
      },
      error: (e) => {
        if (epoch !== this.auth.epoch()) return;
        this.loadingConversation.set(false);
        this.busy.set(false);
        this.conversationError.set(toProblem(e).detail);
      },
    }));
  }

  private restoreMessage(message: SavedMessage): Msg {
    let details: AnswerDetails | null = null;
    if (message.meta) {
      try {
        details = JSON.parse(message.meta) as AnswerDetails | null;
      } catch {
        // A saved reply still has its text if the metadata cannot be read.
      }
    }
    return {
      role: message.role,
      content: message.content ?? (message.status === 'CANCELLED' ? 'Cancelled.' : 'The assistant could not answer.'),
      status: message.status,
      mode: details?.mode,
      tools: details?.steps?.map((step) => step.tool).join(', '),
      evidence: details?.evidence,
      period: details?.period,
      courses: details?.courses,
      action: details?.action,
    };
  }

  protected openRequest(): void {
    if (this.auth.role() !== 'EMPLOYEE') return;
    this.actionNotice.set('');
    this.actionError.set('');
    this.requestOpen.set(true);
  }

  protected requestCourse(course: CatalogueCourse): void {
    const conversation = this.conversationId();
    if (!conversation || this.auth.role() !== 'EMPLOYEE' || this.courseRequests()[course.id]) return;
    const headers = { 'Idempotency-Key': `assistant:${conversation}:${course.id}` };
    this.runAction(this.api.post<{ id: string }>('/training-requests/catalogue', { courseId: course.id }, headers), (request) => {
      this.courseRequests.update((requests) => ({ ...requests, [course.id]: request.id }));
      this.actionNotice.set(`Submitted request ${request.id} for ${course.title}.`);
    });
  }

  protected reviewDecision(action: Exclude<ProposedAction, { kind: 'REQUEST_TRAINING' }>): void {
    if (this.auth.role() !== 'MANAGER' && this.auth.role() !== 'TRAINING') return;
    this.runAction(this.api.get<ApprovalRequest>(`/training-requests/${encodeURIComponent(action.requestId)}`), (request) => {
      if (request.state !== 'PENDING' || request.currentStage !== this.auth.role()) {
        this.actionError.set(`Request ${request.id} is no longer waiting for a decision from your role.`);
        return;
      }
      this.lastDecision = undefined;
      this.approvalComment.set('');
      this.approval.set({ request, decision: action.kind === 'APPROVE_REQUEST' ? 'APPROVED' : 'REJECTED' });
      this.approvalOpen.set(true);
    });
  }

  protected confirmDecision(): void {
    const draft = this.approval();
    if (!draft || !this.approvalOpen() || this.auth.role() !== draft.request.currentStage) return;
    const comment = this.approvalComment().trim() || null;
    if (!this.lastDecision || this.lastDecision.comment !== comment) this.lastDecision = { comment, headers: idemKey() };
    const body = { requestId: draft.request.id, decision: draft.decision, version: draft.request.version, comment };
    this.runAction(this.api.post<ApprovalRequest>('/approvals', body, this.lastDecision.headers), (request) => {
      this.approvalOpen.set(false);
      this.approval.set(null);
      this.actionNotice.set(request.state === 'PENDING'
        ? `Approval recorded for ${request.id}. Next stage is ${request.currentStage.toLowerCase()}.`
        : `Request ${request.id} was ${request.state.toLowerCase()}.`);
    });
  }

  private runAction<T>(request: Observable<T>, onSuccess: (result: T) => void): void {
    if (this.actionBusy()) return;
    const epoch = this.auth.epoch();
    this.actionBusy.set(true);
    this.actionError.set('');
    this.actionNotice.set('');
    this.viewRequests.add(request.subscribe({
      next: (result) => {
        if (epoch !== this.auth.epoch()) return;
        this.actionBusy.set(false);
        onSuccess(result);
      },
      error: (e) => {
        if (epoch !== this.auth.epoch()) return;
        this.actionBusy.set(false);
        this.actionError.set(toProblem(e).detail);
      },
    }));
  }

  private isPending(status: string): boolean {
    return status === 'PENDING' || status === 'RUNNING';
  }

  protected ask(q: string): void {
    const message = q.trim();
    if (!message || this.busy() || this.loadingConversation() || this.conversationError()) return;
    const epoch = this.auth.epoch();
    this.msgs.update((m) => [...m, { role: 'user', content: message }]);
    this.text.set('');
    this.busy.set(true);
    this.saving.set(true);
    this.error.set('');
    this.viewRequests.add(this.api.post<SubmittedChat>('/ai/chat', { message, conversationId: this.conversationId() }).subscribe({
      next: (r) => {
        if (epoch !== this.auth.epoch()) return;
        if (this.conversationId() !== r.conversationId) this.history.reload();
        this.conversationId.set(r.conversationId);
        this.currentExec = r.executionId;
        this.saving.set(false);
        this.poll(r.conversationId, r.executionId, epoch, 0);
      },
      error: (e) => {
        if (epoch !== this.auth.epoch()) return;
        this.msgs.update((m) => m.slice(0, -1));
        this.text.set(message);
        this.saving.set(false);
        this.busy.set(false);
        this.error.set(toProblem(e).detail);
      },
    }));
  }

  private poll(conversation: string, id: string, epoch: number, attempt: number): void {
    this.timer = setTimeout(() => {
      if (epoch !== this.auth.epoch()) return;
      this.pollRequest = this.api.get<{ status: string }>(`/ai/executions/${id}`).subscribe({
        next: ({ status }) => {
          if (epoch !== this.auth.epoch() || id !== this.currentExec) return;
          if (!this.isPending(status)) {
            this.loadConversation(conversation, epoch);
          } else if (attempt < 120) {
            this.poll(conversation, id, epoch, attempt + 1);
          } else {
            this.busy.set(false);
            this.conversationError.set('The assistant is taking too long. Retry to check for the reply.');
          }
        },
        error: (e) => {
          if (epoch !== this.auth.epoch()) return;
          this.busy.set(false);
          this.conversationError.set(toProblem(e).detail);
        },
      });
    }, attempt === 0 ? 150 : 600);
  }

  protected cancel(): void {
    if (!this.currentExec) return;
    const conversation = this.conversationId();
    if (!conversation) return;
    const id = this.currentExec;
    const epoch = this.auth.epoch();
    this.currentExec = null;
    this.stopPoll();
    this.loadingConversation.set(true);
    this.viewRequests.add(this.api.post(`/ai/executions/${id}/cancel`).subscribe({
      next: () => {
        if (epoch === this.auth.epoch()) this.loadConversation(conversation, epoch);
      },
      error: (e) => {
        if (epoch !== this.auth.epoch()) return;
        this.busy.set(false);
        this.loadingConversation.set(false);
        this.conversationError.set(toProblem(e).detail);
      },
    }));
  }
}
