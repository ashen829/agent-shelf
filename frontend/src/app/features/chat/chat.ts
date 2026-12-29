import { CdkTextareaAutosize } from '@angular/cdk/text-field';
import { DOCUMENT } from '@angular/common';
import {
  Component,
  computed,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  OnInit,
  untracked,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom, Subscription } from 'rxjs';
import { ChatAllowance, ChatEvent, ChatSummary, ChatTurn } from '../../api/generated/models';
import { ChatClient } from '../../core/chat/chat-client';
import { toProblem } from '../../core/errors/problem';
import { SiteInfo } from '../../core/site/site-info';
import { ConfirmDialog, ConfirmDialogData } from '../../shared/confirm-dialog/confirm-dialog';
import { PageHeader } from '../../shared/page-header/page-header';
import { relativeTime } from '../../shared/time';
import { ChatAnswer } from './chat-answer';

/** The server refuses longer questions. */
const MAX_QUESTION = 1000;
const PAGE = 20;
/** How often to look for an answer that is written without us, after a reload for example. */
const LOOK_AGAIN_MS = 2000;

const LOOKUPS: Record<NonNullable<ChatEvent['lookup']>, string> = {
  PRODUCTS: 'Looking for products…',
  CATEGORIES: 'Looking at the categories…',
  PRODUCT: 'Reading about a product…',
  PRICE: 'Checking a price…',
  REQUEST: 'Preparing a request…',
};

interface Live {
  question: string;
  text: string;
  doing: string;
}

/**
 * Finding products by describing them (ADR 0034). The open chat is in the URL, so back, refresh and
 * bookmarks work. Leaving while an answer is written loses nothing: the server finishes it.
 */
@Component({
  selector: 'app-chat',
  imports: [
    CdkTextareaAutosize,
    ChatAnswer,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    PageHeader,
    RouterLink,
  ],
  templateUrl: './chat.html',
  styleUrl: './chat.scss',
  host: { '[class.visitor]': 'visitor()' },
})
export class Chat implements OnInit {
  /** The open chat, from the URL. */
  readonly chat = input<string>();
  /** A question to start with, from the URL. The reader sends it: it counts. */
  readonly ask = input<string>();
  /** Someone without an account, on the public website. */
  readonly visitor = input(false);

  private readonly client = inject(ChatClient);
  private readonly info = inject(SiteInfo);
  private readonly calls = computed(() =>
    this.visitor() ? this.client.visitor : this.client.buyer,
  );
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly page = inject(DOCUMENT).documentElement;
  private readonly talk = viewChild.required<ElementRef<HTMLElement>>('talk');
  private readonly box = viewChild<ElementRef<HTMLTextAreaElement>>('box');

  protected readonly site = this.info.site;
  protected readonly max = MAX_QUESTION;
  protected readonly examples = [
    'Waterproof cement in 50 kg bags',
    'LED lamps for a hotel corridor',
    'What categories do you have?',
  ];

  protected readonly id = signal<string | null>(null);
  protected readonly title = signal('');
  protected readonly turns = signal<ChatTurn[]>([]);
  protected readonly full = signal(false);
  protected readonly loading = signal(false);
  protected readonly loadError = signal<string | null>(null);
  protected readonly live = signal<Live | null>(null);
  protected readonly question = signal('');
  protected readonly sendError = signal<string | null>(null);
  /** Read out once, when an answer is complete, instead of every piece of it. */
  protected readonly announcement = signal('');

  protected readonly chats = signal<ChatSummary[]>([]);
  protected readonly totalChats = signal(0);
  protected readonly chatsError = signal(false);
  protected readonly showChats = signal(false);
  protected readonly allowance = signal<ChatAllowance | null>(null);

  protected readonly waiting = computed(
    () => !!this.live() || this.turns().at(-1)?.status === 'ANSWERING',
  );
  protected readonly empty = computed(
    () => !this.id() && !this.live() && !this.loading() && !this.loadError(),
  );
  protected readonly relativeTime = relativeTime;

  private stream?: Subscription;
  private timer?: ReturnType<typeof setTimeout>;

  constructor() {
    effect(() => {
      const wanted = this.chat() ?? null;
      untracked(() => {
        if (wanted !== this.id()) {
          void this.open(wanted);
        }
      });
    });
    inject(DestroyRef).onDestroy(() => this.leave());
  }

  ngOnInit(): void {
    this.question.set((this.ask() ?? '').slice(0, MAX_QUESTION));
    void this.info.load();
    void this.loadChats();
    void this.loadAllowance();
  }

  protected async retry(): Promise<void> {
    await this.open(this.id());
  }

  protected use(example: string): void {
    this.question.set(example);
    this.box()?.nativeElement.focus();
  }

  protected enter(event: Event): void {
    // Shift+Enter is a new line, and Enter may be choosing a word while typing Sinhala or Chinese.
    const key = event as KeyboardEvent;
    if (!key.shiftKey && !key.isComposing) {
      event.preventDefault();
      this.send();
    }
  }

  protected send(): void {
    const text = this.question().trim();
    if (!text || this.waiting() || this.full() || this.loading()) {
      return;
    }
    this.question.set('');
    this.sendError.set(null);
    this.announcement.set('');
    this.live.set({ question: text, text: '', doing: 'Thinking…' });
    this.follow(true);
    let started = false;
    let done = false;
    this.stream = this.calls()
      .ask({ chatId: this.id(), text })
      .subscribe({
        next: (event) => {
          const atEnd = this.atEnd();
          started ||= event.type === 'STARTED';
          done ||= event.type === 'DONE';
          this.receive(event);
          this.follow(atEnd);
        },
        error: (error: unknown) => {
          if (started) {
            void this.recover();
            return;
          }
          this.live.set(null);
          this.question.set(text);
          this.sendError.set(toProblem(error).detail);
          void this.loadAllowance();
        },
        complete: () => {
          if (!done) {
            void this.recover();
          }
        },
      });
  }

