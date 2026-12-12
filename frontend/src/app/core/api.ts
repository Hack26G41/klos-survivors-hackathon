import { HttpClient, HttpErrorResponse, HttpInterceptorFn, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, firstValueFrom, switchMap, throwError } from 'rxjs';
import { Auth } from './auth';

export const API = '/api/v1';

export interface Problem {
  status: number;
  code: string;
  detail: string;
  correlationId?: string;
  fieldErrors?: Record<string, string>;
}

export interface PageOf<T> { items: T[]; page: number; size: number; total: number }

export function toProblem(e: unknown): Problem {
  if (e instanceof HttpErrorResponse) {
    const b = e.error as Partial<Problem> | null;
    return {
      status: e.status,
      code: b?.code ?? (e.status === 0 ? 'NETWORK' : 'ERROR'),
      detail: b?.detail ?? (e.status === 0 ? 'The server is unreachable.' : e.message),
      correlationId: b?.correlationId,
      fieldErrors: b?.fieldErrors,
    };
  }
  return { status: 0, code: 'ERROR', detail: String((e as Error)?.message ?? e) };
}

/** Adds the in-memory bearer token; on a 401 refreshes once through the HttpOnly cookie and replays. */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(Auth);
  const isAuthCall = req.url.includes('/auth/login') || req.url.includes('/auth/refresh') || req.url.includes('/auth/logout');
  const withToken = (r: typeof req) => (auth.token() && !isAuthCall ? r.clone({ setHeaders: { Authorization: `Bearer ${auth.token()}` } }) : r);
  return next(withToken(req)).pipe(
    catchError((err) => {
      if (err instanceof HttpErrorResponse && err.status === 401 && !isAuthCall && auth.token()) {
        return auth.refresh$().pipe(
          switchMap((ok) => (ok ? next(withToken(req)) : throwError(() => err))),
        );
      }
      return throwError(() => err);
    }),
  );
};

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

  private params(p?: Record<string, unknown>): HttpParams {
    let hp = new HttpParams();
    for (const [k, v] of Object.entries(p ?? {})) if (v !== undefined && v !== null && v !== '') hp = hp.set(k, String(v));
    return hp;
  }
  get<T>(path: string, params?: Record<string, unknown>): Observable<T> {
    return this.http.get<T>(API + path, { params: this.params(params) });
  }
  post<T>(path: string, body?: unknown, headers?: Record<string, string>): Observable<T> {
    return this.http.post<T>(API + path, body ?? {}, { headers });
  }
  put<T>(path: string, body: unknown, headers?: Record<string, string>): Observable<T> {
    return this.http.put<T>(API + path, body, { headers });
  }
  patch<T>(path: string, body: unknown): Observable<T> { return this.http.patch<T>(API + path, body); }
  delete<T>(path: string): Observable<T> { return this.http.delete<T>(API + path); }
  upload<T>(path: string, form: FormData): Observable<T> { return this.http.post<T>(API + path, form); }

  /** Every row of a paged list for an export (100 per request, capped), so a CSV matches the filtered view and not just the visible page. */
  async fetchAll<T>(path: string, params?: Record<string, unknown>, cap = 5000): Promise<T[]> {
    const out: T[] = [];
    for (let page = 0; out.length < cap; page++) {
      const r = await firstValueFrom(this.get<PageOf<T>>(path, { ...params, page, size: 100 }));
      out.push(...r.items);
      if (out.length >= r.total || r.items.length === 0) break;
    }
    return out;
  }

  /** Authenticated download (bearer lives only in memory, so a plain link cannot be used). */
  async download(path: string, fallbackName: string, params?: Record<string, unknown>): Promise<void> {
    const res = await firstValueFrom(this.http.get(API + path, { params: this.params(params), responseType: 'blob', observe: 'response' }));
    const cd = res.headers.get('Content-Disposition') ?? '';
    const name = /filename="?([^";]+)"?/.exec(cd)?.[1] ?? fallbackName;
    const url = URL.createObjectURL(res.body as Blob);
    const a = document.createElement('a');
    a.href = url; a.download = name; a.click();
    setTimeout(() => URL.revokeObjectURL(url), 2000);
  }
}
