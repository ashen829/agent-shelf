import { DOCUMENT } from '@angular/common';
import { Component, computed, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { firstValueFrom } from 'rxjs';
import { AgentKeyResponse, CreatedAgentKeyResponse } from '../../../api/generated/models';
import { AgentAccessApi } from '../../../api/generated/services';
import { toProblem } from '../../../core/errors/problem';
import { ConfirmDialog, ConfirmDialogData } from '../../../shared/confirm-dialog/confirm-dialog';

export const MAX_NAME_LENGTH = 60;

/**
 * API keys for AI buying agents. A new key is shown once, in this page only, and is gone when the
 * supplier dismisses it or leaves: the server keeps only its hash.
 */
import { PageHeader } from '../../../shared/page-header/page-header';
import { Panel } from '../../../shared/panel/panel';
import { StatusChip } from '../../../shared/status-chip/status-chip';
import { relativeTime } from '../../../shared/time';

@Component({
  selector: 'app-agent-access',
  imports: [
    PageHeader,
    Panel,
    StatusChip,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatTableModule,
  ],
  templateUrl: './agent-access.html',
  styleUrl: './agent-access.scss',
})
export class AgentAccess {
  protected readonly when = relativeTime;
  private readonly api = inject(AgentAccessApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly document = inject(DOCUMENT);
  private readonly dateFormat = new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  protected readonly columns = ['name', 'key', 'createdAt', 'lastUsedAt', 'status', 'actions'];
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(20);
  protected readonly keys = resource({
    params: () => ({ page: this.pageIndex(), size: this.pageSize() }),
    loader: ({ params }) => this.api.listAgentKeys(params),
  });

  protected readonly name = signal('');
  protected readonly creating = signal(false);
  protected readonly createError = signal<string | null>(null);
  protected readonly created = signal<CreatedAgentKeyResponse | null>(null);
  protected readonly copyNote = signal<string | null>(null);

  /** The MCP server address, on the same origin as this page. */
  protected readonly serverUrl = `${this.document.location.origin}/mcp`;

  protected readonly nameError = computed(() => {
    const length = this.name().trim().length;
    if (length === 0) {
      return null;
    }
    return length > MAX_NAME_LENGTH ? `Use at most ${MAX_NAME_LENGTH} characters.` : null;
  });
  protected readonly canCreate = computed(
    () => this.name().trim().length > 0 && this.nameError() === null && !this.creating(),
  );

  /** A command that connects Claude Code to the server with the key that was just created. */
  protected readonly connectCommand = computed(() => {
    const key = this.created()?.key;
    return key
      ? `claude mcp add --transport http agentshelf ${this.serverUrl} --header "Authorization: Bearer ${key}"`
      : null;
  });

  protected async create(): Promise<void> {
    if (!this.canCreate()) {
      return;
    }
    this.creating.set(true);
    this.createError.set(null);
    try {
      const created = await this.api.createAgentKey({ body: { name: this.name().trim() } });
      this.created.set(created);
      this.copyNote.set(null);
      this.name.set('');
      this.pageIndex.set(0);
      this.keys.reload();
    } catch (e) {
      this.createError.set(toProblem(e).detail);
    } finally {
      this.creating.set(false);
    }
  }

  /** Forgets the new key. It can't be shown again. */
  protected dismiss(): void {
    this.created.set(null);
    this.copyNote.set(null);
  }

  protected async copy(text: string, what: string): Promise<void> {
    try {
      await this.document.defaultView?.navigator.clipboard.writeText(text);
      this.copyNote.set(`Copied the ${what}.`);
    } catch {
      this.copyNote.set(`Could not copy. Select the ${what} and copy it by hand.`);
    }
  }

  protected async revoke(agent: AgentKeyResponse): Promise<void> {
    const confirmed = await firstValueFrom(
      this.dialog
        .open<ConfirmDialog, ConfirmDialogData, boolean>(ConfirmDialog, {
          data: {
            title: `Revoke ${agent.name}?`,
            message:
              'The agent using this key is turned away from now on. This cannot be undone: create a new key to give access again.',
            confirm: 'Revoke',
          },
        })
        .afterClosed(),
    );
    if (!confirmed) {
      return;
    }
    try {
      await this.api.revokeAgentKey({ id: agent.id });
      this.snackBar.open(`Revoked ${agent.name}.`, undefined, { duration: 4000 });
    } catch (e) {
      this.snackBar.open(toProblem(e).detail, 'Close');
    }
    this.keys.reload();
  }

  protected changePage(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
  }

  protected formatDate(iso: string): string {
    return this.dateFormat.format(new Date(iso));
  }

  protected errorMessage(): string {
    return toProblem(this.keys.error()).detail;
  }
}
