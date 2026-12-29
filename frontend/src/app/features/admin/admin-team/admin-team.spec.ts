import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { AdminStore } from '../../../core/admin/admin-store';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { AdminTeam } from './admin-team';

const admin = (id: string, email: string, status: string) => ({
  id,
  email,
  status,
  createdAt: '2026-12-01T10:00:00Z',
});

describe('AdminTeam', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<AdminTeam>;
  let page: HTMLElement;

  async function list() {
    const call = await vi.waitFor(() =>
      http.expectOne((r) => r.method === 'GET' && r.url === '/api/v1/admin/admins'),
    );
    const items = [
      admin('1', 'me@agentshelf.example', 'ACTIVE'),
      admin('2', 'other@agentshelf.example', 'ACTIVE'),
      admin('3', 'gone@agentshelf.example', 'DISABLED'),
    ];
    call.flush({ items, page: 0, size: 25, totalItems: 3, totalPages: 1 });
    await fixture.whenStable();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    const signedIn = TestBed.inject(AdminStore).refresh();
    http.expectOne('/api/v1/admin/auth/me').flush({ id: '1', email: 'me@agentshelf.example' });
    await signedIn;
    fixture = TestBed.createComponent(AdminTeam);
    page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await list();
  });

  afterEach(() => http.verify());

  const named = (name: string) =>
    page.querySelector<HTMLButtonElement>(`button[aria-label="${name}"]`);

  it('lets nobody disable themselves', () => {
    expect(named('Disable me@agentshelf.example')).toBeNull();
    expect(named('Disable other@agentshelf.example')).not.toBeNull();
    expect(named('Invite again: gone@agentshelf.example')).not.toBeNull();
  });

  it('disables with a reason and loads the list again', async () => {
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of('Left the company'),
    } as never);

    named('Disable other@agentshelf.example')!.click();
    const call = await vi.waitFor(() => http.expectOne('/api/v1/admin/admins/2/disable'));
    expect(call.request.body).toEqual({ reason: 'Left the company' });
    call.flush(null, { status: 204, statusText: 'No Content' });
    await list();
  });

  it('shows why an invitation was refused', async () => {
    const input = page.querySelector<HTMLInputElement>('input[type=email]')!;
    input.value = 'other@agentshelf.example';
    input.dispatchEvent(new Event('input'));
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const { body, options } = problem(409, 'This person is already an admin.');
    http
      .expectOne((r) => r.method === 'POST' && r.url === '/api/v1/admin/admins')
      .flush(body, options);
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')!.textContent).toContain('already an admin');
  });
});
