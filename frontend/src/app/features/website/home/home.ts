import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { pageMeta } from '../page-meta';
import { QuoteExample } from './quote-example';

@Component({
  selector: 'app-home',
  imports: [MatButtonModule, QuoteExample, RouterLink],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  constructor() {
    pageMeta(
      'AgentShelf: sell to buyers who use AI assistants',
      'Wholesalers bring a price list. AI assistants such as Claude and ChatGPT search it and ask for quotes. The supplier approves every one.',
    );
  }
}
