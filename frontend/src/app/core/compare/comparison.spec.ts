import { TestBed } from '@angular/core/testing';
import { Comparison } from './comparison';

const product = (id: string) => ({ id, name: `Product ${id}` });

describe('Comparison', () => {
  beforeEach(() => sessionStorage.clear());

  it('takes 4 products, survives a reload and forgets everything when cleared', () => {
    const comparison = TestBed.inject(Comparison);
    ['a', 'b', 'c', 'd', 'e'].forEach((id) => comparison.toggle(product(id)));
    expect(comparison.ids()).toBe('a,b,c,d');
    comparison.toggle(product('b'));

    TestBed.resetTestingModule();
    const later = TestBed.inject(Comparison);
    expect(later.items()).toEqual([product('a'), product('c'), product('d')]);
    later.clear();
    expect(sessionStorage.getItem('agentshelf.compare')).toBe('[]');
  });

  it.each(['{', '{}', '[1]', '[null]', '[{"id":1}]'])('ignores stored text like %s', (stored) => {
    sessionStorage.setItem('agentshelf.compare', stored);
    expect(TestBed.inject(Comparison).count()).toBe(0);
  });
});
