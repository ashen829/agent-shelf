import { Component, inject } from '@angular/core';
import { Router, RouterOutlet } from '@angular/router';
import { AdminStore } from '../../../core/admin/admin-store';
import { TopBar } from '../../../shared/top-bar/top-bar';

/** The staff console: three pages, and who is signed in. */
@Component({
  selector: 'app-admin-shell',
  imports: [RouterOutlet, TopBar],
  template: `
    <app-top-bar area="Staff" [pages]="pages" [email]="admin()?.email" (logout)="logout()" />
    <main class="app-area-page"><router-outlet /></main>
  `,
})
export class AdminShell {
  private readonly store = inject(AdminStore);
  private readonly router = inject(Router);

  protected readonly admin = this.store.admin;
  protected readonly pages = [
    { path: '/admin/listings', label: 'Listings' },
    { path: '/admin/team', label: 'Admins' },
    { path: '/admin/log', label: 'Log' },
  ];

  protected async logout(): Promise<void> {
    try {
      await this.store.logout();
    } finally {
      await this.router.navigateByUrl('/admin/login');
    }
  }
}
