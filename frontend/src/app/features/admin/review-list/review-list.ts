import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { ListingReviewsApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { EmptyState } from '../../../shared/empty-state/empty-state';
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { StatusChip } from '../../../shared/status-chip/status-chip';
import { relativeTime } from '../../../shared/time';
import { countryName } from '../../../shared/countries';
import { LISTING_STATUS } from '../admin-labels';

type Filter = 'WAITING' | 'LISTED' | 'UNLISTED' | 'SUSPENDED' | 'ALL';

const PAGE_SIZE = 25;

/** Suppliers who want to be public: the ones waiting for a check first. */
@Component({
  selector: 'app-review-list',
  imports: [
    EmptyState,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    PageHeader,
    Panel,
    RouterLink,
    StatusChip,
  ],
  templateUrl: './review-list.html',
  styleUrl: './review-list.scss',
})
export class ReviewList {
  private readonly api = inject(ListingReviewsApi);

  protected readonly pageSize = PAGE_SIZE;
  protected readonly status = LISTING_STATUS;
  protected readonly countryName = countryName;
  protected readonly relativeTime = relativeTime;
  protected readonly filters: { value: Filter; label: string }[] = [
    { value: 'WAITING', label: 'Waiting' },
    { value: 'LISTED', label: 'Public' },
    { value: 'UNLISTED', label: 'Taken down' },
    { value: 'SUSPENDED', label: 'Suspended' },
    { value: 'ALL', label: 'All' },
  ];

  protected readonly query = signal<{ filter: Filter; name: string; page: number }>({
    filter: 'WAITING',
    name: '',
    page: 0,
  });
  protected readonly listings = resource({
    params: () => this.query(),
    loader: ({ params }) =>
      this.api.listListingReviews({
        filter: params.filter,
        name: params.name || undefined,
        page: params.page,
        size: PAGE_SIZE,
      }),
  });
  protected readonly error = computed(() => {
    const error = this.listings.error();
    return error ? toProblem(error).detail : null;
  });

  protected show(filter: Filter): void {
    this.query.update((q) => ({ ...q, filter, page: 0 }));
  }

  protected search(name: string): void {
    this.query.update((q) => ({ ...q, name: name.trim(), page: 0 }));
  }

  protected changePage(page: number): void {
    this.query.update((q) => ({ ...q, page }));
  }
}
