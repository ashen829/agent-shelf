import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Panel } from './panel';

@Component({
  imports: [Panel],
  template: `
    <app-panel id="plain" heading="Price and stock"
      ><label>Price <input /></label
    ></app-panel>
    <app-panel id="landmark" heading="Quotes waiting" [landmark]="true">Body</app-panel>
  `,
})
class Host {}

describe('Panel', () => {
  function render(): HTMLElement {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows its heading as an h2', () => {
    expect(render().querySelector('#plain h2')?.textContent).toBe('Price and stock');
  });

  it('is not a region by default, so its heading never labels the fields inside', () => {
    const plain = render().querySelector('#plain');

    expect(plain?.getAttribute('role')).toBeNull();
    expect(plain?.hasAttribute('aria-labelledby')).toBe(false);
  });

  it('is a region named by its heading when asked to be a landmark', () => {
    const page = render();
    const landmark = page.querySelector('#landmark');

    expect(landmark?.getAttribute('role')).toBe('region');
    const heading = page.querySelector(`#${landmark?.getAttribute('aria-labelledby')}`);
    expect(heading?.textContent).toBe('Quotes waiting');
  });
});
