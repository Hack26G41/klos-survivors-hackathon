import { DestroyRef, WritableSignal, effect, inject, signal, untracked } from '@angular/core';
import { ActivatedRoute, Params, Router } from '@angular/router';

type Def = string | number | boolean;
type Sigs<D extends Record<string, Def>> = { [K in keyof D]: WritableSignal<D[K]> };

/** Pure helpers (unit-tested): a value equal to its default is omitted so URLs stay short and a "clean" view has a clean URL. */
export function toParams<D extends Record<string, Def>>(defs: D, vals: D): Params {
  const out: Params = {};
  for (const k of Object.keys(defs)) if (String(vals[k]) !== String(defs[k]) && vals[k] !== '') out[k] = String(vals[k]);
  return out;
}
export function fromParams<D extends Record<string, Def>>(defs: D, p: (k: string) => string | null): D {
  const out: Record<string, Def> = {};
  for (const [k, d] of Object.entries(defs)) {
    const raw = p(k);
    if (raw === null) { out[k] = d; continue; }
    if (typeof d === 'number') { const n = Number(raw); out[k] = Number.isInteger(n) && n >= 0 ? n : d; }
    else if (typeof d === 'boolean') out[k] = raw === 'true' || raw === '1';
    else out[k] = raw;
  }
  return out as D;
}

/**
 * Search, filters, sort and page that live in the URL query string (shareable, survives reload, works with back/forward).
 * Declare the defaults once; each key becomes a writable signal that components bind to as before. Typing in a text filter replaces
 * the history entry (no back-button spam); changing any other filter, the sort or the page adds one. A filter change that does not
 * come from the URL itself returns to page 0; a URL that says page=3 is honoured.
 */
export class UrlState<D extends Record<string, Def>> {
  readonly v: Sigs<D>;
  private readonly keys: (keyof D & string)[];
  private fromUrl: D;

  constructor(private readonly defs: D, private readonly opts: { pageKey?: keyof D & string; textKeys?: (keyof D & string)[]; keepPage?: (keyof D & string)[] } = {}) {
    const router = inject(Router), route = inject(ActivatedRoute), destroy = inject(DestroyRef);
    this.keys = Object.keys(defs) as (keyof D & string)[];
    this.fromUrl = fromParams(defs, (k) => route.snapshot.queryParamMap.get(k));
    this.v = Object.fromEntries(this.keys.map((k) => [k, signal(this.fromUrl[k])])) as Sigs<D>;
    const pageKey = opts.pageKey, text = new Set(opts.textKeys ?? []), keep = new Set(opts.keepPage ?? []);
    let prev = this.snapshot();

    // signals -> URL (and page reset on filter change)
    effect(() => {
      let cur = this.snapshot();
      untracked(() => {
        const changed = this.keys.filter((k) => String(cur[k]) !== String(prev[k]));
        if (!changed.length) return;
        const others = changed.filter((k) => k !== pageKey && !keep.has(k));
        const fromUrlNow = others.every((k) => String(cur[k]) === String(this.fromUrl[k]));
        if (pageKey && others.length && !fromUrlNow && cur[pageKey] === prev[pageKey] && Number(cur[pageKey]) !== Number(defs[pageKey])) {
          this.v[pageKey].set(defs[pageKey] as never);     // a filter changed by the user: back to the first page
          cur = { ...cur, [pageKey]: defs[pageKey] };
        }
        prev = cur;
        const same = JSON.stringify(toParams(defs, cur)) === JSON.stringify(toParams(defs, this.fromUrl));
        if (same) return;
        void router.navigate([], { relativeTo: route, queryParams: { ...Object.fromEntries(this.keys.map((k) => [k, null])), ...toParams(defs, cur) }, replaceUrl: changed.every((k) => text.has(k)), queryParamsHandling: 'merge' });
      });
    });

    // URL -> signals (back/forward, links, reload)
    const sub = route.queryParamMap.subscribe((m) => {
      const next = fromParams(defs, (k) => m.get(k));
      this.fromUrl = next;
      const typing = typeof document !== 'undefined' && /^(INPUT|TEXTAREA)$/.test(document.activeElement?.tagName ?? '');
      // a navigation that completes while the user is still typing must not overwrite the newer keystrokes
      for (const k of this.keys) if (String(this.v[k]()) !== String(next[k]) && !(typing && text.has(k))) this.v[k].set(next[k] as never);
      prev = this.snapshot();
    });
    destroy.onDestroy(() => sub.unsubscribe());
  }

  private snapshot(): D { return Object.fromEntries(this.keys.map((k) => [k, this.v[k]()])) as unknown as D; }

  /** True when any key other than the page/size differs from its default (used for "Clear filters" and empty states). */
  filtered(ignore: string[] = []): boolean {
    return this.keys.some((k) => !ignore.includes(k) && String(this.v[k]()) !== String(this.defs[k]));
  }
  clear(ignore: string[] = []): void {
    for (const k of this.keys) if (!ignore.includes(k)) this.v[k].set(this.defs[k] as never);
  }
}
