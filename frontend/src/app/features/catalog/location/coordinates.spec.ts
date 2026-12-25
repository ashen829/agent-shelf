import { formatCoordinates, parseCoordinates } from './coordinates';

describe('parseCoordinates', () => {
  it.each([
    ['7.290572, 80.633728', 7.290572, 80.633728],
    ['7.290572,80.633728', 7.290572, 80.633728],
    ['  7.290572 80.633728 ', 7.290572, 80.633728],
    ['-33.8688°, 151.2093°', -33.8688, 151.2093],
  ])('reads %s', (text, latitude, longitude) => {
    expect(parseCoordinates(text)).toEqual({ latitude, longitude });
  });

  it.each([
    ['', 'Write latitude, longitude'],
    ['Kandy', 'Write latitude, longitude'],
    ['7,29 80,63', 'Write latitude, longitude'],
    ['151.2093, -33.8688', 'swapped'],
    ['95, 100', 'Latitude must be'],
    ['7, 181', 'Longitude must be'],
    ['0, 0', 'in the ocean'],
  ])('refuses %s', (text, message) => {
    const result = parseCoordinates(text);
    expect('error' in result && result.error).toContain(message);
  });

  it('formats coordinates the way it reads them', () => {
    expect(parseCoordinates(formatCoordinates({ latitude: 7.29, longitude: -0.12 }))).toEqual({
      latitude: 7.29,
      longitude: -0.12,
    });
  });
});
