import { DestroyRef, inject } from '@angular/core';
import { Meta, Title } from '@angular/platform-browser';

/** What search engines and shared links show for a page of the website. */
export function pageMeta(title: string, description: string): void {
  write(inject(Meta), title, description);
}

/**
 * The same for pages that know what they show only after loading it. Search engines are asked to
 * leave out a page that shows nothing.
 */
export function lateMeta(): (title: string, description: string, listed?: boolean) => void {
  const meta = inject(Meta);
  const tab = inject(Title);
  inject(DestroyRef).onDestroy(() => meta.removeTag('name=robots'));
  return (title, description, listed = true) => {
    tab.setTitle(`${title} · AgentShelf`);
    write(meta, title, description.replace(/\s+/g, ' ').trim().slice(0, 160));
    if (listed) {
      meta.removeTag('name=robots');
    } else {
      meta.updateTag({ name: 'robots', content: 'noindex' });
    }
  };
}

function write(meta: Meta, title: string, description: string): void {
  meta.updateTag({ name: 'description', content: description });
  meta.updateTag({ property: 'og:title', content: title });
  meta.updateTag({ property: 'og:description', content: description });
  meta.updateTag({ property: 'og:type', content: 'website' });
}
