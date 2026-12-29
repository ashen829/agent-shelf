import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BuyerVariants } from '../../api/generated/models';
import { VariantPicker } from './variant-picker';

const variant = (id: string, ...values: string[]) => ({ id, name: `Pipe ${id}`, values });

describe('VariantPicker', () => {
  function render(variants: BuyerVariants, current: string) {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(VariantPicker);
    fixture.componentRef.setInput('variants', variants);
    fixture.componentRef.setInput('current', current);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return [...element.querySelectorAll('[role=group]')].map((group) => ({
      label: group.getAttribute('aria-label'),
      links: [...group.querySelectorAll('a')].map(
        (a) =>
          `${a.textContent} ${a.getAttribute('href')?.split('/').pop()}` +
          `${a.hasAttribute('aria-current') ? ' current' : ''}${a.title ? ' other' : ''}`,
      ),
    }));
  }

  it('changes one thing at a time, and says when that takes another change', () => {
    const items = [
      variant('a', '20 mm', 'Grey'),
      variant('b', '20 mm', 'White'),
      variant('c', '25 mm', 'Grey'),
      variant('d', '32 mm', 'White'),
      variant('e', '32 mm', ''),
    ];
    expect(render({ fields: ['Size', 'Colour'], items }, 'c')).toEqual([
      { label: 'Size', links: ['20 mm a', '25 mm c current', '32 mm d other'] },
      { label: 'Colour', links: ['Grey c current', 'White b other'] },
    ]);
  });

  it('offers one choice for details that always change together', () => {
    const items = [variant('a', '227 g', '0.227 kg'), variant('b', '454 g', '0.454 kg')];
    expect(render({ fields: ['Pack size', 'Net weight'], items }, 'a')).toEqual([
      { label: 'Pack size', links: ['227 g a current', '454 g b'] },
    ]);
  });

  it('lists names when values don’t tell the variants apart', () => {
    const expected = [{ label: 'Variants', links: ['Pipe a a current', 'Pipe b b'] }];
    const items = [variant('a'), variant('b')];
    expect(render({ fields: [], items }, 'a')).toEqual(expected);
    TestBed.resetTestingModule();
    const same = [variant('a', '20 mm'), variant('b', '20 mm')];
    expect(render({ fields: ['Size'], items: same }, 'a')).toEqual(expected);
  });
});
