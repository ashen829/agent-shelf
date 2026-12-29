import { Component } from '@angular/core';
import { pageMeta } from '../../../core/site/page-meta';

@Component({ selector: 'app-results', templateUrl: './results.html' })
export class Results {
  constructor() {
    pageMeta(
      'How AgentShelf orders results and checks suppliers',
      'The same rules for every supplier, no paid places, and a check by a person before a company is listed.',
    );
  }
}
