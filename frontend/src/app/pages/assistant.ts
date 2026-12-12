import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, HostListener, afterNextRender, computed, effect, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, firstValueFrom, map, Subject, switchMap, of, catchError } from 'rxjs';
import { Api, API, toProblem } from '../core/api';
import { Auth, ROLE_PREFIX } from '../core/auth';
import { ActionRef, Capabilities, Conv, FollowUp, Message, Step, StreamError, StreamEvent, applyMention, expandSlash, groupConversations, mdBlocks, mentionAt, prefersReducedMotion, readStream, slashMatches, timeLabel, Usage } from '../core/assistant';
import { I18n } from '../core/i18n.service';
import { humanizeCode } from '../core/validators';
import { ActionCard, AnswerBlocks } from '../shared/answer-blocks';
import { Tx } from '../core/tx.pipe';
import { Badge, Button, Icon, Modal, Spinner, ToastService } from '../ui';
import { UsageStrip } from '../shared/usage-strip';
import { sumUsage, usageOf } from '../core/usage';

interface Live { text: string; phase: string; steps: Step[]; ids?: { assistantMessageId: string }; replaced: Usage[] }

/** The answer being written: its finished tool calls. Tokens and cost arrive with the final message. */
function running(l: Live): Usage {
  const done = l.steps.filter((x) => x.status !== 'RUNNING');
  return { toolCalls: done.length, toolMs: done.reduce((n, x) => n + (x.durationMs ?? 0), 0), inputTokens: 0, outputTokens: 0 };
}

