import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, beforeEach } from 'vitest';
import { Grid, GridCol, Row } from '../shared/grid';
import { Impact } from '../shared/impact';
import { noticeLink } from './notice-link';

describe('3.1 notification links', () => {
  it('opens a request in the screen that belongs to the role', () => {
    expect(noticeLink('REQUEST_APPROVED', 'training_request', 'R001', 'EMPLOYEE')).toEqual(['/employee/requests', 'R001']);
    expect(noticeLink('APPROVAL_STEP', 'training_request', 'R001', 'MANAGER')).toEqual(['/manager/approvals', 'R001']);
    expect(noticeLink('APPROVAL_STEP', 'training_request', 'R001', 'TRAINING')).toEqual(['/training/approvals', 'R001']);
    expect(noticeLink('APPROVAL_STEP', 'training_request', 'R001', 'FINANCE')).toEqual(['/finance/approvals', 'R001']);
  });
  it('routes recommendations, obligations, certifications and delegations; unknown resources have no link', () => {
    expect(noticeLink('RECOMMENDATION', 'assignment', 'x', 'EMPLOYEE')).toEqual(['/employee/recommendations']);
    expect(noticeLink('MANDATORY_ASSIGNMENT', 'assignment', 'x', 'EMPLOYEE')).toEqual(['/employee/training']);
    expect(noticeLink('STATUS_TRANSITION', 'obligation', 'C:1', 'EMPLOYEE')).toEqual(['/employee/dashboard']);
    expect(noticeLink('STATUS_TRANSITION', 'obligation', 'C:1', 'MANAGER')).toEqual(['/manager/compliance']);
    expect(noticeLink('CERT_EXPIRING', 'certification', 'CE1', 'EMPLOYEE')).toEqual(['/employee/certifications']);
    expect(noticeLink('DELEGATION', 'delegation', 'd', 'MANAGER')).toEqual(['/manager/delegations']);
    expect(noticeLink('X', 'mystery', 'd', 'MANAGER')).toBeNull();
    expect(noticeLink('X', 'training_request', 'R1', null)).toBeNull();
  });
});

const cols: GridCol[] = [{ key: 'id', label: 'Id' }, { key: 'title', label: 'Title' }];
const rows: Row[] = [{ id: 'a', title: 'Alpha' }, { id: 'b', title: 'Beta' }, { id: 'c', title: 'Gamma' }];
function grid(inputs: Record<string, unknown>) {
  const f = TestBed.createComponent(Grid);
  f.componentRef.setInput('cols', cols); f.componentRef.setInput('caption', 'Things');
  for (const [k, v] of Object.entries(inputs)) f.componentRef.setInput(k, v);
  f.detectChanges();
  return f;
}

describe('3.3 / 3.4 / 3.6 row selection in the grid', () => {
  beforeEach(() => { localStorage.clear(); TestBed.configureTestingModule({ providers: [provideRouter([])] }); });

  it('shows a labelled checkbox per row and select-all only when selectable', () => {
    const off = grid({ rows }); expect((off.nativeElement as HTMLElement).querySelector('input.rowsel')).toBeNull();
    const f = grid({ rows, selectable: true, rowLabelKey: 'title' });
    const boxes = [...(f.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>('input.rowsel')];
    expect(boxes.length).toBe(3);
    expect(boxes.every((b) => (b.getAttribute('aria-label') ?? '').length > 0)).toBe(true);
    expect(boxes[0].getAttribute('aria-label')).toContain('Alpha');
    expect((f.nativeElement as HTMLElement).querySelector('.selall input')).not.toBeNull();
  });

  it('selects single rows, all rows on the page, and clears', () => {
    const f = grid({ rows, selectable: true });
    const host = f.nativeElement as HTMLElement;
    const boxes = () => [...host.querySelectorAll<HTMLInputElement>('input.rowsel')];
    boxes()[1].click(); f.detectChanges();
    expect(f.componentInstance.selected()).toEqual(['b']);
    host.querySelector<HTMLInputElement>('.selall input')!.click(); f.detectChanges();
    expect(f.componentInstance.selected().sort()).toEqual(['a', 'b', 'c']);
    expect(host.querySelector('.selbar')?.textContent).toContain('3 selected');
    host.querySelector<HTMLInputElement>('.selall input')!.click(); f.detectChanges();
    expect(f.componentInstance.selected()).toEqual([]);
  });

  it('shows the indeterminate state when some rows are selected', () => {
    const f = grid({ rows, selectable: true });
    (f.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>('input.rowsel')[0].click(); f.detectChanges();
    expect((f.nativeElement as HTMLElement).querySelector<HTMLInputElement>('.selall input')!.indeterminate).toBe(true);
  });
});

describe('3.6 impact summary', () => {
  it('shows before/after counts with a signed change and the transitions', () => {
    const f = TestBed.createComponent(Impact);
    f.componentRef.setInput('data', { employeesChanging: 2, obligationsChanging: 3, current: { compliant: 10, atRisk: 4, nonCompliant: 6 }, proposed: { compliant: 8, atRisk: 4, nonCompliant: 8 },
      transitions: [{ from: 'COMPLIANT', to: 'NON_COMPLIANT', count: 2 }], sample: [{ employee: 'Ana', title: 'GDPR', from: 'COMPLIANT', to: 'NON_COMPLIANT' }] });
    f.detectChanges();
    const t = (f.nativeElement as HTMLElement).textContent ?? '';
    expect(t).toContain('2'); expect(t).toContain('-2'); expect(t).toContain('+2'); expect(t).toContain('Ana');
    expect((f.nativeElement as HTMLElement).querySelector('table caption')).not.toBeNull();
  });
});
