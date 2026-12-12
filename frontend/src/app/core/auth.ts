import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, catchError, defer, finalize, firstValueFrom, from, map, of, retry, shareReplay, tap, throwError, timer } from 'rxjs';

export type Role = 'EMPLOYEE' | 'MANAGER' | 'TRAINING' | 'FINANCE';

export interface SessionUser { employeeId: string; name: string; email: string; businessUnit: string }
interface SessionResponse { accessToken: string; expiresIn: number; sessionExpiresAt?: string; role: Role; roles: Role[]; user: SessionUser }

export const ROLE_HOME: Record<Role, string> = {
  EMPLOYEE: '/employee/dashboard', MANAGER: '/manager/dashboard', TRAINING: '/training/executive', FINANCE: '/finance/approvals',
};
export const ROLE_PREFIX: Record<Role, string> = { EMPLOYEE: 'employee', MANAGER: 'manager', TRAINING: 'training', FINANCE: 'finance' };

/** The bearer token is kept in memory only; the refresh token is an HttpOnly cookie managed by the server. */
@Injectable({ providedIn: 'root' })
export class Auth {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  readonly token = signal<string | null>(null);
  readonly role = signal<Role | null>(null);
  readonly roles = signal<Role[]>([]);
  readonly user = signal<SessionUser | null>(null);
  /** When the server-side session ends (ms since epoch). The access token is renewed silently; this is the real deadline. */
  readonly sessionExpiresAt = signal<number | null>(null);
  /** Shown on the login page after an automatic sign-out. */
  readonly notice = signal('');
  readonly loggedIn = computed(() => !!this.token());
  /** Bumped on role switch / logout so views can drop scoped client state and abort subscriptions. */
  readonly epoch = signal(0);
  private refreshing$: Observable<boolean> | null = null;

  private apply(r: SessionResponse): void {
    this.token.set(r.accessToken); this.role.set(r.role); this.roles.set(r.roles); this.user.set(r.user);
    this.sessionExpiresAt.set(r.sessionExpiresAt ? Date.parse(r.sessionExpiresAt) : null);
  }

  login(login: string, password: string, role: Role): Observable<SessionResponse> {
    return this.http.post<SessionResponse>('/api/v1/auth/login', { login, password, role }, { withCredentials: true }).pipe(
      tap((r) => { this.epoch.update((e) => e + 1); this.apply(r); }));
  }

  /** Called once at startup: restores a session from the refresh cookie if there is one. */
  restore(): Promise<void> {
    return new Promise((resolve) => this.refresh$().subscribe({ next: () => resolve(), error: () => resolve(), complete: () => resolve() }));
  }

  /**
   * One refresh at a time per browser, across tabs: rotation invalidates the old cookie, so two tabs refreshing at once
   * would present the same token twice. Transient failures (network, 5xx) are retried once; only a 401 ends the session.
   * Nothing here ever calls logout: that is reachable only from the Sign out button.
   */
  refresh$(): Observable<boolean> {
    if (this.refreshing$) return this.refreshing$;
    this.refreshing$ = defer(() => from(withRefreshLock(() => firstValueFrom(this.refreshOnce$())))).pipe(
      finalize(() => { this.refreshing$ = null; }), shareReplay(1));
    return this.refreshing$;
  }

  private refreshOnce$(): Observable<boolean> {
    return this.http.post<SessionResponse>('/api/v1/auth/refresh', {}, { withCredentials: true }).pipe(
      retry({ count: 1, delay: (e) => (isTransient(e) ? timer(400) : throwError(() => e)) }),
      tap((r) => this.apply(r)), map(() => true),
      catchError((e) => { if (!isTransient(e)) this.clear(); return of(false); }));
  }

  switchRole(role: Role): Observable<SessionResponse> {
    return this.http.post<SessionResponse>('/api/v1/auth/switch', { role }, { withCredentials: true,
      headers: { Authorization: `Bearer ${this.token()}` } }).pipe(tap((r) => { this.epoch.update((e) => e + 1); this.apply(r); this.router.navigateByUrl(ROLE_HOME[r.role]); }));
  }

  /** "Stay signed in": asks the server to push the session end out (capped server-side). */
  extend(): Observable<SessionResponse> {
    return this.http.post<SessionResponse>('/api/v1/auth/extend', {}, { withCredentials: true }).pipe(tap((r) => this.sessionExpiresAt.set(r.sessionExpiresAt ? Date.parse(r.sessionExpiresAt) : null)));
  }

  /**
   * Asks the server whether the session is really over before this tab signs out. Another tab may have extended it (this tab's copy of the
   * deadline is then stale), and the browser clock may differ from the server's. Returns true when the session is still valid.
   */
  async stillValid(): Promise<boolean> {
    try {
      const r = await firstValueFrom(this.http.get<SessionResponse>('/api/v1/auth/session'));
      this.sessionExpiresAt.set(r.sessionExpiresAt ? Date.parse(r.sessionExpiresAt) : null);
      return (this.sessionExpiresAt() ?? Infinity) > Date.now();
    } catch { return false; }
  }

  /** The session ended while the page was open: sign out and say why on the login page. */
  expire(): void {
    this.notice.set('Your session expired. Please sign in again.');
    this.logout();
  }

  logout(): void {
    this.http.post('/api/v1/auth/logout', {}, { withCredentials: true }).subscribe({ error: () => undefined });
    this.clear();
    this.router.navigateByUrl('/login');
  }

  private clear(): void {
    this.token.set(null); this.role.set(null); this.roles.set([]); this.user.set(null); this.sessionExpiresAt.set(null); this.epoch.update((e) => e + 1);
  }
}

/** Network failure (status 0) or a server error: worth one retry, and not proof that the session is invalid. */
export const isTransient = (e: unknown): boolean => { const st = (e as { status?: number })?.status; return st === 0 || (typeof st === 'number' && st >= 500); };

let chain: Promise<void> = Promise.resolve();
/** Serialises refresh across tabs with the Web Locks API where available. */
export function withRefreshLock<T>(fn: () => Promise<T>): Promise<T> {
  const locks = (globalThis.navigator as Navigator | undefined)?.locks;
  if (locks) return locks.request('klx-refresh', fn) as Promise<T>;
  const run = chain.then(fn, fn);   // same-tab fallback
  chain = run.then(() => undefined, () => undefined);
  return run;
}
