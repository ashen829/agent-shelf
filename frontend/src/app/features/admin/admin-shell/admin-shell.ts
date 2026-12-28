import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AdminStore } from '../../../core/admin/admin-store';
import { Brand } from '../../../shared/brand/brand';

/** The staff console: a bar that says where you are, three pages, and who is signed in. */
@Component({
  selector: 'app-admin-shell',
  imports: [Brand, MatButtonModule, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './admin-shell.html',
  styleUrl: './admin-shell.scss',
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
