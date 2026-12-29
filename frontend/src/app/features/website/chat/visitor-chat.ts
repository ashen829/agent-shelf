import { afterNextRender, Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterLink } from '@angular/router';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { SiteInfo } from '../../../core/site/site-info';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Chat } from '../../chat/chat';
import { pageMeta } from '../../../core/site/page-meta';

/** The chat for everyone (ADR 0034). Buyers who are signed in go on to their own. */
@Component({
  selector: 'app-visitor-chat',
  imports: [Chat, MatButtonModule, PageHeader, RouterLink],
  templateUrl: './visitor-chat.html',
  styles: `
    .page {
      max-width: var(--app-content-width);
      margin: 0 auto;
      padding: var(--app-space-6) var(--app-space-5);
      box-sizing: border-box;
    }
  `,
})
export class VisitorChat {
  /** The open chat, from the URL. */
  readonly chat = input<string>();
  /** A question to start with, from the URL. */
  readonly ask = input<string>();

  private readonly info = inject(SiteInfo);
  private readonly buyers = inject(BuyerStore);
  private readonly router = inject(Router);

  protected readonly state = signal<'LOADING' | 'OPEN' | 'BUYERS_ONLY' | 'CLOSED' | 'FAILED'>(
    'LOADING',
  );

  /** Where signing in leads, with the question. */
  protected readonly buyerChat = computed(() => {
    const ask = this.ask();
    return ask ? `/buyer/chat?ask=${encodeURIComponent(ask)}` : '/buyer/chat';
  });

  constructor() {
    pageMeta(
      'Find products by chat',
      'Describe what your business needs in your own words. An AI finds it with checked wholesale suppliers.',
    );
    // Only in the browser: the page is built without a server to ask.
    afterNextRender(() => void this.start());
  }

  private async start(): Promise<void> {
    await this.info.load();
    const site = this.info.site();
    if (!site?.chatOpen) {
      this.state.set(site ? 'CLOSED' : 'FAILED');
      return;
    }
    if (await this.buyers.refresh()) {
      const queryParams = { chat: this.chat(), ask: this.ask() };
      await this.router.navigate(['/buyer/chat'], { queryParams, replaceUrl: true });
      return;
    }
    this.state.set(site.chatForVisitors ? 'OPEN' : 'BUYERS_ONLY');
  }
}
