import { Component } from '@angular/core';

/** What happens in one picture: a request to an assistant and the quote the supplier sees. */
@Component({
  selector: 'app-quote-example',
  template: `
    <figure>
      <p class="asks">
        <span class="who">Buyer, to an AI assistant</span>
        Find PVC pipe, 20 mm, for a site in Kandy. We need 200. Ask for a quote.
      </p>
      <div class="quote">
        <span class="who">Supplier, in AgentShelf</span>
        <p class="title">
          <strong>Quote request</strong> <span class="chip">Waiting for you</span>
        </p>
        <dl>
          <div>
            <dt>PVC pipe 20 mm × 200</dt>
            <dd>LKR 34,000.00</dd>
          </div>
          <div>
            <dt>Unit price from 50 units</dt>
            <dd>LKR 170.00</dd>
          </div>
          <div>
            <dt>Delivery</dt>
            <dd>Kandy</dd>
          </div>
        </dl>
      </div>
      <figcaption>An example with made-up products and prices.</figcaption>
    </figure>
  `,
  styles: `
    figure {
      display: grid;
      gap: var(--app-space-4);
      margin: 0;
      padding: var(--app-space-5);
      border-radius: var(--app-radius);
      background: var(--app-page);
      font-size: var(--app-text-md);
      line-height: 1.5;
    }
    .who {
      display: block;
      margin-bottom: var(--app-space-1);
      color: var(--app-ink-muted);
      font-size: var(--app-text-sm);
    }
    .asks {
      margin: 0 var(--app-space-6) 0 0;
      padding: var(--app-space-4);
      border-radius: var(--app-radius);
      background: var(--app-accent-tint);
      color: var(--app-accent-ink);
    }
    .asks .who {
      color: inherit;
    }
    .quote {
      padding: var(--app-space-4);
      border: 1px solid var(--app-line);
      border-radius: var(--app-radius);
      background: var(--mat-sys-surface);
    }
    .title {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: var(--app-space-2);
      margin: 0;
    }
    .chip {
      padding: 0 var(--app-space-2);
      border-radius: var(--app-radius);
      background: var(--app-waiting-bg);
      color: var(--app-waiting);
      font-size: var(--app-text-sm);
    }
    dl {
      margin: var(--app-space-3) 0 0;
    }
    dl div {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 0 var(--app-space-4);
      padding: var(--app-space-2) 0;
      border-top: 1px solid var(--app-line);
    }
    dd {
      margin: 0;
    }
    figcaption {
      color: var(--app-ink-muted);
      font-size: var(--app-text-sm);
    }
  `,
})
export class QuoteExample {}
