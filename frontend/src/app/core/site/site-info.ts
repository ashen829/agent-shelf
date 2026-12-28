import { inject, Injectable, signal } from '@angular/core';
import { SiteResponse } from '../../api/generated/models';
import { SiteApi } from '../../api/generated/services';

/** Who runs this AgentShelf and what is open: settings of the server, not known at build time. */
@Injectable({ providedIn: 'root' })
export class SiteInfo {
  private readonly api = inject(SiteApi);
  private readonly state = signal<SiteResponse | null>(null);
  private loading?: Promise<void>;

  readonly site = this.state.asReadonly();
  readonly failed = signal(false);

  /** Asks once. Without an answer the pages simply leave these details out. */
  load(): Promise<void> {
    this.loading ??= this.api
      .getSite()
      .then((site) => this.state.set(site))
      .catch(() => this.failed.set(true));
    return this.loading;
  }
}
