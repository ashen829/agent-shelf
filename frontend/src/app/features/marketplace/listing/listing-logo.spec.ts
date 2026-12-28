import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { LogoResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { ListingLogo, LOGO_POLL_MS } from './listing-logo';

const NONE: LogoResponse = { url: null, processing: false, rejectionReason: null };
const SHOWN: LogoResponse = { ...NONE, url: 'https://files.example/logo.png' };

describe('ListingLogo', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ListingLogo>;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  function render(logo: LogoResponse, locked = false) {
    fixture = TestBed.createComponent(ListingLogo);
    fixture.componentRef.setInput('logo', logo);
    fixture.componentRef.setInput('locked', locked);
    fixture.detectChanges();
  }

  const element = () => fixture.nativeElement as HTMLElement;
  const button = (text: string) =>
    [...element().querySelectorAll('button')].find((b) => b.textContent?.trim() === text);

  async function settle() {
    await vi.advanceTimersByTimeAsync(0);
    fixture.detectChanges();
  }

  function pick(file: File) {
    const picker = element().querySelector('input') as HTMLInputElement;
    Object.defineProperty(picker, 'files', { value: [file], configurable: true });
    picker.dispatchEvent(new Event('change'));
  }

  it('uploads a logo and shows it once it is processed', async () => {
    render(NONE);
    expect(element().textContent).toContain('No logo');

    pick(new File(['x'], 'logo.png', { type: 'image/png' }));
    const upload = http.expectOne('/api/v1/listing/logo');
    expect(upload.request.method).toBe('POST');
    expect((upload.request.body as FormData).get('file')).toBeInstanceOf(File);
    upload.flush({ ...NONE, processing: true });
    await settle();
    expect(element().textContent).toContain('Preparing your logo');
    expect(button('Add logo')?.disabled).toBe(true);

    // One failed look is not the end of it.
    await vi.advanceTimersByTimeAsync(LOGO_POLL_MS);
    const p = problem(500, 'Boom');
    http.expectOne('/api/v1/listing').flush(p.body, p.options);
    await settle();
    await vi.advanceTimersByTimeAsync(LOGO_POLL_MS);
    http.expectOne('/api/v1/listing').flush({ logo: SHOWN });
    await settle();

    expect(element().querySelector('img')?.src).toBe(SHOWN.url);
    expect(element().textContent).not.toContain('Preparing');
  });

  it('refuses a file over 10 MB without sending it', () => {
    render(NONE);
    const file = new File(['x'], 'big.png');
    Object.defineProperty(file, 'size', { value: 10 * 1024 * 1024 + 1 });

    pick(file);
    fixture.detectChanges();

    expect(element().textContent).toContain('larger than 10 MB');
  });

  it('shows why a file was refused and keeps the old logo', async () => {
    render({ ...SHOWN, rejectionReason: 'This JPEG file is damaged and can’t be read.' });
    expect(element().textContent).toContain('is damaged');

    pick(new File(['x'], 'logo.svg'));
    const p = problem(422, 'This file is not a JPEG, PNG or WebP image.');
    http.expectOne('/api/v1/listing/logo').flush(p.body, p.options);
    await settle();

    expect(element().textContent).toContain('not a JPEG, PNG or WebP');
    expect(element().querySelector('img')).not.toBeNull();
  });

  it('removes the logo', async () => {
    render(SHOWN);
    button('Remove logo')?.click();
    http
      .expectOne((r) => r.method === 'DELETE' && r.url === '/api/v1/listing/logo')
      .flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(element().textContent).toContain('No logo');
  });

  it('can’t change while the listing is locked', () => {
    render(SHOWN, true);

    expect(button('Replace logo')?.disabled).toBe(true);
    expect(button('Remove logo')?.disabled).toBe(true);
  });
});
