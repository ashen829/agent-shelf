import { Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { Brand } from '../brand/brand';

export interface TopBarPage {
  path: string;
  label: string;
}

/** The bar of the small areas (staff, buyers): which area this is, its pages, who is signed in. */
@Component({
  selector: 'app-top-bar',
  imports: [Brand, MatButtonModule, RouterLink, RouterLinkActive],
  templateUrl: './top-bar.html',
  styleUrl: './top-bar.scss',
})
export class TopBar {
  readonly area = input.required<string>();
  readonly pages = input.required<readonly TopBarPage[]>();
  readonly email = input<string>();
  readonly logout = output<void>();
}
