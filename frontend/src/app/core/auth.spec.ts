import { describe, expect, it } from 'vitest';
import { isTransient, withRefreshLock } from './auth';

describe('item 17: refresh hardening', () => {
  it('retries only network and server errors, never a 401', () => {
    expect(isTransient({ status: 0 })).toBe(true);
    expect(isTransient({ status: 503 })).toBe(true);
    expect(isTransient({ status: 401 })).toBe(false);
  });
  it('runs refreshes one at a time', async () => {
    const order: string[] = [];
    const task = (n: string) => withRefreshLock(async () => { order.push(n + ':start'); await new Promise((r) => setTimeout(r, 10)); order.push(n + ':end'); });
    await Promise.all([task('a'), task('b')]);
    expect(order).toEqual(['a:start', 'a:end', 'b:start', 'b:end']);
  });
});
