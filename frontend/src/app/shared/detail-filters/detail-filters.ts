import { Component, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { DetailFilter, FilterOption } from '../../api/generated/models';
import { bound, Chosen, optionText, part, withRange } from './chosen-details';

const FEW = 6;
const NUMBER = /^-?\d{1,15}(\.\d{1,6})?$/;
let instances = 0;

/**
 * Filters by what suppliers say about their products (ADR 0039). The page keeps what is chosen in
 * its address; this only shows it and asks for changes.
 */
@Component({
  selector: 'app-detail-filters',
  imports: [MatButtonModule, MatCheckboxModule, MatFormFieldModule, MatInputModule],
  templateUrl: './detail-filters.html',
  styleUrl: './detail-filters.scss',
})
export class DetailFilters {
  readonly filters = input.required<readonly DetailFilter[]>();
  readonly chosen = input.required<Chosen>();
  readonly changed = output<string[]>();

  protected readonly id = `details-${instances++}-`;
  protected readonly few = FEW;
  protected readonly wrong = signal<{ key: string; message: string } | null>(null);
  private readonly opened = signal<ReadonlySet<string>>(new Set());

  protected readonly optionText = optionText;
  protected readonly bound = bound;

  protected isOpen(f: DetailFilter): boolean {
    return this.opened().has(f.key);
  }

  protected open(f: DetailFilter): void {
    const next = new Set(this.opened());
    if (!next.delete(f.key)) {
      next.add(f.key);
    }
    this.opened.set(next);
  }

  /** The first few, and those chosen: what is on can always be seen. */
  protected shown(f: DetailFilter): FilterOption[] {
    return this.isOpen(f)
      ? f.options
      : f.options.filter((o, i) => i < FEW || this.isOn(f, o.value));
  }

  protected isOn(f: DetailFilter, value: string): boolean {
    return this.chosen().includes(part(f.key, value));
  }

  protected toggle(f: DetailFilter, value: string): void {
    const one = part(f.key, value);
    this.changed.emit(
      this.isOn(f, value)
        ? this.chosen().filter((c) => c !== one)
        : // A range from an old link would clash with a value.
          [...withRange(this.chosen(), f.key, '', ''), one],
    );
  }

  protected setRange(f: DetailFilter, from: string, to: string): void {
    const [min, max] = [from.trim(), to.trim()];
    const number = f.type === 'NUMBER';
    if (number && [min, max].some((v) => v && !NUMBER.test(v))) {
      this.wrong.set({ key: f.key, message: 'Enter numbers like 12.5.' });
      return;
    }
    if (min && max && (number ? Number(min) > Number(max) : min > max)) {
      this.wrong.set({ key: f.key, message: 'The first value is above the second.' });
      return;
    }
    this.wrong.set(null);
    const others = this.chosen().filter((c) => !c.startsWith(part(f.key, '')));
    this.changed.emit(withRange(others, f.key, min, max));
  }
}
