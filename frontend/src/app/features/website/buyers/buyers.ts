import { Clipboard } from '@angular/cdk/clipboard';
import { afterNextRender, Component, computed, DOCUMENT, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { SiteInfo } from '../../../core/site/site-info';
import { pageMeta } from '../../../core/site/page-meta';

@Component({
  selector: 'app-buyers',
  imports: [MatButtonModule, RouterLink],
  templateUrl: './buyers.html',
  styleUrl: './buyers.scss',
})
export class Buyers {
  private readonly clipboard = inject(Clipboard);
  protected readonly site = inject(SiteInfo).site;
  private readonly document = inject(DOCUMENT);

  /** Known only in the browser: the same pages are built for every address. */
  protected readonly address = signal('');
  protected readonly command = computed(() => this.address() || 'https://…/mcp');
  protected readonly copied = signal(false);

  constructor() {
    pageMeta(
      'Connect Claude or ChatGPT to AgentShelf',
      'Step by step: connect your AI assistant, search checked suppliers, and ask several of them for a quote at once. Free for buyers.',
    );
    afterNextRender(() => this.address.set(this.document.location.origin + '/mcp'));
  }

  protected copy(): void {
    this.copied.set(this.clipboard.copy(this.address()));
  }
}
