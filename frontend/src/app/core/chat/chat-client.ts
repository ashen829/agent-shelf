import { HttpClient, HttpDownloadProgressEvent, HttpEventType } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { concatMap, defer, from, Observable } from 'rxjs';
import { ApiConfiguration } from '../../api/generated/api-configuration';
import { askChat, askVisitorChat } from '../../api/generated/functions';
import {
  ChatAllowance,
  ChatEvent,
  ChatPage,
  ChatQuestionRequest,
  ChatResponse,
} from '../../api/generated/models';
import { ChatApi } from '../../api/generated/services';

/** The chats of one kind of owner: a signed-in buyer, or this browser without an account. */
export interface ChatCalls {
  list(page: number, size: number): Promise<ChatPage>;
  get(id: string): Promise<ChatResponse>;
  delete(id: string): Promise<void>;
  allowance(): Promise<ChatAllowance>;
  ask(body: ChatQuestionRequest): Observable<ChatEvent>;
}

/**
 * The chats of buyers and of visitors, which have addresses of their own (ADR 0034). The generated
 * client can't read server-sent events, so this reads the answers; the types still come from it.
 */
@Injectable({ providedIn: 'root' })
export class ChatClient {
  private readonly http = inject(HttpClient);
  private readonly config = inject(ApiConfiguration);
  private readonly api = inject(ChatApi);

  readonly buyer: ChatCalls = {
    list: (page, size) => this.api.listChats({ page, size }),
    get: (id) => this.api.getChat({ id }),
    delete: (id) => this.api.deleteChat({ id }),
    allowance: () => this.api.getChatAllowance(),
    ask: (body) => this.ask(askChat.PATH, body),
  };
  readonly visitor: ChatCalls = {
    list: (page, size) => this.api.listVisitorChats({ page, size }),
    get: (id) => this.api.getVisitorChat({ id }),
    delete: (id) => this.api.deleteVisitorChat({ id }),
    allowance: () => this.api.getVisitorChatAllowance(),
    ask: (body) => this.ask(askVisitorChat.PATH, body),
  };

  /** Ends without a DONE event when the connection is lost: the server still saves the answer. */
  private ask(path: string, body: ChatQuestionRequest): Observable<ChatEvent> {
    return defer(() => {
      let read = 0;
      const next = (text: string): ChatEvent[] => {
        const end = text.lastIndexOf('\n\n');
        if (end < read) {
          return [];
        }
        const events = text.slice(read, end).split('\n\n');
        read = end + 2;
        return events
          .filter((event) => event.startsWith('data: '))
          .map((event) => JSON.parse(event.slice(6)) as ChatEvent);
      };
      return this.http
        .post(this.config.rootUrl + path, body, {
          headers: { Accept: 'text/event-stream, application/problem+json' },
          observe: 'events',
          reportProgress: true,
          responseType: 'text',
        })
        .pipe(
          concatMap((event) => {
            if (event.type === HttpEventType.DownloadProgress) {
              return from(next((event as HttpDownloadProgressEvent).partialText ?? ''));
            }
            return from(event.type === HttpEventType.Response ? next(event.body ?? '') : []);
          }),
        );
    });
  }
}
