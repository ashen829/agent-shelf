import { Component, inject, signal } from '@angular/core';
import { FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatSnackBar } from '@angular/material/snack-bar';
import { BuyerStore } from '../../../core/buyer/buyer-store';
import { toProblem } from '../../../core/errors/problem';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { BuyerConnections } from '../buyer-connections/buyer-connections';
import { BuyerFields } from '../buyer-fields';
import { profileControls, showFieldErrors } from '../buyer-form';

/** Who the buyer is, as suppliers see it on a quote. The guard has loaded the account already. */
@Component({
  selector: 'app-buyer-account',
  imports: [BuyerConnections, BuyerFields, MatButtonModule, PageHeader, Panel, ReactiveFormsModule],
  templateUrl: './buyer-account.html',
  styleUrl: './buyer-account.scss',
})
export class BuyerAccount {
  private readonly store = inject(BuyerStore);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly buyer = this.store.buyer;
  protected readonly form = new FormGroup(profileControls());
  protected readonly saving = signal(false);
  protected readonly stale = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.fill();
  }

  protected async save(): Promise<void> {
    const buyer = this.buyer();
    if (!buyer || this.form.invalid || this.saving()) {
      this.form.markAllAsTouched();
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    try {
      await this.store.update({ ...this.form.getRawValue(), version: buyer.version });
      this.fill();
      this.snackBar.open('Saved your details.', undefined, { duration: 4000 });
    } catch (e) {
      const problem = toProblem(e);
      if (problem.status === 409) {
        this.stale.set(true);
      } else {
        this.error.set(showFieldErrors(this.form, problem));
      }
    } finally {
      this.saving.set(false);
    }
  }

  protected async reload(): Promise<void> {
    if (await this.store.refresh()) {
      this.stale.set(false);
      this.fill();
    }
  }

  private fill(): void {
    const buyer = this.buyer();
    if (buyer) {
      const { companyName, contactName, country } = buyer;
      this.form.reset({ companyName, contactName, country });
    }
  }
}
