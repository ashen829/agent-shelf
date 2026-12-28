import { DOCUMENT, inject, Injectable } from '@angular/core';

/** Loads an address outside the Angular app, on this server or another. */
@Injectable({ providedIn: 'root' })
export class LeaveApp {
  private readonly location = inject(DOCUMENT).location;

  /** Only web addresses: a `javascript:` address would run in our page. */
  to(address: string): void {
    const url = new URL(address, this.location.origin);
    if (url.protocol !== 'https:' && url.protocol !== 'http:') {
      throw new Error('Not a web address');
    }
    this.location.assign(url.href);
  }
}
