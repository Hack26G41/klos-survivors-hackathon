import { DOCUMENT } from '@angular/common';
import { Injectable, computed, effect, inject, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';

export type ThemeMode = 'light' | 'dark' | 'system';

export interface BrandSettings {
  appName: string;
  primary: string;
  secondary: string;
  mode: ThemeMode;
}

export interface BrandPreset {
  name: string;
  primary: string;
  secondary: string;
}

export const DEFAULT_BRAND: BrandSettings = {
  appName: 'KLX Learning Hub',
  primary: '#1F4FE0',
  secondary: '#38A3F5',
  mode: 'system',
};

export const BRAND_PRESETS: BrandPreset[] = [
  { name: 'Cobalt', primary: '#1F4FE0', secondary: '#38A3F5' },
  { name: 'Harbor', primary: '#0B5FA5', secondary: '#22C3E6' },
  { name: 'Indigo', primary: '#3341C9', secondary: '#7AA7FF' },
  { name: 'Steel', primary: '#2A4A7F', secondary: '#5FA8D3' },
  { name: 'Lagoon', primary: '#0A6C8F', secondary: '#3FD0C9' },
];

const STORAGE_KEY = 'klx-hub.brand';
const HEX = /^#([0-9a-f]{6})$/i;

export function isHexColor(value: string): boolean {
  return HEX.test(value.trim());
}

/** Relative luminance (WCAG) of a #RRGGBB color. */
function luminance(hex: string): number {
  const n = parseInt(hex.slice(1), 16);
  const ch = [(n >> 16) & 255, (n >> 8) & 255, n & 255].map((v) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
  });
  return 0.2126 * ch[0] + 0.7152 * ch[1] + 0.0722 * ch[2];
}

/** White or navy text, whichever reads better on the given color. */
export function readableOn(hex: string): string {
  const l = luminance(hex);
  const contrastWhite = 1.05 / (l + 0.05);
  const contrastNavy = (l + 0.05) / (luminance('#0A1F44') + 0.05);
  return contrastWhite >= contrastNavy ? '#FFFFFF' : '#0A1F44';
}

/**
 * Holds the app name, brand colors and light/dark mode.
 * Writes them to CSS variables on <html>, so every component restyles live.
 */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly doc = inject(DOCUMENT);
  private readonly title = inject(Title);
  private readonly media = this.doc.defaultView?.matchMedia?.('(prefers-color-scheme: dark)');
  private readonly systemDark = signal(this.media?.matches ?? false);

  readonly settings = signal<BrandSettings>(this.load());
  readonly appName = computed(() => this.settings().appName.trim() || DEFAULT_BRAND.appName);
  readonly mode = computed(() => this.settings().mode);
  readonly isDark = computed(() => {
    const mode = this.settings().mode;
    return mode === 'dark' || (mode === 'system' && this.systemDark());
  });

  constructor() {
    this.media?.addEventListener?.('change', (e) => this.systemDark.set(e.matches));

    effect(() => {
      const s = this.settings();
      const root = this.doc.documentElement;
      const primary = isHexColor(s.primary) ? s.primary : DEFAULT_BRAND.primary;
      const secondary = isHexColor(s.secondary) ? s.secondary : DEFAULT_BRAND.secondary;
      root.style.setProperty('--brand', primary);
      root.style.setProperty('--accent', secondary);
      root.style.setProperty('--on-brand', readableOn(primary));
      root.style.setProperty('--on-accent', readableOn(secondary));
      root.dataset['theme'] = this.isDark() ? 'dark' : 'light';
      this.doc.querySelector('meta[name="theme-color"]')?.setAttribute('content', this.isDark() ? '#07142B' : '#FFFFFF');
      this.title.setTitle(this.appName());
      this.save(s);
    });
  }

  update(patch: Partial<BrandSettings>): void {
    this.settings.update((s) => ({ ...s, ...patch }));
  }

  toggleDark(): void {
    this.update({ mode: this.isDark() ? 'light' : 'dark' });
  }

  reset(): void {
    this.settings.set({ ...DEFAULT_BRAND });
  }

  private load(): BrandSettings {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) return { ...DEFAULT_BRAND, ...JSON.parse(raw) };
    } catch {
      /* storage unavailable: fall back to defaults */
    }
    return { ...DEFAULT_BRAND };
  }

  private save(s: BrandSettings): void {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(s));
    } catch {
      /* ignore */
    }
  }
}
