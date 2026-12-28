import { inject } from '@angular/core';
import { Meta } from '@angular/platform-browser';

/** What search engines and shared links show for a page of the website. */
export function pageMeta(title: string, description: string): void {
  const meta = inject(Meta);
  meta.updateTag({ name: 'description', content: description });
  meta.updateTag({ property: 'og:title', content: title });
  meta.updateTag({ property: 'og:description', content: description });
  meta.updateTag({ property: 'og:type', content: 'website' });
}
