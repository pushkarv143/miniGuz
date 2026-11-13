// Tiny PNG painter for demo photos (no dependencies): sky, hills, fields and a fence line.
import { crc32, deflateSync } from 'node:zlib';

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(body) >>> 0);
  return Buffer.concat([len, body, crc]);
}

function rng(seed) {
  let s = seed >>> 0;
  return () => ((s = (Math.imul(s, 1664525) + 1013904223) >>> 0) / 2 ** 32);
}

const mix = (a, b, t) => a.map((v, i) => Math.round(v + (b[i] - v) * t));

const SCENES = [
  { skyTop: [120, 175, 230], skyBottom: [222, 236, 248], hill: [104, 150, 96], field: [168, 196, 112], field2: [146, 178, 92], soil: [181, 146, 102] },
  { skyTop: [245, 170, 110], skyBottom: [252, 226, 190], hill: [150, 128, 90], field: [214, 186, 120], field2: [196, 164, 98], soil: [168, 124, 82] },
  { skyTop: [140, 196, 220], skyBottom: [230, 244, 246], hill: [86, 140, 104], field: [142, 190, 120], field2: [118, 170, 98], soil: [160, 132, 96] },
  { skyTop: [170, 190, 230], skyBottom: [238, 236, 246], hill: [130, 150, 110], field: [200, 200, 140], field2: [184, 184, 118], soil: [190, 160, 120] },
];

/** A 960x600 landscape photo; `seed` varies the scene, `kind` adds a farm or a built-up skyline. */
export function landscapePng(seed, kind = 'RESIDENTIAL') {
  const width = 960;
  const height = 600;
  const random = rng(seed * 7919 + 17);
  const scene = SCENES[seed % SCENES.length];
  const horizon = Math.round(height * (0.42 + random() * 0.08));
  const hillPhase = random() * 6;
  const fenceY = Math.round(height * 0.74);
  const raw = Buffer.alloc((width * 3 + 1) * height);
  const buildings = kind === 'AGRICULTURAL' ? [] : Array.from({ length: 9 }, () => ({
    x: Math.round(random() * width), w: 30 + Math.round(random() * 60), h: 20 + Math.round(random() * (kind === 'COMMERCIAL' ? 110 : 50)),
  }));
  for (let y = 0; y < height; y++) {
    const row = y * (width * 3 + 1);
    raw[row] = 0;
    for (let x = 0; x < width; x++) {
      const hill = horizon - 40 - Math.sin(x / 140 + hillPhase) * 28 - Math.sin(x / 47 + hillPhase * 2) * 8;
      let c;
      if (y < hill) {
        c = mix(scene.skyTop, scene.skyBottom, y / hill);
        const sun = Math.hypot(x - width * 0.78, y - height * 0.15);
        if (sun < 34) c = [255, 236, 170];
        else if (sun < 90) c = mix([255, 236, 170], c, (sun - 34) / 56);
      } else if (y < horizon) {
        c = mix(scene.hill, scene.field, (y - hill) / Math.max(1, horizon - hill) * 0.4);
        for (const b of buildings) {
          if (x >= b.x && x < b.x + b.w && y > horizon - b.h) c = (x - b.x) % 12 < 3 && (y % 10) < 4 ? [210, 210, 200] : [236, 232, 222];
        }
      } else {
        const depth = (y - horizon) / (height - horizon);
        const stripe = kind === 'AGRICULTURAL' ? Math.sin((x - width / 2) / (6 + depth * 30) * (1 - depth * 0.5) + depth * 40) > 0 : (Math.floor(x / 160 + depth * 3) % 2 === 0);
        c = mix(stripe ? scene.field : scene.field2, scene.soil, Math.max(0, depth - 0.55));
        if (Math.abs(y - fenceY) < 2 || (Math.abs(y - fenceY) < 26 && y < fenceY && x % 90 < 4)) c = [120, 96, 70];
      }
      const n = (random() - 0.5) * 14;
      const o = row + 1 + x * 3;
      raw[o] = Math.max(0, Math.min(255, c[0] + n));
      raw[o + 1] = Math.max(0, Math.min(255, c[1] + n));
      raw[o + 2] = Math.max(0, Math.min(255, c[2] + n));
    }
  }
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8; // bit depth
  header[9] = 2; // RGB
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', header),
    chunk('IDAT', deflateSync(raw, { level: 6 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}
