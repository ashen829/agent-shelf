import { NgTemplateOutlet } from '@angular/common';
import { Component, inject, resource, signal } from '@angular/core';
import { MatButtonToggleChange, MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { SearchTermsResponse } from '../../../api/generated/models';
import { InsightsApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';

export const PERIODS: readonly number[] = [7, 30, 90];

/** "–" when no quote has ended yet, so there is nothing to divide. */
export function percentText(value: number | null | undefined): string {
  return value === null || value === undefined ? '–' : `${value}%`;
}

/** What a search was narrowed to, such as "In Vehicles · fuel: Diesel · near a place". */
export function searchDetails(terms: SearchTermsResponse): string {
  return [
    ...(terms.category ? [`In ${terms.category}`] : []),
    ...terms.filters.map((f) => `${f.key}: ${f.value}`),
    ...(terms.nearPlace ? ['near a place'] : []),
  ].join(' · ');
}

/**
 * What AI buying agents searched for and did in the last 7, 30 or 90 days, and how many quotes
 * were approved. Numbers and tables only. Search text comes from agents and is shown as plain text.
 */
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';

/** The API's agent ID for all marketplace buyers together. */
const MARKETPLACE = '00000000-0000-0000-0000-000000000000';

@Component({
  selector: 'app-insights-page',
  imports: [NgTemplateOutlet, PageHeader, Panel, MatButtonToggleModule, MatProgressBarModule],
  templateUrl: './insights-page.html',
  styleUrl: './insights-page.scss',
})
export class InsightsPage {
  private readonly api = inject(InsightsApi);
  private readonly dateFormat = new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  protected readonly periods = PERIODS;
  protected readonly days = signal(30);
  protected readonly percent = percentText;
  protected readonly details = searchDetails;

  protected readonly report = resource({
    params: () => ({ days: this.days() }),
    loader: ({ params }) => this.api.getInsights(params),
  });

  protected choose(event: MatButtonToggleChange): void {
    this.days.set(event.value as number);
  }

  protected formatDate(iso: string): string {
    return this.dateFormat.format(new Date(iso));
  }

  protected marketplaceUsed(agents: { agentId: string }[]): boolean {
    return agents.some((a) => a.agentId === MARKETPLACE);
  }

  protected errorMessage(): string {
    return toProblem(this.report.error()).detail;
  }
}
