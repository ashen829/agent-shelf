import { Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { ShopApi } from '../../../api/generated/services';
import { SiteInfo } from '../../../core/site/site-info';
import { placeName } from '../../../shared/place';
import { ProductGrid } from '../../../shared/product-grid/product-grid';
import { ProductPhoto } from '../../../shared/product-photo/product-photo';
import { SupplierLogo } from '../../../shared/supplier-logo/supplier-logo';
import { pageMeta } from '../../../core/site/page-meta';
import { Pitch } from './pitch';

/**
 * The first page of the shop (ADR 0035). It is built ahead as HTML without knowing the server, so
 * the shop is assumed to be open until the server says otherwise.
 */
@Component({
  selector: 'app-home',
  imports: [MatButtonModule, Pitch, ProductGrid, ProductPhoto, RouterLink, SupplierLogo],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class Home {
  private readonly api = inject(ShopApi);
  private readonly info = inject(SiteInfo);
  protected readonly site = this.info.site;
  protected readonly closed = computed(() => this.site()?.shopOpen === false);
  protected readonly shop = resource({
    params: () => (this.site()?.shopOpen ? {} : undefined),
    loader: () => this.api.getShopHome(),
  });
  protected readonly failed = computed(() => !!this.shop.error() || this.info.failed());
  protected readonly placeName = placeName;

  constructor() {
    pageMeta(
      'AgentShelf: wholesale products from checked suppliers',
      'Compare products and quantity prices of suppliers our staff checked, and ask several of them for a quote at once. No payment on the site.',
    );
  }

  protected retry(): void {
    if (this.shop.error()) {
      this.shop.reload();
    } else {
      location.reload();
    }
  }
}
