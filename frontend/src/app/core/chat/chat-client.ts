import { HttpClient, HttpDownloadProgressEvent, HttpEventType } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { concatMap, defer, from, Observable } from 'rxjs';
import { ApiConfiguration } from '../../api/generated/api-configuration';
import { askChat } from '../../api/generated/functions';
import { ChatEvent, ChatQuestionRequest } from '../../api/generated/models';

/**
 * Asks a question and passes the answer on while it is written. The generated client can't read
 * server-sent events, so this reads them; the types still come from it.
 */
@Injectable({ providedIn: 'root' })
export class ChatClient {
  private readonly http = inject(HttpClient);
  private readonly config = inject(ApiConfiguration);

  /** Ends without a DONE event when the connection is lost: the server still saves the answer. */
  ask(body: ChatQuestionRequest): Observable<ChatEvent> {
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
        .post(this.config.rootUrl + askChat.PATH, body, {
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
