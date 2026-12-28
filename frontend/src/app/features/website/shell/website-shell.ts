import { afterNextRender, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { SiteInfo } from '../../../core/site/site-info';
import { Brand } from '../../../shared/brand/brand';

/** The public website's header and footer (ADR 0031). */
@Component({
  selector: 'app-website-shell',
  imports: [Brand, MatButtonModule, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './website-shell.html',
  styleUrl: './website-shell.scss',
})
export class WebsiteShell {
  private readonly info = inject(SiteInfo);
  protected readonly site = this.info.site;
  protected readonly pages = [
    { path: '/for-suppliers', label: 'For suppliers' },
    { path: '/for-buyers', label: 'For buyers' },
    { path: '/how-results-work', label: 'How results work' },
  ];

  constructor() {
    // Only in the browser: the pages are built without a server to ask.
    afterNextRender(() => void this.info.load());
  }
}
