import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { PhotoResponse, PhotoSettingsResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { POLL_MS, ProductPhotos } from './product-photos';

const PRODUCT = 'p1';
const SETTINGS: PhotoSettingsResponse = {
  enabled: true,
  maxFileBytes: 10 * 1024 * 1024,
  maxPhotosPerProduct: 3,
  quotaBytes: 2 * 1024 ** 3,
  usedBytes: 5 * 1024 * 1024,
};

function photo(id: string, overrides: Partial<PhotoResponse> = {}): PhotoResponse {
  return {
    id,
    kind: 'PHOTO',
    status: 'READY',
    largeUrl: `https://media.test/${id}/large.jpg`,
    thumbnailUrl: `https://media.test/${id}/thumbnail.jpg`,
    width: 800,
    height: 600,
    altText: null,
    videoProvider: null,
    videoUrl: null,
    position: 0,
    version: 1,
    createdAt: '2026-12-23T10:00:00Z',
    ...overrides,
  };
}

function video(id: string): PhotoResponse {
  return photo(id, {
    kind: 'VIDEO',
    largeUrl: null,
    thumbnailUrl: null,
    width: null,
    height: null,
    videoProvider: 'YOUTUBE',
    videoUrl: 'https://www.youtube.com/watch?v=dQw4w9WgXcQ',
  });
}

function page(items: PhotoResponse[]) {
  return { items, page: 0, size: 50, totalItems: items.length, totalPages: 1 };
}

describe('ProductPhotos', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  async function render(photos: PhotoResponse[], settings = SETTINGS) {
    const fixture = TestBed.createComponent(ProductPhotos);
    fixture.componentRef.setInput('productId', PRODUCT);
    fixture.detectChanges();
    (await vi.waitFor(() => http.expectOne('/api/v1/photo-settings'))).flush(settings);
    if (settings.enabled) {
      (
        await vi.waitFor(() =>
          http.expectOne((r) => r.url === `/api/v1/products/${PRODUCT}/photos`),
        )
      ).flush(page(photos));
    }
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(fixture.componentInstance['loading']()).toBe(false);
    });
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  function button(element: HTMLElement, label: string): HTMLButtonElement {
    const found = [...element.querySelectorAll('button')].find(
      (b) => b.getAttribute('aria-label') === label || b.textContent?.trim() === label,
    );
    if (!found) {
      throw new Error(`No button ${label}`);
    }
    return found;
  }

  it('shows nothing while photos are switched off', async () => {
    const { element } = await render([], { ...SETTINGS, enabled: false });

    expect(element.textContent?.trim()).toBe('');
  });

  it('shows the photos in order with their alt text, the limits and the storage used', async () => {
    const { element } = await render([photo('a', { altText: 'Front' }), photo('b')]);

    const images = [...element.querySelectorAll('img')];
    expect(images.map((i) => i.getAttribute('alt'))).toEqual(['Front', 'Photo 2']);
    expect(images[0].getAttribute('src')).toBe('https://media.test/a/thumbnail.jpg');
    expect(element.textContent).toContain('up to 3 together');
    expect(element.textContent).toContain('5 MB of 2 GB used');
    expect(button(element, 'Move photo 1 earlier').disabled).toBe(true);
    expect(button(element, 'Move photo 2 later').disabled).toBe(true);
  });

  it('explains an empty product and a rejected photo', async () => {
    const empty = await render([]);
    expect(empty.element.textContent).toContain('No photos or videos yet');
    empty.fixture.destroy();

    const rejected = await render([
      photo('r', {
        status: 'REJECTED',
        rejectionReason: 'This JPEG file is damaged.',
        thumbnailUrl: null,
      }),
    ]);
    expect(rejected.element.textContent).toContain('Not accepted');
    expect(rejected.element.textContent).toContain('This JPEG file is damaged.');
  });

  it('uploads picked files and follows their processing until ready', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    const { fixture, element } = await render([]);
    const file = new File([new Uint8Array([0xff, 0xd8, 0xff])], 'front.jpg', {
      type: 'image/jpeg',
    });
    const input = element.querySelector('input[type=file]') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [file] });

    input.dispatchEvent(new Event('change'));
    const upload = await vi.waitFor(() => http.expectOne(`/api/v1/products/${PRODUCT}/photos`));
    expect(upload.request.method).toBe('POST');
    expect((upload.request.body as FormData).get('file')).toBe(file);
    upload.flush(photo('n', { status: 'UPLOADED', thumbnailUrl: null }), {
      status: 202,
      statusText: 'Accepted',
    });
    (await vi.waitFor(() => http.expectOne('/api/v1/photo-settings'))).flush(SETTINGS);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.textContent).toContain('Processing');
    });

    await vi.advanceTimersByTimeAsync(POLL_MS);
    http.expectOne((r) => r.url === `/api/v1/products/${PRODUCT}/photos`).flush(page([photo('n')]));
    (await vi.waitFor(() => http.expectOne('/api/v1/photo-settings'))).flush(SETTINGS);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('img')).not.toBeNull();
    });
  });

  it('refuses a file over the size limit without sending it, and shows server refusals', async () => {
    const { fixture, element } = await render([]);
    const big = new File([new Uint8Array(11 * 1024 * 1024)], 'huge.jpg', { type: 'image/jpeg' });
    const svg = new File(['<svg/>'], 'logo.jpg', { type: 'image/jpeg' });
    const input = element.querySelector('input[type=file]') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [big, svg] });

    input.dispatchEvent(new Event('change'));
    const refused = await vi.waitFor(() => http.expectOne(`/api/v1/products/${PRODUCT}/photos`));
    expect((refused.request.body as FormData).get('file')).toBe(svg);
    const { body, options } = problem(422, 'This file is not a JPEG, PNG or WebP image.');
    refused.flush(body, options);
    (await vi.waitFor(() => http.expectOne('/api/v1/photo-settings'))).flush(SETTINGS);

    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.textContent).toContain('huge.jpg is larger than 10 MB');
      expect(element.textContent).toContain(
        'logo.jpg: This file is not a JPEG, PNG or WebP image.',
      );
    });
  });

  it('turns Add photos off at the limit', async () => {
    const { element } = await render([photo('a'), photo('b'), photo('c')]);

    expect(button(element, 'Add photos').disabled).toBe(true);
    expect(element.textContent).toContain('the most photos and videos it can have');
  });

  it('saves alt text with the photo’s version', async () => {
    const { fixture, element } = await render([photo('a')]);
    const input = element.querySelector('input[matInput]') as HTMLInputElement;

    input.value = ' Front view ';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(element, 'Save alt text').click();

    const request = await vi.waitFor(() => http.expectOne('/api/v1/photos/a'));
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ altText: 'Front view', version: 1 });
    request.flush(photo('a', { altText: 'Front view', version: 2 }));
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('img')?.getAttribute('alt')).toBe('Front view');
    });
  });

  it('moves a photo earlier and explains when the photos changed meanwhile', async () => {
    const { fixture, element } = await render([photo('a'), photo('b')]);

    button(element, 'Move photo 2 earlier').click();
    const request = await vi.waitFor(() =>
      http.expectOne(`/api/v1/products/${PRODUCT}/photos/order`),
    );
    expect(request.request.body).toEqual({ ids: ['b', 'a'] });
    request.flush(page([photo('b'), photo('a')]));
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('img')?.getAttribute('src')).toContain('/b/');
    });

    button(element, 'Move photo 2 earlier').click();
    const { body, options } = problem(409, 'The photos of this product changed.');
    (await vi.waitFor(() => http.expectOne(`/api/v1/products/${PRODUCT}/photos/order`))).flush(
      body,
      options,
    );
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('[role=alert]')?.textContent).toContain('Reload the page');
    });
  });

  it('deletes a photo after confirming', async () => {
    const { fixture, element } = await render([photo('a'), photo('b')]);
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as never);

    button(element, 'Delete photo 1').click();

    const request = await vi.waitFor(() => http.expectOne('/api/v1/photos/a'));
    expect(request.request.method).toBe('DELETE');
    request.flush(null, { status: 204, statusText: 'No Content' });
    (await vi.waitFor(() => http.expectOne('/api/v1/photo-settings'))).flush(SETTINGS);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelectorAll('img')).toHaveLength(1);
    });
  });

  it('shows a video as a link that opens on its site', async () => {
    const { element } = await render([video('v')]);

    const link = element.querySelector('a[target=_blank]') as HTMLAnchorElement;
    expect(link.href).toBe('https://www.youtube.com/watch?v=dQw4w9WgXcQ');
    expect(link.rel).toBe('noopener noreferrer');
    expect(link.textContent).toContain('Watch on YouTube');
    expect(button(element, 'Delete video 1')).toBeTruthy();
    expect(element.textContent).toContain('Description');
  });

  it('adds a video link and shows why a link was refused', async () => {
    const { fixture, element } = await render([]);
    const input = element.querySelector('input[name=videoUrl]') as HTMLInputElement;

    button(element, 'Add video').click();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('#video-error')?.textContent).toContain('Paste a link');
    });

    input.value = 'https://evil.test/x';
    input.dispatchEvent(new Event('input'));
    button(element, 'Add video').click();
    const refused = await vi.waitFor(() => http.expectOne(`/api/v1/products/${PRODUCT}/videos`));
    expect(refused.request.body).toEqual({ url: 'https://evil.test/x' });
    const { body, options } = problem(422, 'Paste a link to a YouTube or Vimeo video.');
    refused.flush(body, options);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('#video-error')?.textContent).toContain('YouTube or Vimeo');
      expect(input.getAttribute('aria-invalid')).toBe('true');
    });

    input.value = ' https://youtu.be/dQw4w9WgXcQ ';
    input.dispatchEvent(new Event('input'));
    button(element, 'Add video').click();
    const added = await vi.waitFor(() => http.expectOne(`/api/v1/products/${PRODUCT}/videos`));
    expect(added.request.body).toEqual({ url: 'https://youtu.be/dQw4w9WgXcQ' });
    added.flush(video('v'), { status: 201, statusText: 'Created' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.textContent).toContain('Watch on YouTube');
      expect(input.value).toBe('');
      expect(element.querySelector('#video-error')).toBeNull();
    });
  });

  it('keeps the photo when the delete is cancelled', async () => {
    const { element } = await render([photo('a')]);
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(false),
    } as never);

    button(element, 'Delete photo 1').click();
    await new Promise((r) => setTimeout(r));

    http.expectNone('/api/v1/photos/a');
  });
});
