import { Component, computed, inject, resource } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { RouterLink } from '@angular/router';
import { InsightsApi } from '../../api/generated/services';
import { percentText } from '../insights/insights-page/insights-page';
import { AuthStore } from '../../core/auth/auth-store';

interface Step {
  title: string;
  detail: string;
  done: boolean;
  milestone?: string;
  /** Where to do this step, once it is available. */
  link?: { path: string; label: string };
}

/** The supplier's start page. Empty for now: it fills up as later milestones land. */
@Component({
  selector: 'app-dashboard',
  imports: [MatCardModule, RouterLink],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  private readonly insights = inject(InsightsApi);
  protected readonly account = inject(AuthStore).account;
  protected readonly percent = percentText;
  protected readonly activity = resource({ loader: () => this.insights.getInsights({ days: 7 }) });
  protected readonly currencyName = computed(() => {
    const code = this.account()?.supplier.currency;
    return code ? (new Intl.DisplayNames(['en'], { type: 'currency' }).of(code) ?? code) : '';
  });

  protected readonly steps: readonly Step[] = [
    { title: 'Create your account', detail: 'Your supplier account is ready.', done: true },
    {
      title: 'Import your price list',
      detail: 'Upload a CSV file, match its columns and fix any rows with errors.',
      done: false,
      link: { path: '/catalog/import', label: 'Import price list' },
    },
    {
      title: 'Review AI suggestions',
      detail: 'Approve clearer names, units and categories for your products.',
      done: false,
      milestone: 'M2',
    },
    {
      title: 'Set your business rules',
      detail: 'Bulk price tiers, minimum order value and delivery areas.',
      done: false,
      milestone: 'M3',
    },
    {
      title: 'Connect AI buying agents',
      detail: 'Give buyers an API key so their agents can search and request quotes.',
      done: false,
      milestone: 'M4',
    },
  ];
}
