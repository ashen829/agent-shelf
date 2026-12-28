import { Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import {
  AgentAccessApi,
  InsightsApi,
  ProductsApi,
  QuotesApi,
  RulesApi,
} from '../../api/generated/services';
import { QuoteResponse, SearchTermsResponse } from '../../api/generated/models';
import { AuthStore } from '../../core/auth/auth-store';
import { EmptyState } from '../../shared/empty-state/empty-state';
import { formatPrice } from '../../shared/money';
import { PageHeader } from '../../shared/page-header/page-header';
import { Panel } from '../../shared/panel/panel';
import { Stat } from '../../shared/stat/stat';
import { StatusChip } from '../../shared/status-chip/status-chip';
import { relativeTime } from '../../shared/time';
import { percentText, searchDetails } from '../insights/insights-page/insights-page';

/** A search in one line, such as "pipe · In Fittings"; "Any product" when it had no words. */
export function searchText(terms: SearchTermsResponse): string {
  return [terms.query || 'Any product', searchDetails(terms)].filter(Boolean).join(' · ');
}

/** What the dashboard knows about the supplier's setup. `null`: not known (yet). */
export interface SetupState {
  products: number | null;
  rulesSaved: boolean | null;
  activeKeys: boolean | null;
}

export interface SetupStep {
  title: string;
  detail: string;
  done: boolean;
  link: { path: string; label: string };
}

/**
 * The steps that get a supplier from sign-up to its first quote, each marked done from real data.
 * Empty when every step is done, or when nothing could be read (so a failed request never shows a
 * finished supplier a to-do list).
 */
export function setupSteps(state: SetupState): SetupStep[] {
  if (state.products === null || state.rulesSaved === null || state.activeKeys === null) {
    return [];
  }
  const steps: SetupStep[] = [
    {
      title: 'Import your price list',
      detail: 'Upload a CSV or Excel file, match its columns and fix any rows with errors.',
      done: state.products > 0,
      link: { path: '/catalog/import', label: 'Import price list' },
    },
    {
      title: 'Set your order rules',
      detail: 'Minimum order value, maximum discount and the areas you deliver to.',
      done: state.rulesSaved,
      link: { path: '/rules', label: 'Set rules' },
    },
    {
      title: 'Connect a buying agent',
      detail: 'Create a key so a buyer’s AI agent can search your catalog and ask for quotes.',
      done: state.activeKeys,
      link: { path: '/agent-access', label: 'Create a key' },
    },
  ];
  return steps.every((s) => s.done) ? [] : steps;
}

/**
 * The supplier's start page. First what needs an answer (quotes waiting), then the state of the
 * catalog and agent activity, and the setup steps until they are all done.
 */
@Component({
  selector: 'app-dashboard',
  imports: [EmptyState, MatButtonModule, PageHeader, Panel, RouterLink, Stat, StatusChip],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  protected readonly searchText = searchText;
  private readonly insightsApi = inject(InsightsApi);
  private readonly quotesApi = inject(QuotesApi);
  private readonly productsApi = inject(ProductsApi);
  private readonly rulesApi = inject(RulesApi);
  private readonly keysApi = inject(AgentAccessApi);

  protected readonly account = inject(AuthStore).account;
  protected readonly percent = percentText;
  protected readonly when = relativeTime;
  protected readonly price = formatPrice;

  protected readonly waiting = resource({
    loader: () => this.quotesApi.listQuotes({ status: 'PENDING', page: 0, size: 5 }),
  });
  protected readonly activity = resource({
    loader: () => this.insightsApi.getInsights({ days: 7 }),
  });
  private readonly products = resource({
    loader: () => this.productsApi.listProducts({ status: 'ACTIVE', page: 0, size: 1 }),
  });
  private readonly rules = resource({ loader: () => this.rulesApi.getRuleSettings() });
  private readonly keys = resource({
    loader: () => this.keysApi.listAgentKeys({ page: 0, size: 50 }),
  });

  protected readonly currencyName = computed(() => {
    const code = this.account()?.supplier.currency;
    return code ? (new Intl.DisplayNames(['en'], { type: 'currency' }).of(code) ?? code) : '';
  });

  private readonly productCount = computed(() =>
    this.products.hasValue() ? this.products.value().totalItems : null,
  );

  protected readonly steps = computed(() =>
    setupSteps({
      products: this.productCount(),
      rulesSaved: this.rules.hasValue() ? this.rules.value().version != null : null,
      activeKeys: this.keys.hasValue()
        ? this.keys.value().items.some((k) => k.status === 'ACTIVE')
        : null,
    }),
  );

  /** "2 products, to Colombo": what a waiting quote is about, in one line. */
  protected summary(q: QuoteResponse): string {
    const products = q.itemCount === 1 ? '1 product' : `${q.itemCount} products`;
    return q.deliveryArea ? `${products}, to ${q.deliveryArea}` : products;
  }

  protected readonly stepsDone = computed(() => this.steps().filter((s) => s.done).length);
}
