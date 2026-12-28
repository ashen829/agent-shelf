import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { AdminLogin } from './admin-login';

describe('AdminLogin', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<AdminLogin>;
  let page: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AdminLogin);
    fixture.componentRef.setInput('returnUrl', '/admin/log');
    page = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  });

  afterEach(() => http.verify());

  function type(selector: string, value: string): void {
    const input = page.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function submit(): void {
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
  }

  async function passwordStep(): Promise<void> {
    type('input[type=email]', 'staff@agentshelf.example');
    type('input[type=password]', 'a long staff password');
    submit();
    http.expectOne('/api/v1/admin/auth/login').flush({ token: 'tok' });
    await fixture.whenStable();
  }

  it('asks for the emailed code after the password, then opens the page', async () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    await passwordStep();
    expect(page.querySelector('h1')!.textContent).toContain('Enter your code');

    type('input', ' 012345 ');
    submit();
    const call = http.expectOne('/api/v1/admin/auth/code');
    expect(call.request.body).toEqual({ token: 'tok', code: '012345' });
    call.flush({ id: '1', email: 'staff@agentshelf.example' });
    await fixture.whenStable();

    expect(navigate).toHaveBeenCalledWith('/admin/log');
  });

  it('sends nothing until the code has 6 digits', async () => {
    await passwordStep();
    type('input', '12345');
    submit();
    await fixture.whenStable();

    expect(page.textContent).toContain('Enter the 6 digits from the email.');
  });

  it('shows why a login failed and how long to wait', async () => {
    type('input[type=email]', 'staff@agentshelf.example');
    type('input[type=password]', 'wrong');
    submit();
    const { body } = problem(429, 'Too many failed attempts.');
    http
      .expectOne('/api/v1/admin/auth/login')
      .flush(body, { status: 429, statusText: 'Error', headers: { 'Retry-After': '61' } });
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')!.textContent).toContain('Try again in 2 minutes.');
  });
});
