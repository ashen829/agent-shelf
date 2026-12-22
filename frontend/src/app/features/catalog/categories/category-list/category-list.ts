import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { CategoriesApi } from '../../../../api/generated/services';
import { toProblem } from '../../../../core/errors/problem';
import { PageHeader } from '../../../../shared/page-header/page-header';
import { Panel } from '../../../../shared/panel/panel';

const PAGE_SIZE = 50;

/** The supplier's categories: each one groups products and says which fields they have. */
@Component({
  selector: 'app-category-list',
  imports: [
    PageHeader,
    Panel,
    MatButtonModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatTableModule,
    RouterLink,
  ],
  templateUrl: './category-list.html',
  styleUrl: './category-list.scss',
})
export class CategoryList {
  private readonly api = inject(CategoriesApi);

  protected readonly pageSize = PAGE_SIZE;
  protected readonly pageIndex = signal(0);
  protected readonly columns = ['name', 'fields', 'products', 'actions'];

  protected readonly categories = resource({
    params: () => ({ page: this.pageIndex(), size: PAGE_SIZE }),
    loader: ({ params }) => this.api.listCategories(params),
  });

  protected readonly errorMessage = computed(() => {
    const error = this.categories.error();
    return error ? toProblem(error).detail : null;
  });

  protected changePage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
  }
}
