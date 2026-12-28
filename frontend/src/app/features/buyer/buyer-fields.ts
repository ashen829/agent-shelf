import { Component, input } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { countryOptions } from '../../shared/countries';

/** Inputs for a buyer's company, name and country. */
@Component({
  selector: 'app-buyer-fields',
  imports: [MatFormFieldModule, MatInputModule, MatSelectModule, ReactiveFormsModule],
  template: `
    <mat-form-field>
      <mat-label>Company name</mat-label>
      <input matInput [formControl]="companyName()" autocomplete="organization" maxlength="100" />
      @if (companyName().invalid) {
        <mat-error>{{ companyName().getError('server') ?? 'Use 2 to 100 characters.' }}</mat-error>
      }
    </mat-form-field>
    <mat-form-field>
      <mat-label>Your name</mat-label>
      <input matInput [formControl]="contactName()" autocomplete="name" maxlength="100" />
      @if (contactName().invalid) {
        <mat-error>{{ contactName().getError('server') ?? 'Use 2 to 100 characters.' }}</mat-error>
      }
    </mat-form-field>
    <mat-form-field>
      <mat-label>Country</mat-label>
      <mat-select [formControl]="country()">
        @for (c of countries; track c.code) {
          <mat-option [value]="c.code">{{ c.name }}</mat-option>
        }
      </mat-select>
      @if (country().invalid) {
        <mat-error>{{ country().getError('server') ?? 'Choose a country.' }}</mat-error>
      }
    </mat-form-field>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: var(--app-space-1);
    }
  `,
})
export class BuyerFields {
  readonly companyName = input.required<FormControl<string>>();
  readonly contactName = input.required<FormControl<string>>();
  readonly country = input.required<FormControl<string>>();

  protected readonly countries = countryOptions();
}
