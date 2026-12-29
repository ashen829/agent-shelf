import { RenderMode, ServerRoute } from '@angular/ssr';

/**
 * The public website is turned into finished HTML when the app is built (ADR 0031). Everything else
 * is the app: it starts empty in the browser.
 */
export const serverRoutes: ServerRoute[] = [
  { path: '', renderMode: RenderMode.Prerender },
  { path: 'for-suppliers', renderMode: RenderMode.Prerender },
  { path: 'for-buyers', renderMode: RenderMode.Prerender },
  { path: 'chat', renderMode: RenderMode.Prerender },
  { path: 'how-results-work', renderMode: RenderMode.Prerender },
  { path: 'contact', renderMode: RenderMode.Prerender },
  { path: '**', renderMode: RenderMode.Client },
];
