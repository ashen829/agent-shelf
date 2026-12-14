import { Location } from '@angular/common';
import { Component, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { AuthStore } from '../../../core/auth/auth-store';
import { toProblem } from '../../../core/errors/problem';

export const MISSING_LINK = 'This link is incomplete. Open the link from the email again.';

/**
 * Opened from the sign-up email: finishes the sign-up with the link's token and opens the app. The
 * token is removed from the address bar first, so it doesn't stay in the browser history.
 */
@Component({
  selector: 'app-verify-email',
  imports: [MatButtonModule, MatCardModule, MatProgressBarModule, RouterLink],
  templateUrl: './verify-email.html',
  styleUrl: '../auth-page.scss',
})
export class VerifyEmail implements OnInit {
  /** Bound from the `?token=` query parameter. */
  readonly token = input<string>();

  private readonly store = inject(AuthStore);
  private readonly router = inject(Router);
  private readonly location = inject(Location);

  protected readonly error = signal<string | null>(null);

  async ngOnInit(): Promise<void> {
    const token = this.token()?.trim() ?? '';
    this.location.replaceState('/verify-email');
    if (!token) {
      this.error.set(MISSING_LINK);
      return;
    }
    try {
      await this.store.verifyEmail(token);
      await this.router.navigateByUrl('/');
    } catch (e) {
      this.error.set(toProblem(e).detail);
    }
  }
}
