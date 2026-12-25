import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { BulkPhotosDialog } from './bulk-photos-dialog';

const MAX = 1024;

function jpeg(name: string, size = 3): File {
  return new File([new Uint8Array(size)], name, { type: 'image/jpeg' });
}

function added(sku: string) {
  return {
    productId: 'p-' + sku,
    sku,
    photo: {
      id: 'ph-' + sku,
      kind: 'PHOTO',
      status: 'UPLOADED',
      altText: null,
      createdAt: '2026-12-25T10:00:00Z',
      height: null,
      width: null,
      largeUrl: null,
      thumbnailUrl: null,
      videoProvider: null,
      videoUrl: null,
      position: 0,
      version: 0,
    },
  };
}

describe('BulkPhotosDialog', () => {
  let http: HttpTestingController;
  let closed: boolean | undefined;

  beforeEach(() => {
    closed = undefined;
    TestBed.configureTestingModule({
      providers: [
        ...appTestProviders(),
        { provide: MAT_DIALOG_DATA, useValue: { maxFileBytes: MAX } },
        {
          provide: MatDialogRef,
          useValue: { close: (value: boolean) => (closed = value), disableClose: false },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  function render() {
    const fixture = TestBed.createComponent(BulkPhotosDialog);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const pick = (...files: File[]) => {
      const input = element.querySelector('input[type=file]') as HTMLInputElement;
      Object.defineProperty(input, 'files', { value: files, configurable: true });
      input.dispatchEvent(new Event('change'));
    };
    const row = (name: string) =>
      [...element.querySelectorAll('li')].find((li) => li.textContent?.includes(name))
        ?.textContent ?? '';
    const button = (label: string) =>
      [...element.querySelectorAll('button')].find((b) => b.textContent?.trim() === label)!;
    return { fixture, element, pick, row, button };
  }

  async function nextUpload() {
    return vi.waitFor(() => http.expectOne('/api/v1/photos'));
  }

  it('uploads the files one at a time and says which product each went to', async () => {
    const { fixture, element, pick, row, button } = render();

    pick(jpeg('CHAIR-1.jpg'), jpeg('SOFA-9.jpg'));
    const first = await nextUpload();
    expect((first.request.body as FormData).get('file')).toHaveProperty('name', 'CHAIR-1.jpg');
    http.expectNone('/api/v1/photos'); // the second waits for the first
    first.flush(added('CHAIR-1'), { status: 202, statusText: 'Accepted' });

    const second = await nextUpload();
    const { body, options } = problem(422, 'No product has the SKU SOFA-9.');
    second.flush(body, options);

    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(row('CHAIR-1.jpg')).toContain('Added to CHAIR-1');
      expect(row('SOFA-9.jpg')).toContain('No product has the SKU SOFA-9.');
      expect(element.querySelector('[role=status]')?.textContent).toContain('1 added, 1 not added');
    });
    button('Done').click();
    expect(closed).toBe(true);
  });

  it('never sends a file over the size limit', async () => {
    const { fixture, pick, row, button } = render();

    pick(jpeg('BIG.jpg', MAX + 1));
    fixture.detectChanges();

    http.expectNone('/api/v1/photos');
    expect(row('BIG.jpg')).toContain('Larger than 1 KB');
    button('Done').click();
    expect(closed).toBe(false);
  });

  it('waits for the upload limit and then carries on with the same file', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    const { fixture, element, pick, row } = render();

    pick(jpeg('A.jpg'));
    const limited = await nextUpload();
    const { body, options } = problem(429, 'Too many uploads at once.');
    limited.flush(body, { ...options, headers: { 'Retry-After': '2' } });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('[role=status]')?.textContent).toContain('Carrying on in 2 s');
    });

    await vi.advanceTimersByTimeAsync(2000);
    const retried = await nextUpload();
    expect((retried.request.body as FormData).get('file')).toHaveProperty('name', 'A.jpg');
    retried.flush(added('A'), { status: 202, statusText: 'Accepted' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(row('A.jpg')).toContain('Added to A');
    });
  });

  it('stops after the file being sent and leaves the rest unsent', async () => {
    const { fixture, pick, row, button } = render();

    pick(jpeg('A.jpg'), jpeg('B.jpg'));
    const first = await nextUpload();
    fixture.detectChanges();
    button('Stop').click();
    first.flush(added('A'), { status: 202, statusText: 'Accepted' });

    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(row('A.jpg')).toContain('Added to A');
      expect(row('B.jpg')).toContain('Not sent');
    });
    http.expectNone('/api/v1/photos');
  });
});
