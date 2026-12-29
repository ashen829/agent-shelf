import { Component, input } from '@angular/core';
import { QuoteResponse } from '../../api/generated/models';

/** What a status means to the supplier, which decides its colour. */
export type StatusTone = 'waiting' | 'success' | 'danger' | 'neutral';

/** The tone of a quote's status. Waiting covers both a request and an offer nobody answered. */
export function quoteTone(status: QuoteResponse['status']): StatusTone {
  switch (status) {
    case 'PENDING':
    case 'OFFERED':
      return 'waiting';
    case 'APPROVED':
      return 'success';
    case 'REJECTED':
      return 'danger';
    default:
      return 'neutral';
  }
}

/** A short status label. Colour supports the text, never replaces it. */
@Component({
  selector: 'app-status-chip',
  host: { '[class]': 'tone()' },
  template: '<ng-content />',
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      padding: 2px var(--app-space-2);
      border-radius: 999px;
      font-size: var(--app-text-xs);
      font-weight: 500;
      line-height: 1.6;
      white-space: nowrap;
    }
    :host(.waiting) {
      color: var(--app-waiting);
      background: var(--app-waiting-bg);
    }
    :host(.success) {
      color: var(--app-success);
      background: var(--app-success-bg);
    }
    :host(.danger) {
      color: var(--app-danger);
      background: var(--app-danger-bg);
    }
    :host(.neutral) {
      color: var(--app-neutral);
      background: var(--app-neutral-bg);
    }
  `,
})
export class StatusChip {
  readonly tone = input<StatusTone>('neutral');
}
