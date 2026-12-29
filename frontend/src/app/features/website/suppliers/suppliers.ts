import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { pageMeta } from '../../../core/site/page-meta';

@Component({
  selector: 'app-suppliers',
  imports: [MatButtonModule, RouterLink],
  templateUrl: './suppliers.html',
  styles: `
    [aria-labelledby='questions'] h3 {
      margin-top: var(--app-space-5);
    }
  `,
})
export class Suppliers {
  constructor() {
    pageMeta(
      'AgentShelf for suppliers',
      'Import your price list, set prices and rules, and get complete quote requests from buyers who use AI assistants. You approve every quote.',
    );
  }
}
