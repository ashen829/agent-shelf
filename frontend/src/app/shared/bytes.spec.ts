import { formatBytes } from './bytes';

describe('formatBytes', () => {
  it.each([
    [0, '0 bytes'],
    [512, '512 bytes'],
    [1536, '1.5 KB'],
    [850 * 1024, '850 KB'],
    [12.34 * 1024 * 1024, '12.3 MB'],
    [2 * 1024 ** 3, '2 GB'],
  ])('shows %d as %s', (bytes, text) => {
    expect(formatBytes(bytes)).toBe(text);
  });
});
