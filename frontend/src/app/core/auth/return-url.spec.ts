import { adminReturnUrl, buyerReturnUrl, safeReturnUrl } from './return-url';

describe('safeReturnUrl', () => {
  it.each(['/dashboard', '/catalog', '/quotes/42?tab=items', '/a#b'])(
    'keeps the app path %s',
    (url) => {
      expect(safeReturnUrl(url)).toBe(url);
    },
  );

  it.each([
    [undefined],
    [null],
    [''],
    ['/'],
    ['catalog'],
    ['//evil.example'],
    ['/\\evil.example'],
    ['https://evil.example'],
    ['javascript:alert(1)'],
    ['/\t/evil.example'],
    ['/%0a'.replace('%0a', '\n')],
    ['/login'],
    ['/login?returnUrl=%2F'],
    ['/signup'],
  ])('falls back to the dashboard for %j', (url) => {
    expect(safeReturnUrl(url)).toBe('/dashboard');
  });
});

describe('adminReturnUrl', () => {
  it.each([
    '/admin/listings/42',
    '/admin/reports',
    '/admin/buyers',
    '/admin/log?page=1',
    '/admin/team',
  ])('keeps %s', (url) => {
    expect(adminReturnUrl(url)).toBe(url);
  });

  it.each([
    [undefined],
    ['/admin/login'],
    ['/catalog'],
    ['//evil.example/admin/log'],
    ['/admin/logs'],
  ])('opens the listings for %j', (url) => {
    expect(adminReturnUrl(url)).toBe('/admin/listings');
  });
});

describe('buyerReturnUrl', () => {
  it('keeps only pages for buyers', () => {
    expect(buyerReturnUrl('/buyer/account?a=1')).toBe('/buyer/account?a=1');
    expect(buyerReturnUrl('/buyer/connect?state=x')).toBe('/buyer/connect?state=x');
    expect(buyerReturnUrl('/oauth2/authorize?client_id=x')).toBe('/oauth2/authorize?client_id=x');
    expect(buyerReturnUrl('/buyer/search?q=pipe')).toBe('/buyer/search?q=pipe');
    expect(buyerReturnUrl('/buyer/quotes/q1')).toBe('/buyer/quotes/q1');
    expect(buyerReturnUrl('/buyer/chat?chat=c1')).toBe('/buyer/chat?chat=c1');
    expect(buyerReturnUrl('/buyer/searches')).toBe('/buyer/account');
    expect(buyerReturnUrl('/oauth2/token')).toBe('/buyer/account');
    expect(buyerReturnUrl('/buyer/login')).toBe('/buyer/account');
    expect(buyerReturnUrl('//evil.example/buyer/account')).toBe('/buyer/account');
  });
});
