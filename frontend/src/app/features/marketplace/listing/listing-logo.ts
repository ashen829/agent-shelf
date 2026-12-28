import { Component, computed, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { LogoResponse } from '../../../api/generated/models';
import { ListingApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';

/** How often to look again while a new logo is being processed. */
export const LOGO_POLL_MS = 2000;

const MAX_BYTES = 10 * 1024 * 1024;

/** The company's logo: add, replace or remove. The old one stays until the new one is ready. */
@Component({
  selector: 'app-listing-logo',
  imports: [MatButtonModule],
  template: `
    <div class="frame">
      @if (current().url; as url) {
        <img [src]="url" alt="Your logo" />
      } @else {
        <span>No logo</span>
      }
    </div>
    <div class="side">
      <p class="hint">
        A square JPEG, PNG or WebP image works best. At most 10 MB. A new logo is public as soon as
        it is ready.
      </p>
      <div class="actions">
        <button
          mat-stroked-button
          type="button"
          [disabled]="locked() || busy() || current().processing"
          (click)="picker.click()"
        >
          {{ current().url ? 'Replace logo' : 'Add logo' }}
        </button>
        @if (current().url) {
          <button mat-button type="button" [disabled]="locked() || busy()" (click)="remove()">
            Remove logo
          </button>
        }
      </div>
      <input
        #picker
        type="file"
        accept="image/jpeg,image/png,image/webp"
        hidden
        aria-label="Logo file"
        (change)="onPick($event)"
      />
      <p class="state" role="status">
        @if (busy() || current().processing) {
          Preparing your logo…
        }
      </p>
      @if (error() ?? current().rejectionReason; as message) {
        <p class="problem" role="alert">{{ message }}</p>
      }
    </div>
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      gap: var(--app-space-4);
      margin-bottom: var(--app-space-4);
    }
    .frame {
      display: grid;
      place-items: center;
      flex: none;
      width: 96px;
      height: 96px;
      border: 1px solid var(--app-line);
      border-radius: var(--app-radius);
      color: var(--app-ink-muted);
      font-size: var(--app-text-sm);
    }
    img {
      max-width: 88px;
      max-height: 88px;
      object-fit: contain;
    }
    .side {
      flex: 1 1 240px;
      min-width: 0;
    }
    p {
      margin: 0;
    }
    .hint {
      color: var(--app-ink-muted);
      font-size: var(--app-text-sm);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--app-space-2);
      margin-top: var(--app-space-2);
    }
    .problem {
      color: var(--mat-sys-error);
      overflow-wrap: anywhere;
    }
  `,
})
export class ListingLogo {
  /** As loaded with the listing. */
  readonly logo = input.required<LogoResponse>();
  /** Nothing can change now: the listing is in review or suspended. */
  readonly locked = input(false);

  private readonly api = inject(ListingApi);
  private readonly newer = signal<LogoResponse | null>(null);
  protected readonly current = computed(() => this.newer() ?? this.logo());
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
    effect(() => {
      clearTimeout(this.timer);
      if (this.current().processing) {
        this.timer = setTimeout(() => void this.refresh(), LOGO_POLL_MS);
      }
    });
  }

  protected onPick(event: Event): void {
    const picker = event.target as HTMLInputElement;
    const file = picker.files?.[0];
    picker.value = '';
    if (!file) {
      return;
    }
    if (file.size > MAX_BYTES) {
      this.error.set('This file is larger than 10 MB.');
      return;
    }
    void this.run(async () => this.newer.set(await this.api.uploadLogo({ body: { file } })));
  }

  protected remove(): void {
    void this.run(async () => {
      await this.api.deleteLogo();
      this.newer.set({ url: null, processing: false, rejectionReason: null });
    });
  }

  private async refresh(): Promise<void> {
    try {
      this.newer.set((await this.api.getListing()).logo);
    } catch {
      // Look again: a new object starts the next wait.
      this.newer.set({ ...this.current() });
    }
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.busy.set(false);
    }
  }
}
