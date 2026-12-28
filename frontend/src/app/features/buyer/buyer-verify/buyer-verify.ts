import { Location } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { toProblem } from '../../../core/errors/problem';
import { Brand } from '../../../shared/brand/brand';
import { MISSING_LINK } from '../../auth/verify-email/verify-email';

/**
 * Opened from a buyer's sign-up email. The token is in the part of the address after "#", which is
 * never sent to a server, and is taken out of the address bar at once.
 */
@Component({
  selector: 'app-buyer-verify',
  imports: [Brand, MatButtonModule, MatProgressBarModule, RouterLink],
  templateUrl: './buyer-verify.html',
  styleUrl: '../../auth/auth-page.scss',
})
export class BuyerVerify implements OnInit {
  private readonly store = inject(BuyerStore);
  private readonly token = inject(ActivatedRoute).snapshot.fragment?.trim() ?? '';

  protected readonly done = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    inject(Location).replaceState('/buyer/verify-email');
  }

  async ngOnInit(): Promise<void> {
    if (!this.token) {
      this.error.set(MISSING_LINK);
      return;
    }
    try {
      await this.store.verifyEmail(this.token);
      this.done.set(true);
    } catch (e) {
      this.error.set(toProblem(e).detail);
    }
  }
}
