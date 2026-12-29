import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { CategorySummaryPage } from '../../../../api/generated/models';
import { problem } from '../../../../testing/test-setup';
import { provideApiConfiguration } from '../../../../api/generated/api-configuration';
import { CategoryList } from './category-list';

function page(
  items: CategorySummaryPage['items'],
  totalItems = items.length,
  size = 50,
): CategorySummaryPage {
  return { items, page: 0, size, totalItems, totalPages: Math.ceil(totalItems / size) };
}

describe('CategoryList', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        // Only this page, so the app's sign-in guard stays out of the way.
        provideRouter([{ path: 'categories', component: CategoryList }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideApiConfiguration(''),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function open() {
    const harness = await RouterTestingHarness.create();
    const component = await harness.navigateByUrl('/categories', CategoryList);
    return { harness, component, element: harness.fixture.nativeElement as HTMLElement };
  }

  async function settle(harness: RouterTestingHarness) {
    await harness.fixture.whenStable();
    harness.detectChanges();
  }

  it('says where a category is and what its subcategories hold', async () => {
    const { harness, element } = await open();
    http
      .expectOne((r) => r.url === '/api/v1/categories')
      .flush(
        page([
          {
            id: 'c1',
            name: 'Pipes',
            parentId: 'c2',
            parentName: 'Plumbing',
            fieldCount: 2,
            productCount: 14,
            subcategoryProductCount: 0,
            version: 1,
          },
          {
            id: 'c2',
            name: 'Plumbing',
            fieldCount: 0,
            productCount: 0,
            subcategoryProductCount: 14,
            version: 1,
          },
        ]),
      );
    await settle(harness);

    const [pipes, plumbing] = element.querySelectorAll('tr.category-row');
    expect(pipes.textContent).toContain('In Plumbing');
    expect(pipes.textContent).not.toContain('in subcategories');
    expect(plumbing.textContent).toContain('14 in subcategories');
  });

  it('lists categories with their field and active product counts', async () => {
    const { harness, element } = await open();

    const request = http.expectOne((r) => r.url === '/api/v1/categories');
    expect(request.request.params.get('page')).toBe('0');
    expect(request.request.params.get('size')).toBe('50');
    request.flush(
      page([
        {
          id: 'c1',
          name: 'Pipes',
          fieldCount: 2,
          productCount: 14,
          subcategoryProductCount: 0,
          version: 1,
        },
        {
          id: 'c2',
          name: 'Vehicles',
          fieldCount: 8,
          productCount: 0,
          subcategoryProductCount: 0,
          version: 3,
        },
      ]),
    );
    await settle(harness);

    const rows = [...element.querySelectorAll('tr.category-row')].map((r) =>
      r.textContent?.replace(/\s+/g, ' ').trim(),
    );
    expect(rows).toHaveLength(2);
    expect(rows[0]).toContain('Pipes');
    expect(rows[0]).toContain('2');
    expect(rows[0]).toContain('14');
    expect(element.querySelector('a[href="/categories/c2"]')?.textContent).toContain('Vehicles');
    expect(element.querySelector('a[aria-label="Edit Pipes"]')).not.toBeNull();
    expect(element.querySelector('a[href="/categories/new"]')?.textContent).toContain(
      'New category',
    );
  });

  it('explains what categories are when there are none', async () => {
    const { harness, element } = await open();

    http.expectOne((r) => r.url === '/api/v1/categories').flush(page([]));
    await settle(harness);

    expect(element.querySelector('.app-empty h2')?.textContent).toContain('No categories yet');
    expect(element.querySelector('table')).toBeNull();
    expect(element.querySelectorAll('a[href="/categories/new"]').length).toBeGreaterThan(0);
  });

  it('shows the problem when the list cannot be loaded', async () => {
    const { harness, element } = await open();

    const { body, options } = problem(500, 'The server could not list categories.');
    http.expectOne((r) => r.url === '/api/v1/categories').flush(body, options);
    await settle(harness);

    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      'The server could not list categories.',
    );
  });

  it('pages through more than 50 categories', async () => {
    const { harness, element } = await open();
    const items = Array.from({ length: 50 }, (_, i) => ({
      id: `c${i}`,
      name: `Category ${i}`,
      fieldCount: 0,
      productCount: 0,
      subcategoryProductCount: 0,
      version: 0,
    }));
    http.expectOne((r) => r.url === '/api/v1/categories').flush(page(items, 60));
    await settle(harness);

    const next = element.querySelector<HTMLButtonElement>(
      'button.mat-mdc-paginator-navigation-next',
    );
    expect(next).not.toBeNull();
    next?.click();
    // Waiting for the page to settle would wait for this very request: just let it start.
    harness.detectChanges();

    const second = await vi.waitFor(() =>
      http.expectOne((r) => r.url === '/api/v1/categories' && r.params.get('page') === '1'),
    );
    second.flush({ ...page([], 60), page: 1 });
  });
});
