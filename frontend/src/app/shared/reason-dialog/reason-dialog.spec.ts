import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { ReasonDialog } from './reason-dialog';

describe('ReasonDialog', () => {
  it('closes only with a written reason', async () => {
    const close = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        { provide: MatDialogRef, useValue: { close } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: { title: 'Suspend', message: 'Sure?', hint: 'Read by staff', confirm: 'Yes' },
        },
      ],
    });
    const fixture = TestBed.createComponent(ReasonDialog);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const submit = async (text: string) => {
      const area = page.querySelector('textarea')!;
      area.value = text;
      area.dispatchEvent(new Event('input'));
      page.querySelector('form')!.dispatchEvent(new Event('submit'));
      await fixture.whenStable();
    };

    await submit('  ');
    expect(close).not.toHaveBeenCalled();
    expect(page.textContent).toContain('Write a reason.');

    await submit(' Fraud. ');
    expect(close).toHaveBeenCalledWith('Fraud.');
  });

  it('closes with an empty reason when that is allowed', () => {
    const close = vi.fn();
    const data = { title: 'Decline', message: '', hint: '', confirm: 'Yes', optional: true };
    TestBed.configureTestingModule({
      providers: [
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    });
    const fixture = TestBed.createComponent(ReasonDialog);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Reason (optional)');
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(close).toHaveBeenCalledWith('');
  });
});
