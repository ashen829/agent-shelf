import { TestBed } from '@angular/core/testing';
import { DetailFilter } from '../../api/generated/models';
import { detailChips } from './chosen-details';
import { DetailFilters } from './detail-filters';

const SIZE: DetailFilter = {
  key: 'size',
  label: 'Size',
  type: 'NUMBER',
  unit: 'mm',
  options: Array.from({ length: 8 }, (_, i) => ({ value: `${i + 1}`, products: i + 1 })),
};
const GREEN: DetailFilter = {
  key: 'green',
  label: '<b>Green</b>',
  type: 'YES_NO',
  options: [{ value: 'true', products: 2 }],
};
const YEAR: DetailFilter = {
  key: 'year',
  label: 'Year',
  type: 'NUMBER',
  options: [],
  min: '1999',
  max: '2024',
};

describe('DetailFilters', () => {
  function render(filters: DetailFilter[], chosen: string[]) {
    const fixture = TestBed.createComponent(DetailFilters);
    fixture.componentRef.setInput('filters', filters);
    fixture.componentRef.setInput('chosen', chosen);
    const changes: string[][] = [];
    fixture.componentInstance.changed.subscribe((c) => changes.push(c));
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const box = (text: string) =>
      [...element.querySelectorAll('mat-checkbox')]
        .find((b) => b.textContent.trim().startsWith(text))!
        .querySelector('input')!;
    const range = (min: string, max: string) => {
      const [from, to] = element.querySelectorAll<HTMLInputElement>('.range input');
      from.value = min;
      to.value = max;
      element.querySelector<HTMLButtonElement>('form button')!.click();
      fixture.detectChanges();
    };
    return { fixture, element, changes, box, range };
  }

  it('adds and removes a value and leaves the others', () => {
    const { changes, box } = render([SIZE, GREEN], ['size:2', 'green:true']);
    expect(box('2 mm').checked).toBe(true);
    expect(box('Yes').checked).toBe(true);
    box('2 mm').click();
    box('3 mm').click();
    expect(changes).toEqual([['green:true'], ['size:2', 'green:true', 'size:3']]);
  });

  it('shows a few values and the chosen ones, all when asked, and labels as text', () => {
    const { fixture, element } = render([SIZE, GREEN], ['size:8']);
    const boxes = () => element.querySelectorAll('section')[0].querySelectorAll('mat-checkbox');
    expect(boxes()).toHaveLength(7);
    element.querySelector<HTMLButtonElement>('[aria-label="Show all: Size"]')!.click();
    fixture.detectChanges();
    expect(boxes()).toHaveLength(8);
    expect(element.textContent).toContain('<b>Green</b>');
  });

  it('sets a range, and says what is wrong with one', () => {
    const { element, changes, range } = render([YEAR], ['year.min:2000', 'size:1']);
    expect(element.querySelector<HTMLInputElement>('.range input')!.value).toBe('2000');
    range('new', '');
    expect(element.querySelector('[role=alert]')?.textContent).toContain('numbers');
    range('2020', '2010');
    expect(element.querySelector('[role=alert]')?.textContent).toContain('above');
    expect(changes).toEqual([]);
    range('', ' 2010 ');
    expect(element.querySelector('[role=alert]')).toBeNull();
    expect(changes).toEqual([['size:1', 'year.max:2010']]);
  });
});

describe('detailChips', () => {
  it('says what is chosen and what is left without it', () => {
    const chosen = ['size:2', 'year.min:2018', 'green:true', 'year.max:2020', 'old:a:b'];
    expect(detailChips([SIZE, GREEN, YEAR], chosen).map((c) => c.label)).toEqual([
      'Size: 2 mm',
      'Year: 2018 to 2020',
      '<b>Green</b>: Yes',
      'old: a:b',
    ]);
    expect(detailChips([YEAR], chosen)[1].without).toEqual(['size:2', 'green:true', 'old:a:b']);
    expect(detailChips([YEAR], ['year.max:2020'])[0].label).toBe('Year: up to 2020');
  });
});
