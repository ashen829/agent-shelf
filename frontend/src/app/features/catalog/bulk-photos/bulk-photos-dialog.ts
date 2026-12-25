import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { PhotosApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { formatBytes } from '../../../shared/bytes';
import { ACCEPTED } from '../product-photos/product-photos';

export interface BulkPhotosData {
  maxFileBytes: number;
}

/** The longest wait for the upload limit; the server's Retry-After is never more than a minute. */
export const MAX_WAIT_S = 60;

type State = 'waiting' | 'uploading' | 'added' | 'failed';

interface Row {
  id: number;
  file: File;
  state: State;
  /** The SKU the file went to, or why it didn't. */
  note: string;
}

/**
 * Adds many photos at once, each to the product its file is named after (ADR 0021). Files go up
 * one at a time; when the upload limit is reached the dialog waits and carries on. Closes with
 * `true` if any photo was added.
 */
@Component({
  selector: 'app-bulk-photos-dialog',
  imports: [MatButtonModule, MatDialogModule, MatProgressBarModule],
  templateUrl: './bulk-photos-dialog.html',
  styleUrl: './bulk-photos-dialog.scss',
})
export class BulkPhotosDialog {
  private readonly api = inject(PhotosApi);
  private readonly ref = inject<MatDialogRef<BulkPhotosDialog, boolean>>(MatDialogRef);
  private readonly data = inject<BulkPhotosData>(MAT_DIALOG_DATA);

  protected readonly accepted = ACCEPTED;
  protected readonly rows = signal<readonly Row[]>([]);
  protected readonly running = signal(false);
  protected readonly dragging = signal(false);
  /** Seconds left while waiting for the upload limit, or 0. */
  protected readonly waitingFor = signal(0);
  protected readonly maxSize = formatBytes(this.data.maxFileBytes);

  protected readonly added = computed(() => this.count('added'));
  protected readonly failed = computed(() => this.count('failed'));
  protected readonly left = computed(() => this.count('waiting') + this.count('uploading'));
  protected readonly done = computed(() => this.rows().length - this.left());

  private nextId = 0;
  private cancelled = false;
  private destroyed = false;
  private tick: ReturnType<typeof setInterval> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      clearInterval(this.tick);
    });
    this.ref.disableClose = true;
  }

  protected onPick(event: Event): void {
    const input = event.target as HTMLInputElement;
    this.add([...(input.files ?? [])]);
    input.value = '';
  }

  protected onDragOver(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(true);
  }

  protected onDrop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    this.add([...(event.dataTransfer?.files ?? [])]);
  }

  /** Stops after the file being sent now; files not sent yet are left out. */
  protected stop(): void {
    this.cancelled = true;
  }

  protected close(): void {
    this.cancelled = true;
    this.ref.close(this.added() > 0);
  }

  private add(files: File[]): void {
    if (files.length === 0) {
      return;
    }
    const rows = files.map((file) => {
      const tooBig = file.size > this.data.maxFileBytes;
      return {
        id: this.nextId++,
        file,
        state: (tooBig ? 'failed' : 'waiting') as State,
        note: tooBig ? `Larger than ${this.maxSize}.` : 'Waiting',
      };
    });
    this.rows.update((list) => [...list, ...rows]);
    if (!this.running()) {
      void this.run();
    }
  }

  private async run(): Promise<void> {
    this.running.set(true);
    this.cancelled = false;
    let row = this.next();
    while (row && !this.cancelled && !this.destroyed) {
      this.set(row.id, 'uploading', 'Uploading…');
      try {
        const result = await this.api.uploadPhotoBySku({ body: { file: row.file } });
        this.set(row.id, 'added', `Added to ${result.sku}`);
      } catch (e) {
        const wait = retryAfter(e);
        if (wait !== null) {
          this.set(row.id, 'waiting', 'Waiting');
          await this.pause(wait);
          row = this.next();
          continue;
        }
        this.set(row.id, 'failed', toProblem(e).detail);
      }
      row = this.next();
    }
    if (this.cancelled) {
      this.rows.update((list) =>
        list.map((r) => (r.state === 'waiting' ? { ...r, state: 'failed', note: 'Not sent' } : r)),
      );
    }
    this.running.set(false);
  }

  /** Waits out the upload limit, counting down on screen. Stopping ends the wait. */
  private pause(seconds: number): Promise<void> {
    this.waitingFor.set(seconds);
    return new Promise((resolve) => {
      this.tick = setInterval(() => {
        const left = this.waitingFor() - 1;
        this.waitingFor.set(Math.max(0, left));
        if (left <= 0 || this.cancelled || this.destroyed) {
          clearInterval(this.tick);
          this.waitingFor.set(0);
          resolve();
        }
      }, 1000);
    });
  }

  private next(): Row | undefined {
    return this.rows().find((r) => r.state === 'waiting');
  }

  private set(id: number, state: State, note: string): void {
    this.rows.update((list) => list.map((r) => (r.id === id ? { ...r, state, note } : r)));
  }

  private count(state: State): number {
    return this.rows().filter((r) => r.state === state).length;
  }
}

/** Seconds to wait when the server says the upload limit is reached; null for other errors. */
function retryAfter(error: unknown): number | null {
  if (!(error instanceof HttpErrorResponse) || error.status !== 429) {
    return null;
  }
  const seconds = Number(error.headers.get('Retry-After'));
  return Math.min(MAX_WAIT_S, Math.max(1, Number.isFinite(seconds) ? seconds : MAX_WAIT_S));
}
