// Simple drawings as PNG files, so the demo needs no image files and no picture licences. The server
// checks and re-encodes every photo, so these are real images.
import zlib from 'node:zlib';

const WIDTH = 800;
const HEIGHT = 600;

const rect = (color, x, y, w, h) => ({
  color,
  covers: (px, py) => px >= x && px < x + w && py >= y && py < y + h,
});
const circle = (color, cx, cy, r) => ({
  color,
  covers: (px, py) => (px - cx) ** 2 + (py - cy) ** 2 <= r * r,
});
/** A shape with four sides and flat top and bottom. */
const slab = (color, top, bottom, topLeft, topRight, bottomLeft, bottomRight) => ({
  color,
  covers: (px, py) => {
    if (py < top || py >= bottom) return false;
    const down = (py - top) / (bottom - top);
    return (
      px >= topLeft + (bottomLeft - topLeft) * down &&
      px < topRight + (bottomRight - topRight) * down
    );
  },
});

const DARK = [52, 58, 64];
const PALE = [214, 224, 232];

const DRAWINGS = {
  car: (tint) => [
    rect([176, 182, 188], 0, 440, WIDTH, 160),
    slab(tint, 230, 330, 290, 520, 220, 600),
    slab(PALE, 248, 326, 304, 396, 254, 396),
    slab(PALE, 248, 326, 412, 508, 412, 570),
    rect(tint, 120, 326, 570, 100),
    ...[230, 580].flatMap((x) => [circle(DARK, x, 430, 58), circle(PALE, x, 430, 26)]),
  ],
  jar: (tint) => [
    rect([196, 172, 140], 0, 480, WIDTH, 120),
    rect(DARK, 310, 130, 180, 50),
    rect(PALE, 290, 180, 220, 310),
    rect(tint, 290, 270, 220, 150),
    rect([255, 255, 255], 320, 310, 160, 14),
    rect([255, 255, 255], 320, 345, 110, 14),
  ],
  room: (tint) => [
    rect([188, 160, 130], 0, 450, WIDTH, 150),
    rect([150, 200, 224], 480, 90, 220, 180),
    rect([255, 255, 255], 586, 90, 8, 180),
    rect([120, 88, 64], 110, 250, 30, 240),
    rect([245, 245, 242], 130, 370, 440, 90),
    rect(tint, 280, 360, 290, 100),
    rect([255, 255, 255], 150, 335, 110, 45),
  ],
  pipe: (tint) => [
    rect([200, 204, 208], 0, 470, WIDTH, 130),
    ...[180, 290, 400].flatMap((y) => [
      rect(tint, 130, y, 520, 70),
      rect([255, 255, 255], 130, y + 12, 520, 8),
      circle(DARK, 650, y + 35, 35),
      circle(PALE, 650, y + 35, 22),
    ]),
  ],
};

const TINTS = [
  [70, 110, 160],
  [160, 70, 70],
  [80, 130, 100],
  [190, 140, 60],
  [110, 100, 140],
  [90, 96, 104],
];

function chunk(type, data) {
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const length = Buffer.alloc(4);
  length.writeUInt32BE(data.length);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(zlib.crc32(body));
  return Buffer.concat([length, body, crc]);
}

/** A drawing of this kind; `variant` changes its colour. */
export function picture(kind, variant) {
  const shapes = DRAWINGS[kind](TINTS[variant % TINTS.length]);
  const pixels = Buffer.alloc((WIDTH * 3 + 1) * HEIGHT, 238);
  for (let y = 0; y < HEIGHT; y++) {
    const row = y * (WIDTH * 3 + 1);
    pixels[row] = 0;
    for (let x = 0; x < WIDTH; x++) {
      const top = shapes.findLast((shape) => shape.covers(x, y));
      if (top) pixels.set(top.color, row + 1 + x * 3);
    }
  }
  const header = Buffer.alloc(13);
  header.writeUInt32BE(WIDTH, 0);
  header.writeUInt32BE(HEIGHT, 4);
  header.set([8, 2, 0, 0, 0], 8);
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header),
    chunk('IDAT', zlib.deflateSync(pixels)),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}
