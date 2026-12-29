// Made-up suppliers for demos, one per industry. Names are written the messy way real price lists
// are, and some cells are empty, so AI cleanup has something to do. Every run gives the same rows.

/** A small repeatable random generator (mulberry32). */
function random(seed) {
  let state = seed;
  return () => {
    state = (state + 0x6d2b79f5) | 0;
    let t = Math.imul(state ^ (state >>> 15), 1 | state);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const pick = (next, list) => list[Math.floor(next() * list.length)];
const between = (next, low, high) => low + Math.floor(next() * (high - low + 1));
const sku = (prefix, i) => `${prefix}-${String(i + 1).padStart(4, '0')}`;
/** The text most of the time, an empty cell otherwise. */
const mostly = (next, share, value) => (next() < share ? value : '');

/** Letter case and spacing as different people type them. */
function messy(next, text) {
  const roll = next();
  if (roll < 0.25) return text.toUpperCase();
  if (roll < 0.4) return text.toLowerCase();
  if (roll < 0.5) return text.replace(' ', '  ');
  return text;
}

/** Name, latitude, longitude. */
const CITIES = [
  ['Colombo', 6.9271, 79.8612],
  ['Negombo', 7.2083, 79.8358],
  ['Kandy', 7.2906, 80.6337],
  ['Galle', 6.0329, 80.2168],
  ['Matara', 5.9549, 80.555],
  ['Kurunegala', 7.4863, 80.3623],
];
const COAST = [
  ['Unawatuna', 6.0097, 80.2497],
  ['Mirissa', 5.9483, 80.4716],
  ['Bentota', 6.421, 79.998],
  ['Galle Fort', 6.0269, 80.2167],
  ['Ella', 6.8667, 81.0466],
  ['Nuwara Eliya', 6.9497, 80.7891],
];

/** A spot within a few kilometres of a place. */
function near(next, [name, latitude, longitude]) {
  const shift = () => (next() - 0.5) * 0.06;
  return [name, (latitude + shift()).toFixed(5), (longitude + shift()).toFixed(5)];
}

function vehicles() {
  const next = random(1);
  const models = [
    ['Toyota', 'Corolla', ['Petrol', 'Hybrid'], 7_500_000],
    ['Toyota', 'Aqua', ['Hybrid'], 6_800_000],
    ['Honda', 'Vezel', ['Hybrid', 'Petrol'], 11_500_000],
    ['Honda', 'Fit', ['Hybrid', 'Petrol'], 6_200_000],
    ['Suzuki', 'Wagon R', ['Hybrid', 'Petrol'], 5_400_000],
    ['Suzuki', 'Alto', ['Petrol'], 2_900_000],
    ['Nissan', 'Leaf', ['Electric'], 5_900_000],
    ['Toyota', 'Hiace', ['Diesel'], 12_800_000],
    ['Mitsubishi', 'Montero', ['Diesel'], 14_500_000],
  ];
  return Array.from({ length: 60 }, (_, i) => {
    const [make, model, fuels, base] = pick(next, models);
    const year = between(next, 2012, 2024);
    const mileage = between(next, 8, 160) * 1000;
    const fuel = pick(next, fuels);
    const manual = ['Petrol', 'Diesel'].includes(fuel) && next() < 0.4;
    const gear = manual ? 'Manual' : 'Automatic';
    const color = pick(next, ['White', 'Pearl white', 'Silver', 'Black', 'Red', 'Blue']);
    const price = Math.round((base * (1 - (2025 - year) * 0.04)) / 10_000) * 10_000;
    return [
      sku('CAR', i),
      messy(next, `${make} ${model} ${year} ${gear} ${fuel}`),
      `${color} ${model}, ${mileage} km, ${pick(next, ['one owner', 'full service record', 'new tyres', 'company maintained'])}.`,
      'unit',
      price,
      1,
      make,
      model,
      year,
      mostly(next, 0.6, mileage),
      mostly(next, 0.7, fuel),
      mostly(next, 0.7, gear),
      mostly(next, 0.5, color),
      'Used',
      ...near(next, pick(next, CITIES)),
    ];
  });
}

/** Gives the first product of every size the group; copies of it stay on their own. */
function variants() {
  const seen = new Set();
  return (group, size) => {
    const key = `${group} ${size}`;
    if (seen.has(key)) return '';
    seen.add(key);
    return group;
  };
}

function groceries() {
  const next = random(2);
  const items = [
    ['Red rice', 'Ambient', ['5 kg', '10 kg', '25 kg'], 240],
    ['Ceylon black tea', 'Ambient', ['400 g', '1 kg'], 2600],
    ['Coconut oil', 'Ambient', ['1 L', '5 L'], 900],
    ['Cinnamon sticks', 'Ambient', ['100 g', '500 g'], 5200],
    ['Red lentils', 'Ambient', ['1 kg', '25 kg'], 320],
    ['Fresh milk', 'Chilled', ['1 L'], 480],
    ['Salted butter', 'Chilled', ['227 g', '454 g'], 4200],
    ['Set yoghurt', 'Chilled', ['80 g'], 900],
    ['Cheddar cheese', 'Chilled', ['200 g', '1 kg'], 5600],
    ['Frozen prawns', 'Frozen', ['1 kg'], 3400],
    ['Chicken breast', 'Frozen', ['1 kg', '2 kg'], 1700],
    ['Mixed vegetables', 'Frozen', ['400 g', '1 kg'], 1100],
  ];
  const variantOf = variants();
  const brands = ['Lanka Fresh', 'Island Pantry', 'Green Hill', 'Daily Basket'];
  return Array.from({ length: 150 }, (_, i) => {
    const [item, storage, sizes, perKilo] = pick(next, items);
    const size = pick(next, sizes);
    const [amount, unit] = size.split(' ');
    const kilos = unit === 'g' ? Number(amount) / 1000 : Number(amount);
    const brand = pick(next, brands);
    const organic = next() < 0.2;
    const group = variantOf(`${brand} ${item}${organic ? ' organic' : ''}`, size);
    return [
      sku('GRO', i),
      messy(next, `${brand} ${item} ${size}${organic ? ' organic' : ''}`),
      '',
      pick(next, ['pack', 'Pkt', 'pk', 'each', 'nos']),
      Math.max(60, Math.round(perKilo * kilos * (0.9 + next() * 0.2))),
      between(next, 0, 600),
      mostly(next, 0.6, brand),
      mostly(next, 0.5, size) || (group && size),
      kilos,
      mostly(next, 0.5, 'Sri Lanka'),
      mostly(next, 0.7, organic ? 'yes' : 'no'),
      mostly(next, 0.7, { Ambient: 365, Chilled: 14, Frozen: 180 }[storage]),
      mostly(next, 0.7, storage),
      group,
    ];
  });
}

function rooms() {
  const next = random(3);
  const kinds = [
    ['Standard double room', 2, 1, 'Double', 14_000],
    ['Deluxe king room', 2, 1, 'King', 24_000],
    ['Twin room', 2, 2, 'Twin', 15_000],
    ['Family room', 4, 3, 'Queen', 32_000],
    ['Garden villa', 6, 4, 'King', 78_000],
  ];
  const amenities = ['Wi-Fi', 'TV', 'Hot water', 'Balcony', 'Kitchen', 'Parking'];
  return Array.from({ length: 40 }, (_, i) => {
    const [kind, guests, beds, bed, price] = pick(next, kinds);
    const place = pick(next, COAST);
    const inland = place[0] === 'Ella' || place[0] === 'Nuwara Eliya';
    const view = inland ? pick(next, ['Mountain', 'Garden']) : pick(next, ['Sea', 'Sea', 'Garden']);
    return [
      sku('ROOM', i),
      messy(next, `${kind}, ${view.toLowerCase()} view, ${place[0]}`),
      `${kind} for ${guests} guests with ${beds} ${beds === 1 ? 'bed' : 'beds'}.`,
      'night',
      price + between(next, 0, 8) * 500,
      between(next, 1, 6),
      guests,
      mostly(next, 0.6, beds),
      mostly(next, 0.7, bed),
      mostly(next, 0.8, view),
      mostly(next, 0.8, next() < 0.8 ? 'yes' : 'no'),
      mostly(next, 0.8, next() < 0.6 ? 'yes' : 'no'),
      amenities.filter(() => next() < 0.6).join(';'),
      ...near(next, place),
    ];
  });
}

function hardware() {
  const next = random(4);
  const items = [
    ['PVC pipe', 'Pipes', ['20mm', '25 mm', '32MM', '1/2"'], ['m', 'Mtr', 'length'], 180],
    ['PVC elbow', 'Fittings', ['20mm', '25 mm', '1/2"'], ['pcs', 'Nos', 'pc'], 60],
    ['Brass ball valve', 'Valves', ['1/2"', '3/4"', '1"'], ['pcs', 'each'], 1450],
    ['Galvanized bolt', 'Fasteners', ['M6', 'M8', 'M10'], ['box', 'bx', 'pcs'], 25],
    ['Wood screw', 'Fasteners', ['25mm', '40mm', '50 mm'], ['box', 'pkt'], 420],
    ['Copper cable', 'Electrical', ['1.5mm2', '2.5 mm2', '4mm2'], ['roll', 'rl', 'm'], 16_500],
    ['PTFE tape', 'Sealants', ['12mm', '19 mm'], ['roll', 'pcs'], 90],
    ['Garden hose', 'Hoses', ['15m', '30 m'], ['roll', 'pcs'], 4200],
    ['Door hinge', 'Hardware', ['75mm', '100 mm'], ['pair', 'prs', 'pcs'], 380],
    ['Wall paint', 'Paint', ['4L', '10 L'], ['tin', 'can'], 7800],
  ];
  const variantOf = variants();
  const brands = ['Anton', 'S-lon', 'Kelani', 'Orange', 'No brand'];
  return Array.from({ length: 500 }, (_, i) => {
    const [item, category, sizes, units, price] = pick(next, items);
    const brand = pick(next, brands);
    const size = pick(next, sizes);
    return [
      sku('HW', i),
      messy(next, `${brand} ${item} ${size}`),
      '',
      mostly(next, 0.9, pick(next, units)),
      Math.max(5, Math.round(price * (0.7 + next() * 0.8))),
      between(next, 0, 2000),
      mostly(next, 0.8, messy(next, category)),
      variantOf(`${brand} ${item}`, size),
    ];
  });
}

const BASE = ['SKU', 'Name', 'Description', 'Unit', 'Price', 'Stock'];
/** Wholesalers sell some products only from a certain quantity on: a last column with it. */
const withMinimum = (rows) =>
  rows.map((row, i) => [...row, i % 3 === 0 ? [6, 12, 24, 50][(i / 3) % 4] : '']);
const PLACE = ['Place', 'Latitude', 'Longitude'];

/**
 * Every demo supplier: its price list, the starter template its products use (its fields fill the
 * columns named by key), what the photos show, and a search an agent should answer from it.
 */
export const SUPPLIERS = [
  {
    id: 'vehicles',
    company: 'Lakmal Motors (demo)',
    template: 'vehicles',
    header: [...BASE, 'make', 'model', 'year', 'mileage', 'fuel_type', 'transmission', 'color', 'condition', ...PLACE],
    rows: vehicles(),
    photo: 'car',
    search: { filters: { fuel_type: 'Hybrid' }, latitude: 6.9271, longitude: 79.8612, radiusKm: 60 },
  },
  {
    id: 'groceries',
    company: 'Island Pantry Wholesale (demo)',
    template: 'groceries',
    header: [...BASE, 'brand', 'pack_size', 'net_weight', 'origin_country', 'organic', 'shelf_life_days', 'storage', 'Variant group', 'Minimum order'],
    rows: withMinimum(groceries()),
    photo: 'jar',
    search: { filters: { storage: 'Chilled' } },
  },
  {
    id: 'rooms',
    company: 'South Coast Stays (demo)',
    template: 'rooms',
    header: [...BASE, 'max_guests', 'bed_count', 'bed_type', 'view', 'air_conditioning', 'breakfast_included', 'amenities', ...PLACE],
    rows: rooms(),
    photo: 'room',
    search: { filters: { view: 'Sea' }, latitude: 6.0329, longitude: 80.2168, radiusKm: 40 },
  },
  {
    id: 'hardware',
    company: 'Perera Hardware (demo)',
    template: null,
    header: [...BASE, 'Category', 'Variant group', 'Minimum order'],
    rows: withMinimum(hardware()),
    subcategories: { Plumbing: ['Pipes', 'Fittings', 'Valves'] },
    photo: 'pipe',
    search: { query: 'pvc pipe' },
  },
];

/** The price list as CSV text. */
export function csv(supplier) {
  const cell = (value) => {
    const text = String(value);
    return /[",\n]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text;
  };
  return [supplier.header, ...supplier.rows].map((row) => row.map(cell).join(',')).join('\n');
}