  protected async more(): Promise<void> {
    await this.loadChats(Math.floor(this.chats().length / PAGE));
  }

  protected async remove(): Promise<void> {
    const id = this.id();
    const sure = await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
          data: {
            title: 'Delete this chat?',
            message: `“${this.title()}” is deleted for good.`,
            confirm: 'Delete chat',
          },
        })
        .afterClosed(),
    );
    if (!id || !sure) {
      return;
    }
    try {
      await this.calls().delete(id);
      this.chats.update((all) => all.filter((c) => c.id !== id));
      this.totalChats.update((n) => n - 1);
      await this.go(null);
    } catch (e) {
      this.sendError.set(toProblem(e).detail);
    }
  }

  private receive(event: ChatEvent): void {
    switch (event.type) {
      case 'STARTED':
        this.started(event.chatId ?? '', event.title ?? '');
        break;
      case 'WORKING':
        this.live.update(
          (l) => l && { ...l, doing: event.lookup ? LOOKUPS[event.lookup] : l.doing },
        );
        break;
      case 'TEXT':
        this.live.update((l) => l && { ...l, text: l.text + (event.text ?? ''), doing: '' });
        break;
      case 'DONE':
        if (event.turn) {
          this.finished(event.turn);
        }
        this.full.set(event.full ?? false);
        this.allowance.update((a) => a && { ...a, left: event.questionsLeft ?? a.left });
        break;
    }
  }

  private started(id: string, title: string): void {
    const known = this.id() === id;
    this.id.set(id);
    this.title.set(title);
    this.chats.update((all) => [
      { id, title, lastAskedAt: new Date().toISOString() },
      ...all.filter((c) => c.id !== id),
    ]);
    if (!known) {
      this.totalChats.update((n) => n + 1);
      void this.go(id);
    }
  }

  private finished(turn: ChatTurn): void {
    this.live.set(null);
    this.turns.update((all) => [...all.filter((t) => t.id !== turn.id), turn]);
    const products = turn.products.length;
    this.announcement.set(
      `${turn.answer || 'There is no answer.'} ${products ? `${products} products shown.` : ''}`,
    );
  }

  /** The connection broke in the middle: the server has the question and goes on with it. */
  private async recover(): Promise<void> {
    const id = this.id();
    if (id) {
      await this.open(id);
      void this.loadAllowance();
    }
  }

  /** Loads a chat, or starts an empty one. */
  private async open(id: string | null): Promise<void> {
    this.leave();
    this.id.set(id);
    this.showChats.set(false);
    this.live.set(null);
    this.turns.set([]);
    this.title.set('');
    this.full.set(false);
    this.sendError.set(null);
    this.loadError.set(null);
    if (id) {
      this.loading.set(true);
      await this.read(id);
      this.follow(true);
    } else {
      this.loading.set(false);
    }
  }

  private async read(id: string): Promise<void> {
    try {
      const chat = await this.calls().get(id);
      if (this.id() !== id || this.live()) {
        return;
      }
      this.title.set(chat.title);
      this.full.set(chat.full);
      const waited = this.turns().at(-1)?.status === 'ANSWERING';
      this.turns.set(chat.turns);
      const last = chat.turns.at(-1);
      if (last?.status === 'ANSWERING') {
        this.timer = setTimeout(() => void this.read(id), LOOK_AGAIN_MS);
      } else if (last && waited) {
        this.finished(last);
        void this.loadAllowance();
      }
    } catch (e) {
      if (this.id() === id) {
        this.loadError.set(toProblem(e).detail);
      }
    } finally {
      if (this.id() === id) {
        this.loading.set(false);
      }
    }
  }

  private leave(): void {
    this.stream?.unsubscribe();
    clearTimeout(this.timer);
  }

  private async loadChats(page = 0): Promise<void> {
    try {
      const found = await this.calls().list(page, PAGE);
      this.chatsError.set(false);
      this.totalChats.set(found.totalItems);
      this.chats.update((all) => {
        const known = new Set(all.map((c) => c.id));
        return [...all, ...found.items.filter((c) => !known.has(c.id))];
      });
    } catch {
      this.chatsError.set(true);
    }
  }

  private async loadAllowance(): Promise<void> {
    try {
      this.allowance.set(await this.calls().allowance());
    } catch {
      // Only a hint: the server counts, and says so when no question is left.
    }
  }

  private go(chat: string | null): Promise<boolean> {
    return this.router.navigate([], { queryParams: { chat }, replaceUrl: true });
  }

  /** How far the page has to be scrolled to show the end of the conversation. */
  private end(): number {
    const { bottom } = this.talk().nativeElement.getBoundingClientRect();
    return this.page.scrollTop + bottom - this.page.clientHeight;
  }

  private atEnd(): boolean {
    return this.page.scrollTop >= this.end() - 120;
  }

  /** Keeps the newest text in view, unless the reader scrolled up. */
  private follow(yes: boolean): void {
    if (yes) {
      setTimeout(() => (this.page.scrollTop = Math.max(this.page.scrollTop, this.end())));
    }
  }
}
