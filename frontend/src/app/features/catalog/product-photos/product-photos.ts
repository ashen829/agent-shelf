import { Component, computed, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { firstValueFrom } from 'rxjs';
import { PhotoResponse, PhotoSettingsResponse } from '../../../api/generated/models';
import { PhotosApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { formatBytes } from '../../../shared/bytes';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';
import { Panel } from '../../../shared/panel/panel';
import { StatusChip } from '../../../shared/status-chip/status-chip';

/** How often to look again while a photo is being processed. */
export const POLL_MS = 2000;

/** The types the server accepts; it checks the bytes itself, this only filters the file picker. */
export const ACCEPTED = 'image/jpeg,image/png,image/webp';

/** A file the supplier picked, while it uploads or after it was refused. */
interface PendingUpload {
  id: number;
  name: string;
  error: string | null;
}

/**
 * A product's photos and video links (ADR 0021): add, see photos processed, describe, reorder and
 * delete. Hidden while photos are switched off.
 */
@Component({
  selector: 'app-product-photos',
  imports: [
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    Panel,
    StatusChip,
  ],
  templateUrl: './product-photos.html',
  styleUrl: './product-photos.scss',
})
export class ProductPhotos {
  readonly productId = input.required<string>();

  private readonly api = inject(PhotosApi);
  private readonly dialog = inject(MatDialog);

  protected readonly accepted = ACCEPTED;
  protected readonly settings = signal<PhotoSettingsResponse | null>(null);
  protected readonly photos = signal<readonly PhotoResponse[]>([]);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly pending = signal<readonly PendingUpload[]>([]);
  protected readonly dragging = signal(false);
  /** Alt text being edited, by photo ID. */
  protected readonly drafts = signal<Record<string, string>>({});
  protected readonly videoUrl = signal('');
  protected readonly videoError = signal<string | null>(null);
  protected readonly addingVideo = signal(false);
  private nextUpload = 0;
  private pollTimer: ReturnType<typeof setTimeout> | undefined;

  protected readonly full = computed(() => {
    const s = this.settings();
    return !!s && this.photos().length + this.uploading() >= s.maxPhotosPerProduct;
  });
  protected readonly usage = computed(() => {
    const s = this.settings();
    return s ? `${formatBytes(s.usedBytes)} of ${formatBytes(s.quotaBytes)} used` : '';
  });
  private readonly uploading = computed(() => this.pending().filter((p) => !p.error).length);

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.pollTimer));
    effect(() => {
      void this.load(this.productId());
    });
  }

  protected alt(photo: PhotoResponse, index: number): string {
    return photo.altText || `${this.label(photo)} ${index + 1}`;
  }

  /** "Photo" or "Video", for labels. */
  protected label(item: PhotoResponse): string {
    return item.kind === 'VIDEO' ? 'Video' : 'Photo';
  }

  protected provider(item: PhotoResponse): string {
    return item.videoProvider === 'VIMEO' ? 'Vimeo' : 'YouTube';
  }

  protected async addVideo(): Promise<void> {
    const url = this.videoUrl().trim();
    if (!url) {
      this.videoError.set('Paste a link to a YouTube or Vimeo video.');
      return;
    }
    this.videoError.set(null);
    this.addingVideo.set(true);
    try {
      const added = await this.api.addVideo({ productId: this.productId(), body: { url } });
      this.photos.update((list) => [...list, added]);
      this.videoUrl.set('');
    } catch (e) {
      this.videoError.set(toProblem(e).detail);
    } finally {
      this.addingVideo.set(false);
    }
  }

  protected onPick(event: Event): void {
    const input = event.target as HTMLInputElement;
    void this.upload([...(input.files ?? [])]);
    input.value = '';
  }

  protected onDragOver(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(true);
  }

  protected onDrop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    void this.upload([...(event.dataTransfer?.files ?? [])]);
  }

  protected dismiss(upload: PendingUpload): void {
    this.pending.update((list) => list.filter((p) => p.id !== upload.id));
  }

  protected draft(photo: PhotoResponse): string {
    return this.drafts()[photo.id] ?? photo.altText ?? '';
  }

  protected setDraft(photo: PhotoResponse, value: string): void {
    this.drafts.update((d) => ({ ...d, [photo.id]: value }));
  }

  protected changed(photo: PhotoResponse): boolean {
    const draft = this.drafts()[photo.id];
    return draft !== undefined && draft.trim() !== (photo.altText ?? '');
  }

  protected async saveAlt(photo: PhotoResponse): Promise<void> {
    this.error.set(null);
    try {
      const saved = await this.api.updatePhoto({
        id: photo.id,
        body: { altText: this.draft(photo).trim() || null, version: photo.version },
      });
      this.replace(saved);
      this.drafts.update((drafts) => {
        const rest = { ...drafts };
        delete rest[photo.id];
        return rest;
      });
    } catch (e) {
      this.showProblem(e);
    }
  }

  protected async move(index: number, by: -1 | 1): Promise<void> {
    const list = [...this.photos()];
    const target = index + by;
    if (target < 0 || target >= list.length) {
      return;
    }
    [list[index], list[target]] = [list[target], list[index]];
    this.error.set(null);
    try {
      const page = await this.api.orderPhotos({
        productId: this.productId(),
        body: { ids: list.map((p) => p.id) },
      });
      this.photos.set(page.items);
    } catch (e) {
      this.showProblem(e);
    }
  }

  protected async remove(photo: PhotoResponse, index: number): Promise<void> {
    const kind = this.label(photo).toLowerCase();
    const data: ConfirmDialogData = {
      title: `Delete this ${kind}?`,
      message: `${this.alt(photo, index)} is removed from the product. Buyers’ agents stop seeing it.`,
      confirm: `Delete ${kind}`,
    };
    const confirmed = await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, { data })
        .afterClosed(),
    );
    if (!confirmed) {
      return;
    }
    this.error.set(null);
    try {
      await this.api.deletePhoto({ id: photo.id });
      this.photos.update((list) => list.filter((p) => p.id !== photo.id));
      await this.refreshSettings();
    } catch (e) {
      this.showProblem(e);
    }
  }

  private async upload(files: File[]): Promise<void> {
    const settings = this.settings();
    if (!settings) {
      return;
    }
    for (const file of files) {
      const id = this.nextUpload++;
      const tooBig = file.size > settings.maxFileBytes;
      const noRoom = this.full();
      const error = tooBig
        ? `${file.name} is larger than ${formatBytes(settings.maxFileBytes)}.`
        : noRoom
          ? `A product can have at most ${settings.maxPhotosPerProduct} photos and videos.`
          : null;
      this.pending.update((list) => [...list, { id, name: file.name, error }]);
      if (error) {
        continue;
      }
      try {
        const added = await this.api.uploadPhoto({
          productId: this.productId(),
          body: { file },
        });
        this.photos.update((list) => [...list, added]);
        this.pending.update((list) => list.filter((p) => p.id !== id));
      } catch (e) {
        const message = toProblem(e).detail;
        this.pending.update((list) =>
          list.map((p) => (p.id === id ? { ...p, error: `${file.name}: ${message}` } : p)),
        );
      }
    }
    await this.refreshSettings();
    this.pollWhileProcessing();
  }

  private async load(productId: string): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    try {
      const settings = await this.api.getPhotoSettings();
      this.settings.set(settings);
      if (settings.enabled) {
        this.photos.set((await this.api.listPhotos({ productId, size: 50 })).items);
        this.pollWhileProcessing();
      }
    } catch (e) {
      this.error.set(toProblem(e).detail);
    } finally {
      this.loading.set(false);
    }
  }

  /** Photos are processed in the background: look again until none is waiting. */
  private pollWhileProcessing(): void {
    clearTimeout(this.pollTimer);
    if (!this.photos().some((p) => p.status === 'UPLOADED')) {
      return;
    }
    this.pollTimer = setTimeout(async () => {
      try {
        const page = await this.api.listPhotos({ productId: this.productId(), size: 50 });
        this.photos.set(page.items);
        if (!page.items.some((p) => p.status === 'UPLOADED')) {
          await this.refreshSettings();
        }
      } catch {
        // A failed look is retried on the next one.
      }
      this.pollWhileProcessing();
    }, POLL_MS);
  }

  private async refreshSettings(): Promise<void> {
    try {
      this.settings.set(await this.api.getPhotoSettings());
    } catch {
      // The usage line is a convenience; the photos themselves are already shown.
    }
  }

  private replace(saved: PhotoResponse): void {
    this.photos.update((list) => list.map((p) => (p.id === saved.id ? saved : p)));
  }

  private showProblem(e: unknown): void {
    const problem = toProblem(e);
    this.error.set(
      problem.status === 409
        ? 'The photos changed since you opened this page. Reload the page and try again.'
        : problem.detail,
    );
  }
}
