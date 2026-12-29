import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { appTestProviders, problem } from '../../testing/test-setup';
import { MarketplaceFeature } from './marketplace-feature';

describe('MarketplaceFeature', () => {
  it('is off until the server says otherwise, and keeps the last answer on an error', async () => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    const http = TestBed.inject(HttpTestingController);
    const feature = TestBed.inject(MarketplaceFeature);
    expect(feature.enabled()).toBe(false);

    let done = feature.refresh();
    http.expectOne('/api/v1/listing').flush({ enabled: true });
    await done;
    expect(feature.enabled()).toBe(true);

    done = feature.refresh();
    const p = problem(500, 'Boom');
    http.expectOne('/api/v1/listing').flush(p.body, p.options);
    await done;
    expect(feature.enabled()).toBe(true);
  });
});
