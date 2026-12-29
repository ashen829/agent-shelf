import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Conversation, ConversationMessage, ConversationSource } from './conversation';

const message = (
  id: string,
  author: ConversationMessage['author'],
  text: string,
): ConversationMessage => ({ id, author, text, createdAt: '2026-12-01T08:00:00Z' });

describe('Conversation', () => {
  let fixture: ComponentFixture<Conversation>;
  let page: HTMLElement;
  const list = vi.fn();
  const write = vi.fn();
  const markSeen = vi.fn();
  const source: ConversationSource = { me: 'BUYER', list, write, markSeen };

  beforeEach(() => {
    vi.resetAllMocks();
    markSeen.mockResolvedValue(undefined);
  });

  async function render(items: ConversationMessage[], open = true): Promise<void> {
    list.mockResolvedValue({ items });
    fixture = TestBed.createComponent(Conversation);
    fixture.componentRef.setInput('quoteId', 'q1');
    fixture.componentRef.setInput('source', source);
    fixture.componentRef.setInput('other', 'Lanka Pipes');
    fixture.componentRef.setInput('open', open);
    page = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  async function type(text: string): Promise<void> {
    const area = page.querySelector('textarea')!;
    area.value = text;
    area.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  const send = async () => {
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
  };
  const sendButton = () => page.querySelector<HTMLButtonElement>('button[type=submit]')!;

  it('shows messages oldest first, as plain text, and marks them as seen', async () => {
    await render([message('2', 'SUPPLIER', '<b>Yes</b>'), message('1', 'BUYER', 'UV proof?')]);

    const shown = [...page.querySelectorAll('.message')].map((m) =>
      m.textContent?.replace(/\s+/g, ' '),
    );
    expect(shown[0]).toContain('You');
    expect(shown[0]).toContain('UV proof?');
    expect(shown[1]).toContain('Lanka Pipes');
    expect(shown[1]).toContain('<b>Yes</b>');
    expect(page.querySelector('.text b')).toBeNull();
    expect(markSeen).toHaveBeenCalledWith('q1');
  });

  it('sends a message and clears the field', async () => {
    await render([]);
    expect(page.textContent).toContain('No messages yet');
    expect(sendButton().disabled).toBe(true);
    write.mockResolvedValue(message('3', 'BUYER', 'Hello'));

    await type('  Hello ');
    await send();

    expect(write).toHaveBeenCalledWith('q1', 'Hello');
    expect(page.querySelector('.message')?.textContent).toContain('Hello');
    expect(page.querySelector('textarea')?.value).toBe('');
  });

  it('keeps the text when it could not be sent', async () => {
    await render([]);
    write.mockRejectedValue(new Error('down'));
    await type('Hello');
    await send();
    expect(page.querySelector('[role=alert]')).not.toBeNull();
    expect(page.querySelector('textarea')?.value).toBe('Hello');
  });

  it('refuses a message that is too long', async () => {
    await render([]);
    await type('x'.repeat(1001));
    expect(page.textContent).toContain('Use at most 1000 characters');
    await send();
    expect(write).not.toHaveBeenCalled();
  });

  it('can only be read once the quote is closed', async () => {
    await render([message('1', 'BUYER', 'Hello')], false);
    expect(page.querySelector('textarea')).toBeNull();
    expect(page.textContent).toContain('This quote is closed');
  });

  it('offers another try when the messages could not be loaded', async () => {
    await render([]);
    list.mockRejectedValueOnce(new Error('down'));
    document.dispatchEvent(new Event('visibilitychange'));
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')).not.toBeNull();
    });
    list.mockResolvedValue({ items: [message('1', 'SUPPLIER', 'Back')] });
    page.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.textContent).toContain('Back');
    });
  });
});
