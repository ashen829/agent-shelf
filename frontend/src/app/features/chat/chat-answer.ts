import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ChatTurn } from '../../api/generated/models';
import { formatPrice } from '../../shared/money';
import { StatusChip } from '../../shared/status-chip/status-chip';

/**
 * One answer with the products it is about. The AI writes the text and suppliers the names: both
 * are shown as text only. Prices come from the server, never from the text.
 */
@Component({
  selector: 'app-chat-answer',
  imports: [RouterLink, StatusChip],
  templateUrl: './chat-answer.html',
  styleUrl: './chat-answer.scss',
})
export class ChatAnswer {
  readonly turn = input.required<ChatTurn>();

  protected readonly formatPrice = formatPrice;
}
