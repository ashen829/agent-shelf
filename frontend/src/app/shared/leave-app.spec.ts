import { DOCUMENT, Injector } from '@angular/core';
import { LeaveApp } from './leave-app';

describe('LeaveApp', () => {
  const assign = vi.fn();
  let leave: LeaveApp;

  beforeEach(() => {
    assign.mockClear();
    leave = Injector.create({
      providers: [
        LeaveApp,
        { provide: DOCUMENT, useValue: { location: { origin: 'https://app.example', assign } } },
      ],
    }).get(LeaveApp);
  });

  it('opens web addresses and paths of this server', () => {
    leave.to('http://127.0.0.1:5000/callback?code=x');
    leave.to('/oauth2/authorize?a=1');
    expect(assign.mock.calls).toEqual([
      ['http://127.0.0.1:5000/callback?code=x'],
      ['https://app.example/oauth2/authorize?a=1'],
    ]);
  });

  it('refuses addresses that would run code', () => {
    expect(() => leave.to('javascript:alert(1)')).toThrow();
    expect(assign).not.toHaveBeenCalled();
  });
});
