import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import {
  AgentKeyPage,
  AgentKeyResponse,
  CreatedAgentKeyResponse,
} from '../../../api/generated/models';
import { appTestProviders, problem } from '../../../testing/test-setup';
import { AgentAccess } from './agent-access';

const KEY = 'ash_' + 'A'.repeat(43);

const ACTIVE: AgentKeyResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000b1',
  name: 'Acme buyer',
  keyPrefix: 'ash_AAAA',
  status: 'ACTIVE',
  createdAt: '2026-12-05T10:00:00Z',
  lastUsedAt: '2026-12-05T10:30:00Z',
};

const REVOKED: AgentKeyResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000b2',
  name: 'Old bot',
  keyPrefix: 'ash_BBBB',
  status: 'REVOKED',
  createdAt: '2026-12-01T10:00:00Z',
  revokedAt: '2026-12-02T10:00:00Z',
};

const CREATED: CreatedAgentKeyResponse = {
  agent: { ...ACTIVE, name: 'Fresh bot', id: '0193a0b4-0000-7000-8000-0000000000b3' },
  key: KEY,
};

function keyPage(items: AgentKeyResponse[]): AgentKeyPage {
  return { items, page: 0, size: 20, totalItems: items.length, totalPages: 1 };
}

describe('AgentAccess', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<AgentAccess>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: appTestProviders() });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const expectList = () =>
    http.expectOne((r) => r.method === 'GET' && r.url === '/api/v1/agent-keys');

  async function render(items: AgentKeyResponse[] = []) {
    fixture = TestBed.createComponent(AgentAccess);
    await vi
      .waitFor(() => {
        fixture.detectChanges();
        return expectList();
      })
      .then((request: TestRequest) => request.flush(keyPage(items)));
    await settle();
    return fixture.nativeElement as HTMLElement;
  }

  const settle = async () => {
    await fixture.whenStable();
    fixture.detectChanges();
  };

  function nameBox(element: HTMLElement): HTMLInputElement {
    return element.querySelector('.create input') as HTMLInputElement;
  }

  function type(element: HTMLElement, value: string): void {
    const box = nameBox(element);
    box.value = value;
    box.dispatchEvent(new Event('input'));
  }

  function button(element: HTMLElement, text: string): HTMLButtonElement {
    return [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes(text),
    ) as HTMLButtonElement;
  }

  it('explains how to connect and shows the server address', async () => {
    const element = await render();

    expect(element.querySelector('h1')?.textContent).toBe('Agent access');
    expect(element.querySelector('.address')?.textContent).toBe(`${location.origin}/mcp`);
    expect(element.textContent).toContain('Authorization: Bearer <key>');
  });

  it('says so when there are no keys', async () => {
    const element = await render([]);

    expect(element.textContent).toContain('No keys yet');
    expect(element.querySelector('table')).toBeNull();
  });

  it('lists keys with only the first characters, and lets active ones be revoked', async () => {
    const element = await render([ACTIVE, REVOKED]);

    const rows = [...element.querySelectorAll('tbody tr')].map((r) => r.textContent ?? '');
    expect(rows).toHaveLength(2);
    expect(rows[0]).toContain('Acme buyer');
    expect(rows[0]).toContain('ash_AAAA…');
    expect(rows[0]).toContain('Active');
    expect(rows[0]).not.toContain('Never');
    expect(rows[1]).toContain('Old bot');
    expect(rows[1]).toContain('Never');
    expect(rows[1]).toContain('Revoked');
    expect(element.querySelector('button[aria-label="Revoke Acme buyer"]')).not.toBeNull();
    expect(element.querySelector('button[aria-label="Revoke Old bot"]')).toBeNull();
    expect(element.textContent).not.toContain(KEY);
  });

  it('keeps Create disabled until there is a valid name, and says what is wrong', async () => {
    const element = await render();
    expect(button(element, 'Create key').disabled).toBe(true);

    type(element, '   ');
    await settle();
    expect(button(element, 'Create key').disabled).toBe(true);

    type(element, 'x'.repeat(61));
    await settle();
    expect(button(element, 'Create key').disabled).toBe(true);
    expect(element.textContent).toContain('Use at most 60 characters.');
    expect(nameBox(element).getAttribute('aria-invalid')).toBe('true');

    type(element, 'Acme buyer');
    await settle();
    expect(button(element, 'Create key').disabled).toBe(false);
    expect(nameBox(element).getAttribute('aria-invalid')).toBeNull();
  });

  it('creates a key, shows it once with a ready command, then forgets it', async () => {
    const element = await render();
    type(element, '  Fresh bot ');
    await settle();

    button(element, 'Create key').click();

    const create = await vi.waitFor(() =>
      http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/agent-keys'),
    );
    expect(create.request.body).toEqual({ name: 'Fresh bot' });
    create.flush(CREATED);
    await vi.waitFor(() => expectList().flush(keyPage([CREATED.agent])));
    await settle();

    const shown = element.querySelector('.created') as HTMLElement;
    expect(shown.textContent).toContain('Key for Fresh bot');
    expect(shown.textContent).toContain("can't be shown again");
    expect((shown.querySelector('input[readonly]') as HTMLInputElement).value).toBe(KEY);
    expect(nameBox(element).value).toBe('');
    expect(element.querySelector('tbody')?.textContent).toContain('Fresh bot');
    expect(element.querySelector('tbody')?.textContent).not.toContain(KEY);

    button(element, 'I have saved it').click();
    await settle();

    expect(element.querySelector('.created')).toBeNull();
    expect(element.textContent).not.toContain(KEY);
  });

  it('copies the key and the Claude Code command', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
    const element = await render();
    type(element, 'Fresh bot');
    await settle();
    button(element, 'Create key').click();
    (await vi.waitFor(() => http.expectOne((r) => r.method === 'POST'))).flush(CREATED);
    await vi.waitFor(() => expectList().flush(keyPage([CREATED.agent])));
    await settle();

    button(element, 'Copy key').click();
    await settle();
    expect(writeText).toHaveBeenLastCalledWith(KEY);
    expect(element.textContent).toContain('Copied the key.');

    button(element, 'Copy Claude Code command').click();
    await settle();
    expect(writeText).toHaveBeenLastCalledWith(
      `claude mcp add --transport http agentshelf ${location.origin}/mcp --header "Authorization: Bearer ${KEY}"`,
    );
  });

  it('says so when copying is not possible', async () => {
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText: vi.fn().mockRejectedValue(new Error('denied')) },
      configurable: true,
    });
    const element = await render();
    type(element, 'Fresh bot');
    await settle();
    button(element, 'Create key').click();
    (await vi.waitFor(() => http.expectOne((r) => r.method === 'POST'))).flush(CREATED);
    await vi.waitFor(() => expectList().flush(keyPage([CREATED.agent])));
    await settle();

    button(element, 'Copy key').click();
    await settle();

    expect(element.textContent).toContain('Could not copy. Select the key and copy it by hand.');
  });

  it("shows the server's message when a key can't be created, and keeps the name", async () => {
    const element = await render();
    type(element, 'Fresh bot');
    await settle();
    button(element, 'Create key').click();

    const refused = problem(422, 'You can have at most 20 active agent keys. Revoke one first.');
    (await vi.waitFor(() => http.expectOne((r) => r.method === 'POST'))).flush(
      refused.body,
      refused.options,
    );
    await settle();

    expect(element.querySelector('[role=alert]')?.textContent).toContain('at most 20 active');
    expect(nameBox(element).value).toBe('Fresh bot');
    expect(element.querySelector('.created')).toBeNull();
  });

  it('revokes a key after confirmation and reloads the list', async () => {
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(true),
    } as ReturnType<MatDialog['open']>);
    const element = await render([ACTIVE]);

    (element.querySelector('button[aria-label="Revoke Acme buyer"]') as HTMLButtonElement).click();

    const revoke = await vi.waitFor(() =>
      http.expectOne(
        (r) => r.method === 'POST' && r.url === `/api/v1/agent-keys/${ACTIVE.id}/revoke`,
      ),
    );
    revoke.flush({ ...ACTIVE, status: 'REVOKED', revokedAt: '2026-12-05T11:00:00Z' });
    await vi.waitFor(() =>
      expectList().flush(
        keyPage([{ ...ACTIVE, status: 'REVOKED', revokedAt: '2026-12-05T11:00:00Z' }]),
      ),
    );
    await settle();

    expect(element.querySelector('tbody')?.textContent).toContain('Revoked');
    expect(element.querySelector('button[aria-label="Revoke Acme buyer"]')).toBeNull();
  });

  it('does nothing when revoking is cancelled', async () => {
    vi.spyOn(TestBed.inject(MatDialog), 'open').mockReturnValue({
      afterClosed: () => of(false),
    } as ReturnType<MatDialog['open']>);
    const element = await render([ACTIVE]);

    (element.querySelector('button[aria-label="Revoke Acme buyer"]') as HTMLButtonElement).click();
    await settle();

    http.expectNone((r) => r.method === 'POST');
  });

  it('says so when the keys cannot be loaded', async () => {
    fixture = TestBed.createComponent(AgentAccess);
    const failed = problem(500, 'Something went wrong. Try again in a moment.');
    (
      await vi.waitFor(() => {
        fixture.detectChanges();
        return expectList();
      })
    ).flush(failed.body, failed.options);
    await settle();

    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent,
    ).toContain('Something went wrong');
  });
});
