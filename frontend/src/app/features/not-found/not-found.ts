import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { Brand } from '../../shared/brand/brand';

@Component({
  selector: 'app-not-found',
  imports: [Brand, MatButtonModule, RouterLink],
  template: `
    <main class="card">
      <div class="card-body">
        <p class="brand"><app-brand /></p>
        <h1>Page not found</h1>
        <p class="sent">The address may be mistyped, or the page has moved.</p>
        <div class="actions"><a mat-flat-button routerLink="/">Go to the home page</a></div>
      </div>
    </main>
  `,
  styleUrl: '../auth/auth-page.scss',
})
export class NotFound {}
