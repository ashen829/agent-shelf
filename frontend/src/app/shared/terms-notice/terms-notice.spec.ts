import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { problem } from '../../testing/test-setup';
import { TermsNotice } from './terms-notice';

const TERMS = { url: 'https://legal.example/b', version: 'b-3' };

describe('TermsNotice', () => {
  function create(terms: typeof TERMS | null, accept: (version: string) => Promise<void>) {
    const fixture = TestBed.createComponent(TermsNotice);
    fixture.componentRef.setInput('terms', terms);
    fixture.componentRef.setInput('name', 'buyer terms');
    fixture.componentRef.setInput('accept', accept);
    fixture.detectChanges();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  it('shows nothing when everything is accepted', () => {
    expect(create(null, vi.fn()).page.textContent).toBe('');
  });

  it('accepts the version that was shown', () => {
    const accept = vi.fn().mockResolvedValue(undefined);
    create(TERMS, accept).page.querySelector('button')!.click();
    expect(accept).toHaveBeenCalledWith('b-3');
  });

  it('shows why it could not be saved', async () => {
    const { body, options } = problem(422, 'The terms have just changed.');
    const accept = () => Promise.reject(new HttpErrorResponse({ error: body, ...options }));
    const { fixture, page } = create(TERMS, accept);
    page.querySelector('button')!.click();
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('have just changed');
    });
  });
});
