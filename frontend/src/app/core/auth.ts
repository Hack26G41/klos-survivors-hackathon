import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, catchError, finalize, map, of, shareReplay, tap } from 'rxjs';

export type Role = 'EMPLOYEE' | 'MANAGER' | 'TRAINING' | 'FINANCE';

export interface SessionUser { employeeId: string; name: string; email: string; businessUnit: string }
interface SessionResponse { accessToken: string; expiresIn: number; role: Role; roles: Role[]; user: SessionUser }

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
  readonly loggedIn = computed(() => !!this.token());
  /** Bumped on role switch / logout so views can drop scoped client state and abort subscriptions. */
  readonly epoch = signal(0);
  private refreshing$: Observable<boolean> | null = null;

  private apply(r: SessionResponse): void {
    this.token.set(r.accessToken); this.role.set(r.role); this.roles.set(r.roles); this.user.set(r.user);
  }

  login(login: string, password: string, role: Role): Observable<SessionResponse> {
    return this.http.post<SessionResponse>('/api/v1/auth/login', { login, password, role }, { withCredentials: true }).pipe(
      tap((r) => { this.epoch.update((e) => e + 1); this.apply(r); }));
  }

  /** Called once at startup: restores a session from the refresh cookie if there is one. */
  restore(): Promise<void> {
    return new Promise((resolve) => this.refresh$().subscribe({ next: () => resolve(), error: () => resolve(), complete: () => resolve() }));
  }

  refresh$(): Observable<boolean> {
    if (this.refreshing$) return this.refreshing$;
    this.refreshing$ = this.http.post<SessionResponse>('/api/v1/auth/refresh', {}, { withCredentials: true }).pipe(
      tap((r) => this.apply(r)), map(() => true),
      catchError(() => { this.clear(); return of(false); }),
      finalize(() => { this.refreshing$ = null; }), shareReplay(1));
    return this.refreshing$;
  }

  switchRole(role: Role): Observable<SessionResponse> {
    return this.http.post<SessionResponse>('/api/v1/auth/switch', { role }, { withCredentials: true,
      headers: { Authorization: `Bearer ${this.token()}` } }).pipe(tap((r) => { this.epoch.update((e) => e + 1); this.apply(r); this.router.navigateByUrl(ROLE_HOME[r.role]); }));
  }

  logout(): void {
    this.http.post('/api/v1/auth/logout', {}, { withCredentials: true }).subscribe({ error: () => undefined });
    this.clear();
    this.router.navigateByUrl('/login');
  }

  private clear(): void {
    this.token.set(null); this.role.set(null); this.roles.set([]); this.user.set(null); this.epoch.update((e) => e + 1);
  }
}
