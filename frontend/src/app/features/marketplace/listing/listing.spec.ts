import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HttpTestingController } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatCheckboxHarness } from '@angular/material/checkbox/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatInputHarness } from '@angular/material/input/testing';
import { of } from 'rxjs';
import { ListingResponse } from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { Listing } from './listing';

const URL = '/api/v1/listing';

const DRAFT: ListingResponse = {
  enabled: true,
  status: 'DRAFT',
  name: 'Lanka Pipes',
  website: 'https://pipes.example',
  registrationNumber: 'PV 1',
  summary: 'Pipes.',
  city: 'Colombo',
  country: 'LK',
  contactEmail: 'sales@pipes.example',
  pricesVisible: false,
  stockVisible: false,
  locationsVisible: false,
  visitorsAllowed: false,
  visitorsSeePrices: false,
  changesInReview: false,
  submittedAt: null,
  verifiedAt: null,
  staffMessage: null,
  deliveryAreas: ['Colombo', 'Kandy'],
  hasProducts: true,
  visibleFields: 3,
  hiddenFields: 2,
  version: 4,
  logosEnabled: false,
  logo: { url: null, processing: false, rejectionReason: null },
};

describe('Listing', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<Listing>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render(listing: Partial<ListingResponse> = {}) {
    fixture = TestBed.createComponent(Listing);
    fixture.detectChanges();
    http.expectOne(URL).flush({ ...DRAFT, ...listing });
    await fixture.whenStable();
    fixture.detectChanges();
    const loader = TestbedHarnessEnvironment.loader(fixture);
    return {
      text: () => (fixture.nativeElement as HTMLElement).textContent ?? '',
      button: (label: string) => loader.getHarness(MatButtonHarness.with({ text: label })),
      buttons: async () =>
        Promise.all((await loader.getAllHarnesses(MatButtonHarness)).map((b) => b.getText())),
      input: (name: string) =>
        loader.getHarness(MatInputHarness.with({ selector: `[formControlName=${name}]` })),
      box: (label: string) => loader.getHarness(MatCheckboxHarness.with({ label })),
      loader,
    };
  }

  /** The click waits for the page to settle, which needs the answer: so answer while it waits. */
  async function answer(click: Promise<void>, url: string, body: object, options?: object) {
    const request = await vi.waitFor(() => http.expectOne(url));
    request.flush(body, options);
    await click;
    await fixture.whenStable();
    fixture.detectChanges();
    return request.request;
  }

  it('says so when the marketplace is switched off', async () => {
    const page = await render({ enabled: false });

    expect(page.text()).toContain('The marketplace is not open yet');
    expect(await page.buttons()).toEqual([]);
  });

  it('offers to try again when the listing could not be loaded', async () => {
    fixture = TestBed.createComponent(Listing);
    fixture.detectChanges();
    const p = problem(500, 'Boom');
    http.expectOne(URL).flush(p.body, p.options);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Could not load your listing');
    fixture.nativeElement.querySelector('.app-alert button').click();
    fixture.detectChanges();
    http.expectOne(URL).flush(DRAFT);
    await fixture.whenStable();
  });

  it('shows what is public, and what is not', async () => {
    const page = await render();

    expect(page.text()).toContain('3 shown, 2 hidden.');
    expect(page.text()).toContain('Colombo, Kandy.');
    expect(await (await page.box('Show prices')).isChecked()).toBe(false);
  });

  it('saves the profile with its version, then sends it for review', async () => {
    const page = await render();
    expect(await (await page.button('Save')).isDisabled()).toBe(true);

    await (await page.input('city')).setValue(' Galle ');
    await (await page.input('website')).setValue('');
    await (await page.box('Show prices')).check();
    expect(await (await page.button('Send for review')).isDisabled()).toBe(true);
    expect(fixture.componentInstance.hasUnsavedChanges()).toBe(true);

    const saved = await answer((await page.button('Save')).click(), URL, {
      ...DRAFT,
      city: 'Galle',
      pricesVisible: true,
      version: 5,
    });
    expect(saved.method).toBe('PUT');
    expect(saved.body).toMatchObject({
      city: 'Galle',
      website: null,
      pricesVisible: true,
      version: 4,
    });
    expect(fixture.componentInstance.hasUnsavedChanges()).toBe(false);

    const sent = await answer((await page.button('Send for review')).click(), `${URL}/submit`, {
      ...DRAFT,
      status: 'IN_REVIEW',
      version: 6,
    });
    expect(sent.body).toEqual({ version: 5 });
    expect(page.text()).toContain('We are checking your company.');
    expect(await (await page.input('name')).isDisabled()).toBe(true);
  });

  it('offers a logo only where images are switched on', async () => {
    await render({ logosEnabled: true });

    expect(fixture.nativeElement.querySelector('app-listing-logo')).not.toBeNull();
  });

  it('can’t be sent for review before it is saved or without products', async () => {
    const page = await render({ version: null, hasProducts: false });

    expect(await (await page.button('Send for review')).isDisabled()).toBe(true);
    expect(await (await page.button('Save')).isDisabled()).toBe(false);
    expect(page.text()).toContain('You need at least one product');
  });

  it('asks before taking a public listing down', async () => {
    const page = await render({ status: 'LISTED' });
    const open = vi
      .spyOn(TestBed.inject(MatDialog), 'open')
      .mockReturnValue({ afterClosed: () => of(false) } as never);

    await (await page.button('Take down')).click();
    http.expectNone(`${URL}/take-down`);

    open.mockReturnValue({ afterClosed: () => of(true) } as never);
    await answer((await page.button('Take down')).click(), `${URL}/take-down`, {
      ...DRAFT,
      status: 'UNLISTED',
      version: 5,
    });
    expect(page.text()).toContain('Buyers can’t find you now.');

    await answer((await page.button('Put back')).click(), `${URL}/put-back`, {
      ...DRAFT,
      status: 'LISTED',
    });
    expect(page.text()).toContain('can find your products');
  });

  it('withdraws a listing in review', async () => {
    const page = await render({ status: 'IN_REVIEW' });

    await answer((await page.button('Withdraw')).click(), `${URL}/withdraw`, DRAFT);
    expect(await (await page.input('name')).isDisabled()).toBe(false);
  });

  it('shows why staff sent it back or suspended it', async () => {
    const page = await render({ status: 'SUSPENDED', staffMessage: 'The website is not yours.' });

    expect(page.text()).toContain('The website is not yours.');
    expect(await page.buttons()).toEqual(['Save']);
    expect(await (await page.button('Save')).isDisabled()).toBe(true);
  });

  it('says that new company details are being checked', async () => {
    const page = await render({ status: 'LISTED', changesInReview: true });

    expect(page.text()).toContain('We are checking your new company details.');
  });

  it('puts the server’s message under its field', async () => {
    const page = await render();
    await (await page.input('website')).setValue('nonsense');
    const p = problem(422, 'Enter a website address.', [
      { field: 'website', message: 'Enter a website address.' },
    ]);

    await answer((await page.button('Save')).click(), URL, p.body, p.options);

    expect(page.text()).toContain('Enter a website address.');
    expect(page.text()).toContain('Check the marked fields.');
  });

  it('never overwrites someone else’s changes', async () => {
    const page = await render();
    await (await page.input('city')).setValue('Galle');
    const p = problem(409, 'Changed');
    await answer((await page.button('Save')).click(), URL, p.body, p.options);

    expect(page.text()).toContain('Someone else changed this listing');
    (await page.button('Load the latest version')).click();
    await vi.waitFor(() => http.expectOne(URL).flush({ ...DRAFT, city: 'Kandy', version: 9 }));
    await fixture.whenStable();
    expect(await (await page.input('city')).getValue()).toBe('Kandy');
  });

  it('does not send a form with mistakes', async () => {
    const page = await render();
    await (await page.input('name')).setValue('');
    await (await page.input('contactEmail')).setValue('nobody');

    await (await page.button('Save')).click();

    expect(page.text()).toContain('Enter a name of 2 to 100 characters.');
    expect(page.text()).toContain('Enter an email address like');
  });
});
