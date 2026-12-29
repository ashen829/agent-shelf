import { Component, inject, input, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { ConnectionRequestResponse } from '../../../api/generated/models';
import { ConnectionsApi } from '../../../api/generated/services';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { toProblem } from '../../../core/errors/problem';
import { Brand } from '../../../shared/brand/brand';
import { LeaveApp } from '../../../shared/leave-app';
import { scopeLabel } from '../scopes';

const NOT_VALID =
  'The assistant’s request can’t be used. Go back to it and connect again. If this keeps happening, it may not be supported yet.';

/**
 * Asks the buyer whether an assistant may use their account (ADR 0028). Nothing is remembered: the
 * question comes each time an assistant connects.
 */
@Component({
  selector: 'app-buyer-connect',
  imports: [Brand, MatButtonModule, MatProgressBarModule, RouterLink],
  templateUrl: './buyer-connect.html',
  styleUrls: ['../../auth/auth-page.scss', './buyer-connect.scss'],
})
export class BuyerConnect implements OnInit {
  /** Bound from the `?state=` query parameter. Missing when the request was refused. */
  readonly state = input<string>();

  private readonly api = inject(ConnectionsApi);
  private readonly store = inject(BuyerStore);
  private readonly leave = inject(LeaveApp);

  protected readonly buyer = this.store.buyer;
  protected readonly label = scopeLabel;
  protected readonly request = signal<ConnectionRequestResponse | null>(null);
  protected readonly deciding = signal(false);
  protected readonly error = signal<string | null>(null);

  async ngOnInit(): Promise<void> {
    const state = this.state();
    if (!state) {
      this.error.set(NOT_VALID);
      return;
    }
    try {
      const request = await this.api.getConnectionRequest({ state });
      await this.store.refresh();
      this.request.set(request);
    } catch (e) {
      this.error.set(toProblem(e).detail);
    }
  }

  protected async decide(allow: boolean): Promise<void> {
    const state = this.state();
    if (!state || this.deciding()) {
      return;
    }
    this.deciding.set(true);
    try {
      const { redirectTo } = await this.api.decideConnectionRequest({ state, body: { allow } });
      this.leave.to(redirectTo);
    } catch (e) {
      this.request.set(null);
      this.error.set(toProblem(e).detail);
    }
  }
}
