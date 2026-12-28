import { Component, computed, inject } from '@angular/core';
import { SiteInfo } from '../core/site/site-info';

/** Where to read how personal data is used, on the pages that ask for it. */
@Component({
  selector: 'app-privacy-note',
  template: `
    @if (url(); as address) {
      <p>
        How we use your details:
        <a [href]="address" target="_blank" rel="noopener">privacy notice</a>.
      </p>
    }
  `,
  styles: `
    p {
      margin: var(--app-space-3) 0 0;
      color: var(--app-ink-muted);
      font-size: var(--app-text-sm);
    }
  `,
})
export class PrivacyNote {
  private readonly info = inject(SiteInfo);
  protected readonly url = computed(() => this.info.site()?.privacyUrl);

  constructor() {
    void this.info.load();
  }
}
