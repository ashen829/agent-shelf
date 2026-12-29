import { Component, inject } from '@angular/core';
import { SiteInfo } from '../../../core/site/site-info';
import { pageMeta } from '../../../core/site/page-meta';

@Component({ selector: 'app-contact', templateUrl: './contact.html' })
export class Contact {
  private readonly info = inject(SiteInfo);
  protected readonly site = this.info.site;
  protected readonly failed = this.info.failed;

  constructor() {
    pageMeta(
      'Contact AgentShelf',
      'Questions about AgentShelf, your account, your data or a supplier: how to reach us.',
    );
  }
}
