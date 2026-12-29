import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  output,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { DOCUMENT } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { toProblem } from '../../core/errors/problem';
import { relativeTime } from '../time';

export interface ConversationMessage {
  id: string;
  author: 'BUYER' | 'SUPPLIER';
  text: string;
  createdAt: string;
}

/** Where the messages come from and go to: the buyer's or the supplier's API. */
export interface ConversationSource {
  me: ConversationMessage['author'];
  /** Newest first, as the API gives them. */
  list(quoteId: string): Promise<{ items: ConversationMessage[] }>;
  write(quoteId: string, text: string): Promise<ConversationMessage>;
  markSeen(quoteId: string): Promise<unknown>;
}

export const MAX_MESSAGE_LENGTH = 1000;

/**
 * What a buyer and a supplier write to each other on a quote (ADR 0038). Text is shown as text only:
 * no links, no formatting. Checks again when the reader comes back to the page.
 */
@Component({
  selector: 'app-conversation',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, MatProgressBarModule],
  host: { '(document:visibilitychange)': 'refresh()' },
  templateUrl: './conversation.html',
  styleUrl: './conversation.scss',
})
export class Conversation {
  readonly quoteId = input.required<string>();
  readonly source = input.required<ConversationSource>();
  /** What to call the other side. */
  readonly other = input.required<string>();
  /** Whether anyone can still write. */
  readonly open = input.required<boolean>();
  /** The messages were shown, so nothing is unread any more. */
  readonly seen = output();

  private readonly document = inject(DOCUMENT);

  protected readonly messages = resource({
    params: () => ({ id: this.quoteId(), source: this.source() }),
    loader: async ({ params }) => (await params.source.list(params.id)).items,
  });
  /** Oldest first, to read from top to bottom. */
  protected readonly shown = computed(() =>
    this.messages.hasValue() ? [...this.messages.value()].reverse() : [],
  );
  protected readonly loadError = computed(() => {
    const error = this.messages.error();
    return error ? toProblem(error).detail : null;
  });

  protected readonly text = linkedSignal<string, string>({
    source: this.quoteId,
    computation: () => '',
  });
  protected readonly sending = signal(false);
  protected readonly sendError = linkedSignal<string, string | null>({
    source: this.quoteId,
    computation: () => null,
  });
  protected readonly tooLong = computed(() => this.text().length > MAX_MESSAGE_LENGTH);
  protected readonly maxLength = MAX_MESSAGE_LENGTH;
  protected readonly time = relativeTime;

  constructor() {
    effect(() => {
      if (this.messages.hasValue()) {
        untracked(() => void this.markSeen());
      }
    });
  }

  protected refresh(): void {
    if (this.document.visibilityState === 'visible' && !this.messages.isLoading()) {
      this.messages.reload();
    }
  }

  protected async send(): Promise<void> {
    const text = this.text().trim();
    if (!text || this.tooLong() || this.sending()) {
      return;
    }
    const id = this.quoteId();
    this.sending.set(true);
    this.sendError.set(null);
    try {
      const sent = await this.source().write(id, text);
      if (this.quoteId() === id) {
        this.messages.update((all) => [sent, ...(all ?? [])]);
        this.text.set('');
      }
    } catch (e) {
      if (this.quoteId() === id) {
        this.sendError.set(toProblem(e).detail);
      }
    } finally {
      this.sending.set(false);
    }
  }

  private async markSeen(): Promise<void> {
    try {
      await this.source().markSeen(this.quoteId());
      this.seen.emit();
    } catch {
      // They stay unread: the next visit tries again.
    }
  }
}
