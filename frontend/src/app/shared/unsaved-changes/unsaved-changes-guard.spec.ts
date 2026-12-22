import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRouteSnapshot, RouterStateSnapshot } from '@angular/router';
import { of } from 'rxjs';
import { HasUnsavedChanges, unsavedChangesGuard } from './unsaved-changes-guard';

describe('unsavedChangesGuard', () => {
  function run(unsaved: boolean) {
    const component: HasUnsavedChanges = { hasUnsavedChanges: () => unsaved };
    return TestBed.runInInjectionContext(() =>
      unsavedChangesGuard(
        component,
        {} as ActivatedRouteSnapshot,
        {} as RouterStateSnapshot,
        {} as RouterStateSnapshot,
      ),
    );
  }

  it('lets the user leave without asking when nothing is unsaved', async () => {
    const open = vi.spyOn(TestBed.inject(MatDialog), 'open');

    expect(await run(false)).toBe(true);
    expect(open).not.toHaveBeenCalled();
  });

  it('asks first, and leaves only when the user confirms', async () => {
    const open = vi.spyOn(TestBed.inject(MatDialog), 'open');

    open.mockReturnValue({ afterClosed: () => of(true) } as never);
    expect(await run(true)).toBe(true);

    open.mockReturnValue({ afterClosed: () => of(false) } as never);
    expect(await run(true)).toBe(false);

    open.mockReturnValue({ afterClosed: () => of(undefined) } as never);
    expect(await run(true)).toBe(false);
  });
});
