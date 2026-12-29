import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { StatusChip, quoteTone } from './status-chip';

@Component({
  imports: [StatusChip],
  template: '<app-status-chip tone="waiting">Pending</app-status-chip>',
})
class Host {}

describe('StatusChip', () => {
  it('gives each quote status the colour of what it asks of the supplier', () => {
    expect(quoteTone('PENDING')).toBe('waiting');
    expect(quoteTone('OFFERED')).toBe('waiting');
    expect(quoteTone('DECLINED')).toBe('neutral');
    expect(quoteTone('APPROVED')).toBe('success');
    expect(quoteTone('REJECTED')).toBe('danger');
    expect(quoteTone('EXPIRED')).toBe('neutral');
  });

  it('shows its text with the tone as a class', () => {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const chip = (fixture.nativeElement as HTMLElement).querySelector('app-status-chip');

    expect(chip?.textContent).toBe('Pending');
    expect(chip?.classList).toContain('waiting');
  });
});