/** Two-pane assistant: conversation history on the left, an agent-style chat on the right. Every effect shown here comes from a real backend event. */
@Component({
  selector: 'app-assistant',
  imports: [Tx, RouterLink, NgTemplateOutlet, Button, Icon, Badge, Spinner, Modal, AnswerBlocks, ActionCard, UsageStrip],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wrap" [class.collapsed]="collapsed()" [class.drawer]="drawer()">
      <section class="main" [attr.aria-label]="'Conversation' | tx">
        <header class="bar">
          <button ui-button variant="ghost" size="sm" type="button" class="hbtn" [attr.aria-expanded]="drawer() || !collapsed()" aria-controls="assist-history" (click)="toggleHistory()">
            <ui-icon name="history" [size]="16" /> {{ 'History' | tx }}</button>
          <h1 class="title">{{ activeTitle() | tx }}</h1>
          <button ui-button variant="soft" size="sm" type="button" (click)="newChat()"><ui-icon name="plus" [size]="16" /> {{ 'New conversation' | tx }}</button>
        </header>

        <form class="composer" (submit)="$event.preventDefault(); submit()">
          @if (slash().length) {
            <ul class="menu" role="listbox" [attr.aria-label]="'Commands' | tx">
              @for (s of slash(); track s.command) { <li role="option" [attr.aria-selected]="false"><button type="button" (click)="pickSlash(s.command)"><code>{{ s.command }}</code> {{ s.question | tx }}</button></li> }
            </ul>
          }
          @if (mentionOptions().length) {
            <ul class="menu" role="listbox" [attr.aria-label]="'People in scope' | tx">
              @for (p of mentionOptions(); track p.id; let i = $index) { <li role="option" [attr.aria-selected]="i === mentionIndex()"><button type="button" [class.sel]="i === mentionIndex()" (click)="pickMention(p)">@{{ p.name }}</button></li> }
            </ul>
          }
          @if (editing()) { <p class="editing">{{ 'Editing your last question. Sending replaces it and its answer.' | tx }} <button type="button" class="link" (click)="cancelEdit()">{{ 'Cancel' | tx }}</button></p> }
          <div class="field">
            <label class="visually-hidden" for="assist-composer">{{ 'Your question' | tx }}</label>
            <textarea #composer id="assist-composer" data-assistant-composer rows="1" [value]="text()" [attr.maxlength]="max()" [disabled]="false"
              [placeholder]="'Ask about your training and compliance…' | tx" (input)="onInput($event)" (keydown)="onKey($event)" (click)="syncCaret()" (keyup)="syncCaret()"></textarea>
            @if (busy()) {
              <button ui-button variant="danger" type="button" (click)="stop()"><ui-icon name="stop" [size]="16" /> {{ 'Stop' | tx }}</button>
            } @else {
              <button ui-button variant="primary" type="submit" [disabled]="!text().trim()"><ui-icon name="send" [size]="16" /> {{ 'Send' | tx }}</button>
            }
          </div>
          <app-usage-strip [totals]="usage()" />
          <p class="hint">
            <span>{{ 'Enter to send, Shift+Enter for a new line' | tx }}@if (caps()?.mentions) { · {{ '/ for commands, @ to pick a person' | tx }} } @else { · {{ '/ for commands' | tx }} }</span>
            <span [class.warn]="text().length > max() * 0.9" aria-live="off">{{ text().length }}/{{ max() }}</span>
          </p>
        </form>

        <div class="log" role="log" aria-live="polite" [attr.aria-busy]="busy()" [attr.aria-label]="'Messages' | tx" #log (scroll)="onScroll()">
          @if (loadingConv()) { <div class="skel" aria-hidden="true"><i></i><i></i><i></i></div> }
          @else if (!msgs().length && !busy()) {
            <div class="empty">
              <div class="orb big" aria-hidden="true"></div>
              <h2>{{ 'How can I help?' | tx }}</h2>
              <p class="muted">{{ 'Ask about your own scope. Answers come from the same data and permissions as the screens, never from guesses.' | tx }}</p>
              @if (briefing().length) {
                <section class="brief" [attr.aria-label]="'My week' | tx"><h3>{{ 'My week' | tx }}</h3><ul>@for (l of briefing(); track l) { <li>{{ l }}</li> }</ul>
                  <button ui-button variant="primary" size="sm" type="button" (click)="ask(i18n.tx('My week'))">{{ 'Show details and actions' | tx }}</button></section>
              }
              @if (caps(); as c) {
                <details class="limits"><summary>{{ 'What I can and can’t do' | tx }}</summary>
                  <div class="two"><div><h3>{{ 'I can' | tx }}</h3><ul>@for (x of c.canDo; track x) { <li>{{ x | tx }}</li> }</ul></div>
                  <div><h3>{{ 'I can’t' | tx }}</h3><ul>@for (x of c.cannotDo; track x) { <li>{{ x | tx }}</li> }</ul></div></div></details>
                @for (g of starterGroups(); track g[0]) {
                  <div class="grp"><h3>{{ g[0] | tx }}</h3>
                    <div class="chiprow">@for (s of g[1]; track s) { <button ui-button variant="soft" size="sm" type="button" (click)="ask(s)">{{ s | tx }}</button> }</div></div>
                }
              }
            </div>
          }
          @for (m of msgs(); track m.id; let last = $last) {
            @if (m.role === 'user') {
              <div class="msg me"><div class="bubble">{{ m.content }}</div>
                @if (isLastUser(m) && !busy()) { <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" [attr.aria-label]="'Edit and resend' | tx" (click)="startEdit()"><ui-icon name="edit" [size]="14" /></button> }</div>
            } @else {
              <article class="msg bot" [class.refused]="m.meta?.refused && !m.meta?.steps?.length">
                <div class="bubble">
                  @if (m.meta?.refused && !m.meta?.steps?.length) { <p class="refuse"><ui-icon name="info" [size]="16" /> {{ m.content }}</p>
                    <p class="muted">{{ 'You could ask instead:' | tx }}</p>
                    <div class="chiprow">@for (s of m.meta?.suggestions ?? []; track s) { <button ui-button variant="soft" size="sm" type="button" (click)="ask(s)">{{ s | tx }}</button> }</div>
                  } @else {
                    @if (m.status === 'CANCELLED') { <p class="muted">{{ 'Stopped.' | tx }}</p> }
                    @if (m.status === 'FAILED') { <p class="err">{{ m.content }} <button ui-button size="sm" variant="soft" type="button" (click)="retry()">{{ 'Try again' | tx }}</button></p> }
                    @else if (m.content) {
                      <div class="answer md">@for (b of md(m.content); track $index) {
                        @if (b.t === 'p') { <p><ng-container *ngTemplateOutlet="spans; context: { $implicit: b.items[0] }" /></p> }
                        @else if (b.t === 'ul') { <ul>@for (i of b.items; track $index) { <li><ng-container *ngTemplateOutlet="spans; context: { $implicit: i }" /></li> }</ul> }
                        @else if (b.t === 'table') { <div class="mdt" tabindex="0" role="region" [attr.aria-label]="'Table' | tx"><table>
                          <thead><tr>@for (h of b.head; track $index) { <th scope="col"><ng-container *ngTemplateOutlet="spans; context: { $implicit: h }" /></th> }</tr></thead>
                          <tbody>@for (r of b.rows; track $index) { <tr>@for (c of r; track $index) { <td><ng-container *ngTemplateOutlet="spans; context: { $implicit: c }" /></td> }</tr> }</tbody></table></div> }
                        @else { <ol>@for (i of b.items; track $index) { <li><ng-container *ngTemplateOutlet="spans; context: { $implicit: i }" /></li> }</ol> }
                      }</div>
                    }
                    @if (m.blocks?.length) { <app-answer-blocks [blocks]="m.blocks!" [lang]="m.meta?.lang" /> }
                    @for (a of m.actions ?? []; track a.id) { <app-action-card [action]="a" (changed)="onAction(m, $event)" /> }
                    @if (m.sources?.length) {
                      <p class="sources"><span class="muted">{{ 'Sources' | tx }}:</span> @for (s of m.sources; track s.route) { <a class="src" [routerLink]="spath(s.route)" [queryParams]="sq(s.route)"><ui-icon name="external" [size]="12" /> {{ s.label | tx }}</a> }</p>
                    }
                    @if (m.meta?.steps?.length || m.meta?.mode) {
                      <details class="work"><summary>{{ 'Show work' | tx }}</summary>
                        <dl class="kv"><dt>{{ 'Mode' | tx }}</dt><dd><ui-badge [tone]="m.meta?.mode === 'MODEL' ? 'accent' : 'neutral'">{{ (m.meta?.mode === 'MODEL' ? 'Model-phrased' : 'Deterministic') | tx }}</ui-badge></dd>
                          <dt>{{ 'Period' | tx }}</dt><dd>{{ m.meta?.period }}</dd><dt>{{ 'Evidence' | tx }}</dt><dd>{{ '{n} record(s)' | tx: { n: m.meta?.evidenceCount ?? m.meta?.evidence?.length ?? 0 } }}</dd></dl>
                        <ul class="steps">@for (s of m.meta?.steps ?? []; track s.tool) { <li><ui-icon [name]="s.status === 'FAILED' ? 'alert' : 'check'" [size]="14" /> {{ s.label | tx }} <code>{{ s.tool }}</code> <span class="muted">{{ s.records ?? 0 }} · {{ s.durationMs ?? 0 }} ms</span></li> }</ul>
                      </details>
                    }
                    @if (m.meta?.asOf) { <p class="asof muted">{{ 'Answered from data as of {date}' | tx: { date: m.meta?.asOf } }}</p> }
                  }
                </div>
                @if (m.status === 'COMPLETE' && !(m.meta?.refused && !m.meta?.steps?.length)) {
                  <div class="tools" role="group" [attr.aria-label]="'Answer actions' | tx">
                    <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" [attr.aria-label]="'Copy answer' | tx" (click)="copy(m)"><ui-icon name="copy" [size]="14" /></button>
                    <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" [attr.aria-pressed]="m.feedback?.rating === 'UP'" [attr.aria-label]="'Good answer' | tx" (click)="rate(m, 'UP')"><ui-icon name="check" [size]="14" /></button>
                    <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" [attr.aria-pressed]="m.feedback?.rating === 'DOWN'" [attr.aria-label]="'Not helpful' | tx" (click)="rate(m, 'DOWN')"><ui-icon name="alert" [size]="14" /></button>
                    @if (last && !busy()) { <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" [attr.aria-label]="'Regenerate' | tx" (click)="regenerate()"><ui-icon name="refresh" [size]="14" /></button> }
                  </div>
                  @if (reasonFor() === m.id) {
                    <form class="reason" (submit)="$event.preventDefault(); sendReason(m)"><label class="visually-hidden" [for]="'r' + m.id">{{ 'What went wrong? (optional)' | tx }}</label>
                      <input [id]="'r' + m.id" #reasonInput maxlength="500" [placeholder]="'What went wrong? (optional)' | tx" [value]="reasonText()" (input)="reasonText.set($any($event.target).value)" />
                      <button ui-button size="sm" variant="soft" type="submit">{{ 'Send feedback' | tx }}</button></form>
                  }
                  @if (last && m.followUps?.length && !busy()) {
                    <div class="chiprow follow" role="group" [attr.aria-label]="'Suggested follow-ups' | tx">
                      @for (f of m.followUps; track f.label) { <button ui-button variant="soft" size="sm" type="button" (click)="follow(f)">{{ f.label | tx }}</button> }
                    </div>
                  }
                }
              </article>
            }
          }
          @if (busy() && live(); as l) {
            <article class="msg bot live" [attr.aria-label]="'Assistant is working' | tx">
              <div class="bubble">
                <p class="status"><span class="orb" aria-hidden="true"></span><span>{{ reduced ? ('Working…' | tx) : l.phase }}</span></p>
                @if (l.steps.length) {
                  <ul class="steps live">@for (s of l.steps; track $index) {
                    <li><details><summary><span class="st" [attr.data-s]="s.status">@if (s.status === 'RUNNING') { <ui-spinner [size]="12" [label]="'Running' | tx" /> } @else { <ui-icon [name]="s.status === 'FAILED' ? 'alert' : 'check'" [size]="12" /> }</span>
                      {{ s.label | tx }}<span class="muted"> · {{ s.status === 'RUNNING' ? ('running' | tx) : (s.records ?? 0) + ' · ' + (s.durationMs ?? 0) + ' ms' }}</span></summary>
                      <p class="muted"><code>{{ s.tool }}</code> · {{ s.availability ?? '…' }}</p></details></li>
                  }</ul>
                }
                @if (l.text) { <p class="answer" aria-live="off">{{ l.text }}<span class="caret" aria-hidden="true"></span></p> }
              </div>
            </article>
          }
          @if (error(); as e) { <p class="err inline" role="alert">{{ e }} @if (canRetry()) { <button ui-button size="sm" variant="soft" type="button" (click)="retry()">{{ 'Try again' | tx }}</button> }</p> }
          @if (jump()) { <button ui-button class="jump" variant="primary" size="sm" type="button" (click)="toBottom(true)"><ui-icon name="chevronDown" [size]="14" /> {{ 'Jump to latest' | tx }}</button> }
        </div>
        <p class="visually-hidden" role="status" aria-live="polite">{{ announce() }}</p>
      </section>

      <div class="backdrop" (click)="drawer.set(false)" aria-hidden="true"></div>
      <aside class="hist" id="assist-history" [attr.aria-label]="'Conversation history' | tx">
        <div class="hhead">
          <button ui-button variant="primary" size="sm" type="button" (click)="newChat()"><ui-icon name="plus" [size]="16" /> {{ 'New conversation' | tx }}</button>
          <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" class="close" [attr.aria-label]="'Close history' | tx" (click)="drawer.set(false)"><ui-icon name="close" [size]="16" /></button>
        </div>
        <div class="search"><label class="visually-hidden" for="hsearch">{{ 'Search conversations' | tx }}</label><ui-icon name="search" [size]="14" />
          <input id="hsearch" type="search" [placeholder]="'Search conversations' | tx" [value]="q()" (input)="onSearch($any($event.target).value)" /></div>
        <div class="hlist" [attr.aria-busy]="loadingList()">
          @if (loadingList() && !convs().length) { <div class="skel" aria-hidden="true"><i></i><i></i><i></i><i></i></div> }
          @for (g of groups(); track g.label) {
            <section class="g"><h2>{{ g.label | tx }}</h2>
              <ul>@for (c of g.items; track c.id) {
                <li [class.on]="c.id === convId()">
                  @if (renaming() === c.id) {
                    <form class="ren" (submit)="$event.preventDefault(); saveRename(c)"><input #renInput [attr.aria-label]="'Conversation title' | tx" maxlength="80" [value]="renameText()" (input)="renameText.set($any($event.target).value)" (keydown.escape)="renaming.set(null)" /></form>
                  } @else {
                    <a class="item" [routerLink]="['/', prefix(), 'assistant', c.id]" [attr.aria-current]="c.id === convId() ? 'page' : null" (click)="drawer.set(false)">
                      @if (c.pinned) { <ui-icon name="pin" [size]="12" /> }<span class="t">{{ c.title | tx }}</span>
                      <span class="m"><span>{{ time(c.updatedAt) }}</span><ui-badge>{{ roleLabel(c.role) | tx }}</ui-badge></span></a>
                    <span class="acts">
                      <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" [attr.aria-label]="(c.pinned ? 'Unpin' : 'Pin') | tx" (click)="pin(c)"><ui-icon name="pin" [size]="14" /></button>
                      <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" [attr.aria-label]="'Rename' | tx" (click)="startRename(c)"><ui-icon name="edit" [size]="14" /></button>
                      <button ui-button variant="ghost" size="sm" type="button" [iconOnly]="true" [attr.aria-label]="'Delete' | tx" (click)="remove(c)"><ui-icon name="trash" [size]="14" /></button>
                    </span>
                  }
                </li>
              }</ul></section>
          } @empty { @if (!loadingList()) { <p class="muted pad">{{ q() ? ('No conversations match.' | tx) : ('No conversations yet.' | tx) }}</p> } }
        </div>
        <div class="hfoot"><button ui-button variant="ghost" size="sm" type="button" [disabled]="!convs().length" (click)="clearOpen.set(true)"><ui-icon name="trash" [size]="14" /> {{ 'Clear all history' | tx }}</button>
          <p class="muted">{{ 'History is kept for {n} days.' | tx: { n: caps()?.retentionDays ?? 90 } }}</p>
          @if (caps()?.role === 'TRAINING') {
            <form class="ret" novalidate (submit)="$event.preventDefault(); saveRetention()">
              <label for="ret">{{ 'Retention (days)' | tx }}</label>
              <input id="ret" type="number" min="7" max="3650" [value]="retention() ?? caps()?.retentionDays" (input)="retention.set(+$any($event.target).value)" />
              <button ui-button size="sm" variant="soft" type="submit">{{ 'Save' | tx }}</button>
              @if (retentionError()) { <span class="err" role="alert">{{ retentionError() }}</span> }
            </form>
          }</div>
      </aside>
    </div>
    <ng-template #spans let-list>@for (s of list; track $index) {@switch (s.t) {@case ('b') {<strong>{{ s.v }}</strong>}@case ('code') {<code>{{ s.v }}</code>}@case ('a') {<a [href]="s.href" target="_blank" rel="noopener noreferrer">{{ s.v }}</a>}@case ('link') {<a [routerLink]="spath(s.href!)" [queryParams]="sq(s.href!)">{{ s.v }}</a>}@default {{{ s.v }}}}}</ng-template>
    <ui-modal [(open)]="clearOpen" heading="Clear all history" description="This permanently deletes every conversation you have had with the assistant in this role.">
      <p>{{ 'The audit trail keeps a record that history was cleared, but not the content.' | tx }}</p>
      <div class="mrow"><button ui-button variant="ghost" type="button" (click)="clearOpen.set(false)">{{ 'Cancel' | tx }}</button><button ui-button variant="danger" type="button" (click)="clearAll()">{{ 'Delete everything' | tx }}</button></div>
    </ui-modal>
  `,
  styles: `
    :host { display: block; }
    .wrap { display: grid; grid-template-columns: minmax(0, 1fr) 300px; grid-template-areas: "main hist"; gap: 0; height: calc(100dvh - 150px); min-height: 480px; border: 1px solid var(--line); border-radius: 16px; background: var(--surface); overflow: hidden; position: relative; }
    .wrap.collapsed { grid-template-columns: minmax(0, 1fr) 0; } .wrap.collapsed .hist { display: none; }
    .main { grid-area: main; display: flex; flex-direction: column; min-width: 0; min-height: 0; position: relative; }
    .hist { grid-area: hist; border-left: 1px solid var(--line); display: flex; flex-direction: column; min-height: 0; background: var(--surface-2, var(--surface)); }
    .bar { display: flex; align-items: center; gap: 8px; padding: 8px 12px; border-bottom: 1px solid var(--line); order: 0; }
    .title { flex: 1; margin: 0; font-size: 15px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .log { order: 1; flex: 1; overflow: auto; padding: 16px; display: flex; flex-direction: column; gap: 14px; position: relative; scroll-behavior: auto; }
    .composer { order: 2; border-top: 1px solid var(--line); padding: 10px 12px; position: sticky; bottom: 0; background: var(--surface); }
    .field { display: flex; gap: 8px; align-items: flex-end; }
    textarea { flex: 1; resize: none; max-height: 160px; border: 1px solid var(--line); border-radius: 12px; padding: 9px 12px; font: inherit; background: var(--surface); color: inherit; line-height: 1.4; }
    textarea:focus-visible, input:focus-visible { outline: 2px solid var(--brand); outline-offset: 1px; }
    .hint { display: flex; justify-content: space-between; gap: 8px; margin: 4px 2px 0; font-size: 12px; color: var(--ink-3); } .warn { color: var(--danger-text, var(--danger)); font-weight: 600; }
    .editing { font-size: 13px; margin: 0 0 6px; color: var(--ink-3); } .link { background: none; border: 0; color: var(--brand-text); cursor: pointer; text-decoration: underline; font: inherit; }
    .menu { position: absolute; bottom: calc(100% - 4px); left: 12px; right: 12px; margin: 0; padding: 4px; list-style: none; background: var(--surface); border: 1px solid var(--line); border-radius: 10px; box-shadow: var(--shadow-2, 0 6px 20px #0003); z-index: 5; }
    .menu button { width: 100%; text-align: left; background: none; border: 0; padding: 6px 8px; border-radius: 6px; cursor: pointer; color: inherit; font: inherit; } .menu button.sel, .menu button:hover, .menu button:focus-visible { background: var(--brand-soft); }
    .msg { display: flex; flex-direction: column; gap: 4px; max-width: 100%; animation: enter .22s ease-out both; }
    .msg.me { align-items: flex-end; flex-direction: row; justify-content: flex-end; gap: 6px; }
    .bubble { max-width: min(720px, 94%); padding: 10px 14px; border-radius: 14px; background: var(--surface); border: 1px solid var(--line); overflow-wrap: anywhere; }
    .me .bubble { background: var(--brand); color: var(--on-brand); border-color: transparent; white-space: pre-wrap; }
    .bot .bubble { background: var(--surface-2, var(--surface)); } .bot { align-items: flex-start; }
    .mdt { overflow: auto; border: 1px solid var(--line); border-radius: 10px; margin: 0 0 6px; max-width: 100%; white-space: normal; } .mdt table { width: 100%; border-collapse: collapse; font-size: 13px; }
    .mdt th, .mdt td { text-align: left; padding: 6px 10px; border-bottom: 1px solid var(--line); vertical-align: top; } .mdt tr:last-child td { border-bottom: 0; }
    .answer { margin: 0; white-space: pre-wrap; } .md p, .md ul, .md ol { margin: 0 0 6px; } .md > :last-child { margin-bottom: 0; } .md ul, .md ol { padding-left: 20px; } .muted { color: var(--ink-3); font-size: 13px; } .pad { padding: 12px; }
    .refused .bubble { border-style: dashed; background: var(--surface); } .refuse { display: flex; gap: 8px; align-items: flex-start; margin: 0 0 6px; }
    .err { color: var(--danger-text, var(--danger)); } .err.inline { margin: 0; }
    .sources { margin: 10px 0 0; font-size: 13px; display: flex; flex-wrap: wrap; gap: 6px; align-items: center; } .src { display: inline-flex; gap: 4px; align-items: center; padding: 1px 8px; border-radius: 999px; border: 1px solid var(--line); color: var(--brand-text); text-decoration: none; }
    .work, .limits { margin-top: 8px; } summary { cursor: pointer; font-size: 13px; color: var(--ink-3); } summary:focus-visible { outline: 2px solid var(--brand); outline-offset: 2px; border-radius: 4px; }
    .kv { display: grid; grid-template-columns: auto 1fr; gap: 2px 12px; font-size: 13px; margin: 6px 0; } .kv dt { color: var(--ink-3); } .kv dd { margin: 0; }
    .steps { list-style: none; margin: 6px 0 0; padding: 0; font-size: 13px; display: flex; flex-direction: column; gap: 4px; } code { font-family: var(--font-mono); font-size: 12px; }
    .steps.live li { animation: enter .2s ease-out both; } .st { display: inline-grid; place-items: center; width: 18px; height: 18px; border-radius: 50%; background: var(--brand-soft); color: var(--brand-text); margin-right: 4px; vertical-align: middle; } .st[data-s=FAILED] { background: var(--danger-soft, #fdd); }
    .asof { margin: 8px 0 0; font-size: 12px; } .tools { display: flex; gap: 2px; } .tools button[aria-pressed=true] { color: var(--brand-text); background: var(--brand-soft); }
    .reason { display: flex; gap: 6px; margin-top: 4px; width: min(520px, 100%); } .reason input { flex: 1; border: 1px solid var(--line); border-radius: 8px; padding: 6px 8px; background: var(--surface); color: inherit; font: inherit; }
    .chiprow { display: flex; flex-wrap: wrap; gap: 6px; } .follow { margin-top: 2px; } .grp { margin-top: 14px; } .grp h3, .limits h3 { font-size: 12px; text-transform: uppercase; letter-spacing: .04em; color: var(--ink-3); margin: 0 0 6px; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px; margin-top: 8px; } .two ul { margin: 0; padding-left: 18px; font-size: 13px; }
    .brief { text-align: left; margin: 12px 0; padding: 8px 12px; border: 1px solid var(--line); border-radius: 12px; } .brief h3 { font-size: 12px; text-transform: uppercase; color: var(--ink-3); margin: 0 0 4px; } .brief ul { margin: 0; padding-left: 18px; font-size: 13px; }
    .empty { margin: auto; max-width: 640px; text-align: center; } .empty h2 { margin: 8px 0 4px; font-family: var(--font-display, inherit); } .empty .grp { text-align: left; } .empty .chiprow { justify-content: flex-start; } .empty .limits { text-align: left; }
    .orb { display: inline-block; width: 14px; height: 14px; border-radius: 50%; background: radial-gradient(circle at 30% 30%, var(--brand-soft), var(--brand)); flex: none; }
    .orb.big { width: 44px; height: 44px; box-shadow: 0 0 0 6px var(--brand-soft); }
    .status { display: flex; align-items: center; gap: 8px; margin: 0 0 6px; font-weight: 500; }
    .caret { display: inline-block; width: 7px; height: 1em; margin-left: 2px; vertical-align: text-bottom; background: var(--brand); opacity: .6; }
    @media (prefers-reduced-motion: no-preference) {
      .live .orb { animation: pulse 1.2s ease-in-out infinite; } .status span:last-child { background: linear-gradient(90deg, var(--ink-3), var(--ink), var(--ink-3)); background-size: 200% 100%; -webkit-background-clip: text; background-clip: text; color: transparent; animation: shimmer 1.8s linear infinite; }
      .caret { animation: blink 1s steps(2) infinite; } .skel i { animation: shimmer 1.4s linear infinite; }
    }
    @media (prefers-reduced-motion: reduce) { .msg, .steps.live li { animation: none; } }
    @keyframes enter { from { opacity: 0; transform: translateY(6px); } } @keyframes pulse { 50% { transform: scale(1.35); opacity: .6; } } @keyframes shimmer { to { background-position: -200% 0; } } @keyframes blink { 50% { opacity: 0; } }
    .jump { position: sticky; bottom: 0; align-self: center; box-shadow: 0 4px 14px #0003; }
    .skel { display: grid; gap: 10px; padding: 8px; } .skel i { display: block; height: 14px; border-radius: 6px; background: linear-gradient(90deg, var(--line), var(--surface-2, var(--surface)), var(--line)); background-size: 200% 100%; }
    .hhead { display: flex; gap: 8px; padding: 10px; align-items: center; } .hhead .close { display: none; margin-left: auto; }
    .search { display: flex; align-items: center; gap: 6px; margin: 0 10px 8px; padding: 0 8px; border: 1px solid var(--line); border-radius: 10px; background: var(--surface); } .search input { flex: 1; border: 0; background: none; padding: 7px 0; color: inherit; font: inherit; min-width: 0; }
    .hlist { flex: 1; overflow: auto; padding: 0 6px; } .g h2 { margin: 10px 8px 4px; font-size: 11px; text-transform: uppercase; letter-spacing: .05em; color: var(--ink-3); } .g ul { list-style: none; margin: 0; padding: 0; }
    .g li { position: relative; border-radius: 10px; } .g li.on { background: var(--brand-soft); } .g li:hover { background: var(--brand-soft); }
    .item { display: flex; flex-direction: column; gap: 2px; padding: 7px 56px 7px 10px; text-decoration: none; color: inherit; min-width: 0; } .item:focus-visible { outline: 2px solid var(--brand); border-radius: 10px; }
    .item .t { font-size: 13px; font-weight: 500; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; } .item .m { display: flex; gap: 6px; align-items: center; font-size: 11px; color: var(--ink-3); }
    .acts { position: absolute; top: 2px; right: 2px; display: none; background: var(--brand-soft); border-radius: 8px; } li:hover .acts, li:focus-within .acts { display: flex; } @media (hover: none) { .acts { display: flex; } }
    .ren { padding: 6px; } .ren input { width: 100%; border: 1px solid var(--brand); border-radius: 8px; padding: 6px 8px; background: var(--surface); color: inherit; font: inherit; }
    .hfoot { border-top: 1px solid var(--line); padding: 8px 10px; } .hfoot p { margin: 4px 0 0; } .mrow { display: flex; justify-content: flex-end; gap: 8px; margin-top: 12px; }
    .ret { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; margin-top: 6px; font-size: 12px; } .ret input { width: 72px; border: 1px solid var(--line); border-radius: 8px; padding: 4px 6px; background: var(--surface); color: inherit; font: inherit; }
    .backdrop { display: none; }
    @media (max-width: 900px) {
      .wrap, .wrap.collapsed { grid-template-columns: minmax(0, 1fr); height: calc(100dvh - 130px); }
      .hist, .wrap.collapsed .hist { display: flex; position: fixed; top: 0; bottom: 0; right: 0; width: min(320px, 88vw); z-index: 30; transform: translateX(100%); visibility: hidden; transition: transform .2s; box-shadow: -8px 0 24px #0004; }
      .wrap.drawer .hist { transform: none; visibility: visible; } .wrap.drawer .backdrop { display: block; position: fixed; inset: 0; background: #0006; z-index: 25; } .hhead .close { display: inline-flex; }
      @media (prefers-reduced-motion: reduce) { .hist { transition: none; } }
    }
  `,
})
export class Assistant {
  private readonly api = inject(Api); private readonly auth = inject(Auth); private readonly router = inject(Router); private readonly route = inject(ActivatedRoute);
  private readonly toast = inject(ToastService); protected readonly i18n = inject(I18n); private readonly destroyRef = inject(DestroyRef);
  private readonly composer = viewChild<ElementRef<HTMLTextAreaElement>>('composer'); private readonly logEl = viewChild<ElementRef<HTMLElement>>('log');

  protected readonly reduced = prefersReducedMotion();
  protected readonly caps = signal<Capabilities | null>(null);
  protected readonly convs = signal<Conv[]>([]);
  protected readonly groups = computed(() => groupConversations(this.convs()));
  protected readonly q = signal('');
  protected readonly loadingList = signal(true); protected readonly loadingConv = signal(false);
  protected readonly convId = signal<string | null>(null);
  protected readonly msgs = signal<Message[]>([]);
  protected readonly live = signal<Live | null>(null);
  /** Usage of answers that failed on screen; the server still has it and returns it when the conversation is reopened. */
  private readonly unshown = signal<Usage[]>([]);
  protected readonly usage = computed(() => {
    const l = this.live();
    return sumUsage([...this.msgs().flatMap(usageOf), ...this.unshown(), ...(l ? [...l.replaced, running(l)] : [])]);
  });
  protected readonly busy = signal(false);
  protected readonly error = signal(''); protected readonly canRetry = signal(false);
  protected readonly text = signal(''); protected readonly caret = signal(0);
  protected readonly collapsed = signal(false); protected readonly drawer = signal(false);
  protected readonly jump = signal(false); protected readonly announce = signal('');
  protected readonly renaming = signal<string | null>(null); protected readonly renameText = signal('');
  protected readonly clearOpen = signal(false);
  protected readonly retention = signal<number | null>(null); protected readonly retentionError = signal('');
  protected readonly editing = signal(false);
  protected readonly reasonFor = signal<string | null>(null); protected readonly reasonText = signal('');
  protected readonly mentionOptions = signal<{ id: string; name: string }[]>([]);
  protected readonly mentionIndex = signal(0); private mentionPending = false; private mentionAnswered = '';
  protected readonly briefing = signal<string[]>([]);
  protected readonly md = mdBlocks;
  private mention: { id: string; name: string } | null = null;
  private abort: AbortController | null = null; private assistantId: string | null = null; private lastQuestion = ''; private stick = true;
  private readonly search$ = new Subject<string>(); private readonly mention$ = new Subject<string>();

  protected readonly max = computed(() => this.caps()?.maxInput ?? 2000);
  protected readonly slash = computed(() => slashMatches(this.text(), this.caps()));
  protected readonly starterGroups = computed(() => Object.entries(this.caps()?.starters ?? {}));
  protected readonly activeTitle = computed(() => this.convs().find((c) => c.id === this.convId())?.title ?? 'New conversation');
  protected readonly prefix = computed(() => ROLE_PREFIX[this.auth.role()!]);
  protected readonly tx = this.i18n.tx;

  constructor() {
    let saved: string | null = null; try { saved = localStorage.getItem('klx.assist.collapsed'); } catch { /* storage unavailable */ }
    this.collapsed.set(saved === null ? window.matchMedia('(max-width: 1279px)').matches : saved === '1');   // the person's choice wins; a narrow screen starts folded
    this.api.get<Capabilities>('/assistant/capabilities').pipe(takeUntilDestroyed()).subscribe((c) => this.caps.set(c));
    this.loadList();
    this.api.get<{ lines: string[] }>('/assistant/briefing', { lang: this.i18n.lang() }).pipe(takeUntilDestroyed()).subscribe({ next: (b) => this.briefing.set(b.lines), error: () => undefined });
    const preset = this.route.snapshot.queryParamMap.get('q'); if (preset) this.text.set(preset.slice(0, 500));
    this.search$.pipe(debounceTime(250), distinctUntilChanged(), takeUntilDestroyed()).subscribe((v) => { this.q.set(v); this.loadList(); });
    this.mention$.pipe(debounceTime(150), distinctUntilChanged(), switchMap((v) => this.api.get<{ items: { id: string; name: string }[] }>('/employees', { q: v, size: 6 }).pipe(map((r) => ({ ...r, q: v })), catchError(() => of({ items: [], q: v })))), takeUntilDestroyed())
      .subscribe((r) => { this.mentionPending = false; this.mentionAnswered = r.q; this.mentionIndex.set(0); this.mentionOptions.set(mentionAt(this.text(), this.caret()) ? r.items.map((e) => ({ id: e.id, name: e.name })) : []); });
    this.route.paramMap.pipe(map((p) => p.get('id')), takeUntilDestroyed()).subscribe((id) => {
      if (id === this.convId() || this.busy()) return;
      this.convId.set(id); this.error.set(''); this.msgs.set([]);
      if (id) this.openConversation(id); else queueMicrotask(() => this.focus());
    });
    effect(() => { this.text(); queueMicrotask(() => this.grow()); });
    afterNextRender(() => this.focus());
    this.destroyRef.onDestroy(() => this.abort?.abort());
  }

  // ---------------------------------------------------------------- history
  private loadList(): void {
    this.loadingList.set(true);
    this.api.get<Conv[]>('/assistant/conversations', { q: this.q() }).subscribe({ next: (l) => { this.convs.set(l); this.loadingList.set(false); }, error: () => this.loadingList.set(false) });
  }
  protected onSearch(v: string): void { this.search$.next(v.trim()); }
  protected time(iso: string): string { return timeLabel(iso, new Date(), this.i18n.lang()); }
  protected roleLabel(r: string): string { return ({ EMPLOYEE: 'Employee', MANAGER: 'Manager', TRAINING: 'Training', FINANCE: 'Finance' } as Record<string, string>)[r] ?? r; }
  protected toggleHistory(): void { if (window.matchMedia('(max-width: 900px)').matches) this.drawer.update((v) => !v); else { this.collapsed.update((v) => !v); try { localStorage.setItem('klx.assist.collapsed', this.collapsed() ? '1' : '0'); } catch { /* storage unavailable */ } } }

  private openConversation(id: string): void {
    this.loadingConv.set(true); this.unshown.set([]);
    this.api.get<{ id: string; messages: Message[] }>(`/assistant/conversations/${id}`).subscribe({
      next: (c) => { this.msgs.set(c.messages); this.loadingConv.set(false); this.toBottom(false); this.focus(); },
      error: (e) => { this.loadingConv.set(false); if (toProblem(e).status === 404) { this.convId.set(null); this.router.navigate(['/', this.prefix(), 'assistant'], { replaceUrl: true }); this.toast.show({ title: 'That conversation is no longer available', tone: 'warning' }); } else this.error.set(humanizeCode(toProblem(e).code, toProblem(e).detail)); },
    });
  }
  protected newChat(): void { this.abort?.abort(); this.busy.set(false); this.live.set(null); this.convId.set(null); this.msgs.set([]); this.unshown.set([]); this.error.set(''); this.text.set(''); this.editing.set(false); this.drawer.set(false); this.router.navigate(['/', this.prefix(), 'assistant']); this.focus(); }
  protected pin(c: Conv): void { this.api.patch(`/assistant/conversations/${c.id}`, { pinned: !c.pinned }).subscribe(() => this.loadList()); }
  protected startRename(c: Conv): void { this.renameText.set(c.title); this.renaming.set(c.id); setTimeout(() => document.querySelector<HTMLInputElement>('.ren input')?.focus()); }
  protected saveRename(c: Conv): void {
    const t = this.renameText().trim(); if (!t || t === c.title) { this.renaming.set(null); return; }
    this.api.patch(`/assistant/conversations/${c.id}`, { title: t }).subscribe({ next: () => { this.renaming.set(null); this.loadList(); this.toast.show({ title: 'Conversation renamed', tone: 'success' }); }, error: (e) => this.toast.show({ title: humanizeCode(toProblem(e).code, toProblem(e).detail), tone: 'danger' }) });
  }
  protected remove(c: Conv): void {
    this.api.delete(`/assistant/conversations/${c.id}`).subscribe({
      next: () => {
        this.convs.update((l) => l.filter((x) => x.id !== c.id)); if (c.id === this.convId()) this.newChat();
        this.toast.show({ title: 'Conversation deleted', duration: 9000, action: { label: 'Undo', run: () => this.api.post(`/assistant/conversations/${c.id}/restore`).subscribe({ next: () => { this.loadList(); this.toast.show({ title: 'Conversation restored', tone: 'success' }); }, error: () => this.toast.show({ title: 'It was already removed', tone: 'warning' }) }) } });
      },
      error: (e) => this.toast.show({ title: humanizeCode(toProblem(e).code, toProblem(e).detail), tone: 'danger' }),
    });
  }
  protected clearAll(): void {
    this.api.delete('/assistant/conversations').subscribe({ next: () => { this.clearOpen.set(false); this.convs.set([]); this.newChat(); this.toast.show({ title: 'History cleared', tone: 'success' }); }, error: (e) => this.toast.show({ title: humanizeCode(toProblem(e).code, toProblem(e).detail), tone: 'danger' }) });
  }

  protected saveRetention(): void {
    const days = this.retention(); this.retentionError.set('');
    if (days === null || !Number.isInteger(days) || days < 7 || days > 3650) { this.retentionError.set(this.i18n.tx('Enter a whole number from 7 to 3650.')); return; }
    this.api.put<{ days: number }>('/assistant/retention', { days }).subscribe({
      next: (r) => { this.caps.update((c) => (c ? { ...c, retentionDays: r.days } : c)); this.toast.show({ title: 'Retention updated', tone: 'success' }); },
      error: (e) => this.retentionError.set(humanizeCode(toProblem(e).code, toProblem(e).detail)),
    });
  }

  // ---------------------------------------------------------------- composer
  protected onInput(e: Event): void {
    const el = e.target as HTMLTextAreaElement; this.text.set(el.value); this.caret.set(el.selectionStart);
    this.updateMention();
  }
  protected syncCaret(): void { const el = this.composer()?.nativeElement; if (el) { this.caret.set(el.selectionStart); this.updateMention(); } }
  private updateMention(): void {
    if (!this.caps()?.mentions) return;
    const found = mentionAt(this.text(), this.caret());
    // words typed after a name that was already picked are not part of it
    const picked = this.mention?.name.replace(/\s+/g, '');
    const at = found && !(picked && found.query.startsWith(picked + ' ')) ? found : null;
    const query = at?.query.trim() ?? '';
    if (at) {
      // still waiting only when this exact text has not been searched yet
      this.mentionPending = query !== this.mentionAnswered && !this.mentionOptions().some((p) => p.name.toLowerCase().includes(query.toLowerCase()));
      this.mention$.next(query);
    } else { this.mentionPending = false; this.mentionOptions.set([]); }
  }
  protected pickMention(p: { id: string; name: string }): void {
    const at = mentionAt(this.text(), this.caret()); if (!at) return;
    const r = applyMention(this.text(), at, p.name); this.text.set(r.text); this.mention = p; this.mentionOptions.set([]);
    queueMicrotask(() => { const el = this.composer()?.nativeElement; if (el) { el.focus(); el.setSelectionRange(r.caret, r.caret); } });
  }
  protected pickSlash(cmd: string): void { const q = this.caps()?.slashCommands.find((s) => s.command === cmd)?.question; if (q) { this.text.set(''); this.ask(q); } }
  protected onKey(e: KeyboardEvent): void {
    const options = this.mentionOptions();
    if (options.length && (e.key === 'ArrowDown' || e.key === 'ArrowUp')) { e.preventDefault(); this.mentionIndex.update((i) => (i + (e.key === 'ArrowDown' ? 1 : options.length - 1)) % options.length); return; }
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
      // Enter in the "@" list picks the person; while the list is still loading, nothing half-typed is sent.
      if (options.length) { e.preventDefault(); this.pickMention(options[this.mentionIndex()] ?? options[0]); return; }
      if (this.mentionPending && mentionAt(this.text(), this.caret())?.query) { e.preventDefault(); return; }
    }
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); this.submit(); return; }
    if (e.key === 'Escape') { this.mentionOptions.set([]); }
    if (e.key === 'ArrowUp' && !this.text() && !this.busy()) { const el = e.target as HTMLTextAreaElement; if (el.selectionStart === 0) { e.preventDefault(); this.startEdit(); } }
  }
  private grow(): void { const el = this.composer()?.nativeElement; if (el) { el.style.height = 'auto'; el.style.height = Math.min(el.scrollHeight, 160) + 'px'; } }
  private focus(): void { setTimeout(() => this.composer()?.nativeElement.focus()); }

  protected isLastUser(m: Message): boolean { const u = [...this.msgs()].reverse().find((x) => x.role === 'user'); return u?.id === m.id; }
  protected startEdit(): void { const u = [...this.msgs()].reverse().find((x) => x.role === 'user'); if (!u) return; this.text.set(u.content ?? ''); this.editing.set(true); this.focus(); }
  protected cancelEdit(): void { this.editing.set(false); this.text.set(''); this.focus(); }

  // ---------------------------------------------------------------- sending and streaming
  protected ask(q: string): void { this.text.set(q); this.submit(); }
  protected follow(f: FollowUp): void { if (f.kind === 'open' && f.route) this.router.navigateByUrl(f.route); else this.ask(f.label); }
  protected submit(): void {
    if (this.busy()) return;
    let q = this.text().trim(); if (!q) return;
    const expanded = expandSlash(q, this.caps()); if (expanded) q = expanded;
    if (q.length > this.max()) { this.error.set(this.i18n.tx('Your question is longer than {n} characters.', { n: this.max() })); return; }
    const mention = this.mention && q.includes('@' + this.mention.name.replace(/\s+/g, '')) ? this.mention.id : undefined;
    const edit = this.editing();
    this.text.set(''); this.editing.set(false); this.mention = null; this.mentionPending = false; this.mentionOptions.set([]);
    const box = this.composer()?.nativeElement; if (box) box.value = '';   // the binding alone misses a chip click made over a typed draft
    void this.run({ message: q, mentionEmployeeId: mention, editLast: edit || undefined }, q, edit);
  }
  protected regenerate(): void { if (!this.busy()) void this.run({ regenerate: true }, this.lastQuestion, false, true); }
  protected retry(): void { this.error.set(''); const last = this.msgs().at(-1); void this.run(last?.role === 'assistant' ? { regenerate: true } : { message: this.lastQuestion }, this.lastQuestion, false, last?.role === 'assistant'); }

  private async run(body: Record<string, unknown>, question: string, edit: boolean, regen = false): Promise<void> {
    this.error.set(''); this.canRetry.set(false); this.lastQuestion = question;
    try {
      if (!this.convId()) {
        const c = await firstValueFrom(this.api.post<Conv>('/assistant/conversations'));
        this.convId.set(c.id); await this.router.navigate(['/', this.prefix(), 'assistant', c.id], { replaceUrl: true });
      }
    } catch (e) { this.error.set(humanizeCode(toProblem(e).code, toProblem(e).detail)); return; }
    const id = this.convId()!;
    const before = this.msgs();
    this.msgs.update((l) => {
      let out = [...l];
      if (regen) { if (out.at(-1)?.role === 'assistant') out.pop(); }
      else { if (edit) { while (out.length && out.at(-1)!.role === 'assistant') out.pop(); if (out.at(-1)?.role === 'user') out.pop(); } out = [...out, { id: 'tmp-' + Date.now(), role: 'user', content: question, status: 'COMPLETE' }]; }
      return out;
    });
    const replaced = before.filter((m) => !this.msgs().includes(m)).flatMap(usageOf);
    this.busy.set(true); this.live.set({ text: '', phase: this.i18n.tx('Understanding your question…'), steps: [], replaced }); this.stick = true; this.toBottom(false);
    this.abort = new AbortController(); this.assistantId = null; let finished = false;
    try {
      await readStream(`${API}/assistant/conversations/${id}/stream`, () => this.auth.token(), () => firstValueFrom(this.auth.refresh$()), body, this.abort.signal, (e) => { if (this.onEvent(e)) finished = true; });
      if (!finished) { this.error.set(this.i18n.tx('The connection closed before the answer was complete.')); this.canRetry.set(true); }
    } catch (e) {
      if ((e as Error).name === 'AbortError') { /* stopped by the person */ }
      else if (e instanceof StreamError) { this.error.set(humanizeCode(e.code, e.message)); this.canRetry.set(e.status === 409 || e.status >= 500); if (e.status === 422 || e.status === 429) this.text.set(question); }
      else { this.error.set(this.i18n.tx('The connection was lost.')); this.canRetry.set(true); }
    } finally {
      const l = this.live();
      // A stopped or failed answer may already have called the model: keep what is known and say the total is partial.
      if (l && this.convId() === id && (!finished || this.abort?.signal.aborted) && !this.msgs().some((m) => m.id === this.assistantId)) {
        const spent = [...l.replaced, { ...running(l), costEur: undefined, partial: true }];
        if (this.abort?.signal.aborted) this.msgs.update((m) => [...m, { id: this.assistantId ?? 'stopped-' + Date.now(), role: 'assistant', content: l.text || null, status: 'CANCELLED', meta: { usage: spent.at(-1), replacedUsage: spent.slice(0, -1) } }]);
        else this.unshown.update((u) => [...u, ...spent]);
      }
      this.live.set(null); this.busy.set(false); this.abort = null; this.loadList(); this.focus();
    }
  }

  /** Returns true when the final message has arrived. */
  private onEvent(e: StreamEvent): boolean {
    const set = (f: (l: Live) => Live) => this.live.update((l) => (l ? f(l) : l));
    switch (e.event) {
      case 'meta': this.assistantId = e.data.assistantMessageId; break;
      case 'phase': set((l) => ({ ...l, phase: e.data.label })); this.announce.set(e.data.label); break;
      case 'tool_start': set((l) => ({ ...l, steps: [...l.steps, { tool: e.data.tool, label: e.data.label, status: 'RUNNING' }] })); break;
      case 'tool_end': set((l) => ({ ...l, steps: l.steps.map((s, i) => (s.tool === e.data.tool && s.status === 'RUNNING' && i === l.steps.findIndex((x) => x.tool === e.data.tool && x.status === 'RUNNING') ? { ...s, ...e.data } : s)) })); break;
      case 'token': set((l) => ({ ...l, text: l.text + e.data.text })); this.afterGrow(); break;
      case 'done': {
        const m = e.data.message as Message; if (m.meta?.replacedUsage?.length) this.unshown.set([]); this.live.update((l) => (l ? { ...l, steps: [], replaced: [] } : l)); this.msgs.update((l) => [...l, m]); this.announce.set(this.i18n.tx('The answer is ready.')); this.afterGrow(); return true;
      }
      case 'error': this.error.set(e.data.code === 'STOPPED' ? '' : e.data.message); this.canRetry.set(!!e.data.retryable && e.data.code !== 'STOPPED'); if (e.data.code === 'STOPPED') return true; break;
    }
    return false;
  }
  protected stop(): void {
    const id = this.assistantId; this.abort?.abort();
    if (id) this.api.post(`/assistant/messages/${id}/cancel`).subscribe({ error: () => undefined });
  }

  // ---------------------------------------------------------------- scrolling
  private afterGrow(): void { if (this.stick) this.toBottom(false); else this.jump.set(true); }
  protected onScroll(): void { const el = this.logEl()?.nativeElement; if (!el) return; this.stick = el.scrollHeight - el.scrollTop - el.clientHeight < 80; if (this.stick) this.jump.set(false); }
  protected toBottom(smooth: boolean): void { this.stick = true; this.jump.set(false); setTimeout(() => { const el = this.logEl()?.nativeElement; if (el) el.scrollTo({ top: el.scrollHeight, behavior: smooth && !this.reduced ? 'smooth' : 'auto' }); }); }

  // ---------------------------------------------------------------- answer tools
  protected copy(m: Message): void { navigator.clipboard?.writeText(m.content ?? '').then(() => this.toast.show({ title: 'Answer copied', tone: 'success' }), () => this.toast.show({ title: 'Could not copy', tone: 'warning' })); }
  protected rate(m: Message, rating: 'UP' | 'DOWN'): void {
    this.api.post(`/assistant/messages/${m.id}/feedback`, { rating }).subscribe({
      next: () => { this.msgs.update((l) => l.map((x) => (x.id === m.id ? { ...x, feedback: { rating } } : x))); if (rating === 'DOWN') { this.reasonText.set(''); this.reasonFor.set(m.id); } else this.reasonFor.set(null); },
      error: (e) => this.toast.show({ title: humanizeCode(toProblem(e).code, toProblem(e).detail), tone: 'danger' }),
    });
  }
  protected sendReason(m: Message): void {
    this.api.post(`/assistant/messages/${m.id}/feedback`, { rating: 'DOWN', reason: this.reasonText() }).subscribe({ next: () => { this.reasonFor.set(null); this.toast.show({ title: 'Thanks for the feedback', tone: 'success' }); } });
  }
  protected onAction(m: Message, a: ActionRef): void { this.msgs.update((l) => l.map((x) => (x.id === m.id ? { ...x, actions: (x.actions ?? []).map((y) => (y.id === a.id ? a : y)) } : x))); }
  protected spath(route: string): string { return route.split('?')[0]; }
  protected sq(route: string): Record<string, string> { const q = route.split('?')[1]; return q ? Object.fromEntries(new URLSearchParams(q)) : {}; }

  @HostListener('document:keydown', ['$event'])
  protected onGlobalKey(e: KeyboardEvent): void {
    if ((e.ctrlKey || e.metaKey) && e.shiftKey && e.key.toLowerCase() === 'o') { e.preventDefault(); this.newChat(); }
    if (e.key === 'Escape' && this.drawer()) this.drawer.set(false);
  }
}
