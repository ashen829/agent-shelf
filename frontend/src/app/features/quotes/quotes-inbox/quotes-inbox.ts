import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleChange, MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { QuoteResponse } from '../../../api/generated/models';
import { QuotesApi, RulesApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { PendingQuotes } from '../../../core/quotes/pending-quotes';
import { Conversation, ConversationSource } from '../../../shared/conversation/conversation';
import { PageHeader } from '../../../shared/page-header/page-header';
import { quoteTone, StatusChip } from '../../../shared/status-chip/status-chip';
import { countryName } from '../../../shared/countries';
import { formatPrice, PRICE_PATTERN } from '../../../shared/money';

type Status = QuoteResponse['status'];

export const STATUS_LABELS: Record<Status, string> = {
  PENDING: 'Waiting for you',
  OFFERED: 'Waiting for the buyer',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  DECLINED: 'Offer declined',
  EXPIRED: 'Expired',
};

/** The filter for quotes with messages nobody read: not a status of its own. */
const UNREAD = 'UNREAD';
type Filter = Status | typeof UNREAD | '';

export const MAX_MESSAGE = 1000;
type Mode = 'approve' | 'offer' | 'reject';
const MAX_QUANTITY = 10_000_000;

/** One line while the supplier edits it: text, checked before it is sent. */
export interface DraftLine {
  productId: string;
  sku: string;
  name: string;
  included: boolean;
  quantity: string;
  price: string;
}

/** Decimal text with up to 4 places as whole 1/10,000 units, so sums are exact. */
function toUnits(amount: string): bigint {
  const [whole, fraction = ''] = amount.split('.');
  return BigInt(whole) * 10_000n + BigInt(fraction.padEnd(4, '0'));
}

function fromUnits(units: bigint): string {
  const text = units.toString().padStart(5, '0');
  return `${text.slice(0, -4)}.${text.slice(-4)}`;
}

/**
 * Quotes that AI buying agents asked for, newest first. The supplier opens one and approves it
 * (changing quantities or prices, or leaving lines out) or rejects it with a reason; the agent sees
 * the outcome. Agent text (reference, notes, area) is shown as plain text.
 */
@Component({
  selector: 'app-quotes-inbox',
  imports: [
    Conversation,
    PageHeader,
    StatusChip,
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
  ],
  templateUrl: './quotes-inbox.html',
  styleUrl: './quotes-inbox.scss',
})
export class QuotesInbox {
  /** `?open=<quote id>`, for links from the dashboard: that quote starts opened. */
  readonly open = input<string | undefined>();

  private readonly api = inject(QuotesApi);
  private readonly pending = inject(PendingQuotes);
  private readonly rules = inject(RulesApi);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dateFormat = new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  protected readonly filters: readonly { value: Filter; label: string }[] = [
    { value: '', label: 'All' },
    { value: 'PENDING', label: STATUS_LABELS.PENDING },
    { value: UNREAD, label: 'New messages' },
    { value: 'OFFERED', label: STATUS_LABELS.OFFERED },
    { value: 'APPROVED', label: STATUS_LABELS.APPROVED },
    { value: 'REJECTED', label: STATUS_LABELS.REJECTED },
    { value: 'DECLINED', label: STATUS_LABELS.DECLINED },
    { value: 'EXPIRED', label: STATUS_LABELS.EXPIRED },
  ];
  protected readonly status = signal<Filter>('');
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly opened = signal<string | null>(null);
  protected readonly tone = quoteTone;
  protected readonly countryName = countryName;

  protected readonly quotes = resource({
    params: () => ({
      ...this.filterParams(),
      page: this.pageIndex(),
      size: this.pageSize(),
    }),
    loader: ({ params }) => this.api.listQuotes(params),
  });

  /**
   * The page of quotes. The opened quote stays, also when it isn't on this page: opened by a link,
   * or no longer "new" because it was just read or answered.
   */
  protected readonly rows = computed(() => {
    const items = this.quotes.hasValue() ? this.quotes.value().items : [];
    const detail = this.detail.hasValue() ? this.detail.value() : undefined;
    const opened = detail?.id === this.opened() ? detail : undefined;
    return opened && !items.some((q) => q.id === opened.id) ? [opened, ...items] : items;
  });

  /** The opened quote with its lines: the list does not carry them. */
  protected readonly detail = resource({
    params: () => this.opened() ?? undefined,
    loader: ({ params }) => this.api.getQuote({ id: params }),
  });

  protected readonly conversation: ConversationSource = {
    me: 'SUPPLIER',
    list: (id) => this.api.listQuoteMessages({ id }),
    write: (id, text) => this.api.writeQuoteMessage({ id, body: { text } }),
    markSeen: (id) => this.api.markQuoteSeen({ id }),
  };
  /** Opened since the list was loaded, so their messages are read. */
  private readonly read = signal<ReadonlySet<string>>(new Set());

  // Deciding on the opened quote.
  protected readonly mode = signal<Mode | null>(null);
  protected readonly draft = signal<DraftLine[]>([]);
  protected readonly message = signal('');
  protected readonly reason = signal('');
  protected readonly saving = signal(false);
  protected readonly decideError = signal<string | null>(null);
  protected readonly stale = signal(false);
  protected readonly maxMessage = MAX_MESSAGE;

  constructor() {
    effect(() => {
      const id = this.open();
      if (id) {
        untracked(() => this.opened.set(id));
      }
    });
  }

  /** The supplier's minimum order, loaded when they start approving or offering. */
  protected readonly settings = resource({
    params: () => (this.mode() === 'approve' || this.mode() === 'offer' ? true : undefined),
    loader: () => this.rules.getRuleSettings(),
  });

  protected readonly lineErrors = computed(() =>
    this.draft().map((l) => ({
      quantity:
        !l.included || (/^\d+$/.test(l.quantity) && +l.quantity >= 1 && +l.quantity <= MAX_QUANTITY)
          ? null
          : `Use a whole number from 1 to ${MAX_QUANTITY.toLocaleString()}.`,
      price:
        !l.included || (PRICE_PATTERN.test(l.price) && toUnits(l.price) > 0n)
          ? null
          : 'Use an amount above 0, like 185 or 185.50.',
    })),
  );
  protected readonly messageError = computed(() =>
    this.message().length > MAX_MESSAGE ? `Use at most ${MAX_MESSAGE} characters.` : null,
  );
  protected readonly reasonError = computed(() =>
    this.reason().length > MAX_MESSAGE ? `Use at most ${MAX_MESSAGE} characters.` : null,
  );
  protected readonly included = computed(() => this.draft().filter((l) => l.included).length);
  protected readonly canApprove = computed(
    () =>
      this.included() > 0 &&
      this.lineErrors().every((e) => e.quantity === null && e.price === null) &&
      this.messageError() === null &&
      !this.saving(),
  );
  protected readonly canReject = computed(
    () => this.reason().trim().length > 0 && this.reasonError() === null && !this.saving(),
  );

  /** The total of the lines kept, as decimal text, or null while a line is not valid. */
  protected readonly draftTotal = computed(() => {
    const lines = this.draft().filter((l) => l.included);
    if (lines.length === 0 || !this.lineErrors().every((e) => !e.quantity && !e.price)) {
      return null;
    }
    return fromUnits(lines.reduce((sum, l) => sum + toUnits(l.price) * BigInt(l.quantity), 0n));
  });

  protected readonly belowMinimum = computed(() => {
    const total = this.draftTotal();
    const minimum = this.settings.hasValue() ? this.settings.value().minimumOrder : null;
    return total !== null && minimum && toUnits(total) < toUnits(minimum.amount) ? minimum : null;
  });

  protected readonly formatPrice = formatPrice;
  protected readonly labels = STATUS_LABELS;

  /** Starts from the request, or from the offer that a new one replaces. */
  protected startLines(quote: QuoteResponse, mode: 'approve' | 'offer'): void {
    this.draft.set(
      quote.items.map((i) => ({
        productId: i.productId,
        sku: i.sku,
        name: i.name,
        included: !i.removed,
        quantity: String(i.finalQuantity ?? i.quantity),
        price: (i.finalUnitPrice ?? i.unitPrice).amount
          .replace(/(\.\d*?)0+$/, '$1')
          .replace(/\.$/, ''),
      })),
    );
    this.message.set(quote.status === 'OFFERED' ? (quote.supplierMessage ?? '') : '');
    this.beginDecision(mode);
  }

  protected unread(quote: QuoteResponse): string | null {
    const count = this.read().has(quote.id) ? 0 : quote.unreadMessages;
    return count === 0 ? null : count === 1 ? '1 new message' : `${count} new messages`;
  }

  protected markRead(id: string): void {
    this.read.update((ids) => new Set(ids).add(id));
    void this.pending.refresh();
  }

  private filterParams(): { status?: Status; unread?: boolean } {
    const filter = this.status();
    return filter === UNREAD ? { unread: true } : filter ? { status: filter } : {};
  }

  protected startReject(): void {
    this.reason.set('');
    this.beginDecision('reject');
  }

  protected cancelDecision(): void {
    this.mode.set(null);
    this.decideError.set(null);
    this.stale.set(false);
  }

  protected setLine(index: number, field: 'quantity' | 'price', value: string): void {
    this.draft.update((lines) =>
      lines.map((l, i) => (i === index ? { ...l, [field]: value.trim() } : l)),
    );
  }

  protected setIncluded(index: number, included: boolean): void {
    this.draft.update((lines) => lines.map((l, i) => (i === index ? { ...l, included } : l)));
  }

  /** Approves the lines, or sends them to the buyer as an offer. */
  protected async sendLines(quote: QuoteResponse): Promise<void> {
    if (!this.canApprove()) {
      return;
    }
    const request = {
      id: quote.id,
      body: {
        version: quote.version,
        lines: this.draft()
          .filter((l) => l.included)
          .map((l) => ({
            productId: l.productId,
            quantity: Number(l.quantity),
            unitPrice: l.price,
          })),
        message: this.message().trim() || null,
      },
    };
    if (this.mode() === 'offer') {
      await this.decide(() => this.api.offerQuote(request), 'Sent the offer to the buyer.');
    } else {
      await this.decide(() => this.api.approveQuote(request), 'Approved the quote.');
    }
  }

  protected async reject(quote: QuoteResponse): Promise<void> {
    if (!this.canReject()) {
      return;
    }
    await this.decide(
      () =>
        this.api.rejectQuote({
          id: quote.id,
          body: { version: quote.version, reason: this.reason().trim() },
        }),
      quote.status === 'OFFERED' ? 'Withdrew the offer.' : 'Rejected the quote.',
    );
  }

  /** Loads the latest version of the opened quote after a lost update. */
  protected reloadQuote(): void {
    this.cancelDecision();
    this.detail.reload();
  }

  protected filter(event: MatButtonToggleChange): void {
    this.status.set(event.value as Filter);
    this.pageIndex.set(0);
    this.cancelDecision();
    this.opened.set(null);
  }

  protected changePage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.cancelDecision();
    this.opened.set(null);
  }

  protected toggle(id: string): void {
    this.cancelDecision();
    this.opened.update((current) => (current === id ? null : id));
  }

  protected formatDate(iso: string): string {
    return this.dateFormat.format(new Date(iso));
  }

  protected errorMessage(): string {
    return toProblem(this.quotes.error()).detail;
  }

  private beginDecision(mode: Mode): void {
    this.decideError.set(null);
    this.stale.set(false);
    this.mode.set(mode);
  }

  private async decide(send: () => Promise<QuoteResponse>, done: string): Promise<void> {
    this.saving.set(true);
    this.decideError.set(null);
    try {
      const decided = await send();
      this.detail.set(decided);
      this.mode.set(null);
      const filter = this.status();
      if (filter !== '' && filter !== UNREAD && filter !== decided.status) {
        // The quote leaves this list: follow it, so the supplier still sees the result.
        this.status.set(decided.status);
        this.pageIndex.set(0);
      } else {
        this.quotes.reload();
      }
      // The menu's count of waiting quotes changes now, not on the next page change.
      void this.pending.refresh();
      this.snackBar.open(done, undefined, { duration: 4000 });
    } catch (e) {
      if (e instanceof HttpErrorResponse && e.status === 409) {
        this.stale.set(true);
      } else {
        this.decideError.set(toProblem(e).detail);
      }
    } finally {
      this.saving.set(false);
    }
  }

  protected detailError(): string {
    return toProblem(this.detail.error()).detail;
  }

  protected anyShort(quote: QuoteResponse): boolean {
    return quote.items.some((i) => i.shortOnStock);
  }
}
