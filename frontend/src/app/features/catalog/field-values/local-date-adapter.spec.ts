import { TestBed } from '@angular/core/testing';
import { DateAdapter } from '@angular/material/core';
import { LocalDateAdapter, provideLocalDateAdapter } from './local-date-adapter';

describe('LocalDateAdapter', () => {
  let adapter: DateAdapter<Date>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: provideLocalDateAdapter() });
    adapter = TestBed.inject(DateAdapter);
  });

  it('is the adapter the date pickers get', () => {
    expect(adapter).toBeInstanceOf(LocalDateAdapter);
  });

  it('reads an ISO date as that day where the user is', () => {
    const date = adapter.parse('2025-03-31', null);

    expect(date?.getFullYear()).toBe(2025);
    expect(date?.getMonth()).toBe(2);
    expect(date?.getDate()).toBe(31);
    expect(date?.getHours()).toBe(0);
  });

  it('still reads other formats like the native adapter', () => {
    expect(adapter.parse('3/31/2025', null)?.getDate()).toBe(31);
    expect(adapter.parse('', null)).toBeNull();
  });
});
