import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { pageMeta } from '../../../core/site/page-meta';
import { QuoteExample } from './quote-example';

/** The first page while the shop is off: why suppliers should join. */
@Component({
  selector: 'app-pitch',
  imports: [MatButtonModule, QuoteExample, RouterLink],
  templateUrl: './pitch.html',
  styleUrl: './pitch.scss',
})
export class Pitch {
  constructor() {
    pageMeta(
      'AgentShelf: sell to buyers who use AI assistants',
      'Wholesalers bring a price list. AI assistants such as Claude and ChatGPT search it and ask for quotes. The supplier approves every one.',
    );
  }
}
