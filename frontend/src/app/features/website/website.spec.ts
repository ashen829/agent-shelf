import { Clipboard } from '@angular/cdk/clipboard';
import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Meta, Title } from '@angular/platform-browser';
import { RouterTestingHarness } from '@angular/router/testing';
import { SiteResponse } from '../../api/generated/models';
import { SiteInfo } from '../../core/site/site-info';
import { appTestProviders, problem, SITE } from '../../testing/test-setup';

describe('Website', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  async function open(path: string): Promise<{ page: HTMLElement; update: () => void }> {
    const harness = await RouterTestingHarness.create(path);
    harness.detectChanges();
    return {
      page: harness.fixture.nativeElement as HTMLElement,
      update: () => harness.detectChanges(),
    };
  }

  /** The header's own request, whether it was sent already or not. */
  async function answer(site: SiteResponse | null): Promise<void> {
    const done = TestBed.inject(SiteInfo).load();
    const request = http.expectOne('/api/v1/site');
    if (site) {
      request.flush(site);
    } else {
      const { body, options } = problem(503, 'Not now.');
      request.flush(body, options);
    }
    await done;
  }

  it.each([
    ['/', 'Wholesale products from checked suppliers'],
    ['/for-suppliers', 'Be found when a buyer asks an AI'],
    ['/for-buyers', 'Ask your assistant to find suppliers'],
    ['/how-results-work', 'How results work'],
    ['/contact', 'Contact'],
    ['/chat', 'Chat'],
  ])('shows %s with one heading, a title and a description', async (path, heading) => {
    const { page } = await open(path);

    expect([...page.querySelectorAll('h1')].map((h) => h.textContent.trim())).toEqual([heading]);
    expect(TestBed.inject(Title).getTitle()).toContain('AgentShelf');
    const description = TestBed.inject(Meta).getTag('name=description')?.content ?? '';
    expect(description.length).toBeGreaterThan(50);
    expect(description.length).toBeLessThanOrEqual(160);
    // Nobody needs an account here, so nobody is asked who they are.
    http.expectNone('/api/v1/auth/me');
  });

  it('shows who runs it and only the legal texts that exist', async () => {
    const { page, update } = await open('/contact');
    await answer(SITE);
    update();

    expect(page.querySelector('footer')?.textContent).toContain(
      'AgentShelf is run by Example Ltd.',
    );
    expect(page.querySelector('footer a[href="https://example.com/privacy"]')).not.toBeNull();
    expect(page.querySelector('footer')?.textContent).not.toContain('Buyer terms');
    expect(page.querySelector('main a[href="mailto:help@example.com"]')).not.toBeNull();
  });

  it('says so when there is no contact address yet, or it did not load', async () => {
    const { page, update } = await open('/contact');
    expect(page.querySelector('main')?.textContent).toContain('Loading our address');
    await answer({ ...SITE, contactEmail: null });
    update();

    expect(page.querySelector('main')?.textContent).toContain('will be here soon');
  });

  it('asks for a reload when the address did not load', async () => {
    const { page, update } = await open('/contact');
    await answer(null);
    update();

    expect(page.querySelector('main [role=alert]')?.textContent).toContain('reload the page');
  });

  it('gives buyers the address of this site to copy', async () => {
    const copy = vi.spyOn(TestBed.inject(Clipboard), 'copy').mockReturnValue(true);
    const { page, update } = await open('/for-buyers');
    await vi.waitFor(() => {
      update();
      expect(page.querySelector('.address code')?.textContent).toBe(`${location.origin}/mcp`);
    });
    page.querySelector<HTMLButtonElement>('.address button')?.click();
    update();

    expect(copy).toHaveBeenCalledWith(`${location.origin}/mcp`);
    expect(page.querySelector('.address [role=status]')?.textContent).toBe('Copied.');
    expect(page.querySelector('pre')?.textContent).toContain(`${location.origin}/mcp`);
  });

  it('offers no buyer account while the marketplace is closed', async () => {
    const { page, update } = await open('/for-buyers');
    expect(page.querySelectorAll('a[href="/buyer/signup"]')).toHaveLength(2);
    await answer({ ...SITE, marketplaceOpen: false });
    update();

    expect(page.querySelector('main')?.textContent).toContain('Buyer accounts aren’t open yet');
    expect(page.querySelectorAll('a[href="/buyer/signup"]')).toHaveLength(0);
  });

  it('leads to the chat only while visitors may use it', async () => {
    const { page, update } = await open('/for-buyers');
    expect(page.querySelectorAll('a[href="/chat"]')).toHaveLength(0);
    await answer(SITE);
    update();

    expect(page.querySelectorAll('a[href="/chat"]')).toHaveLength(3);
  });

  it('shows the page for suppliers while the shop is closed', async () => {
    const { page, update } = await open('/');
    await answer({ ...SITE, shopOpen: false });
    update();

    expect(page.querySelector('h1')?.textContent).toContain('Your price list');
    expect(page.querySelector('header form')).toBeNull();
    expect(page.querySelectorAll('a[href^="/shop"]')).toHaveLength(0);
    http.expectNone('/api/v1/shop/home');
  });

  it('tells about an unknown address', async () => {
    const { page } = await open('/no-such-page');

    expect(page.querySelector('h1')?.textContent).toBe('Page not found');
  });
});
