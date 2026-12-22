// Renders the OneTap Bridge logo (button + bridge signal waves) to PNG.
// Zero dependencies: uses only Node's built-in zlib for PNG compression.
// Usage: node assets/logo/render-logo.js
const zlib = require('zlib');
const fs = require('fs');
const path = require('path');

const SIZE = 512;

// --- Minimal RGBA canvas -------------------------------------------------
const px = Buffer.alloc(SIZE * SIZE * 4);

function setPx(x, y, r, g, b, a) {
  if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) return;
  const i = (y * SIZE + x) * 4;
  const na = a / 255;
  // standard source-over blend
  px[i]     = Math.round(r * na + px[i]     * (1 - na));
  px[i + 1] = Math.round(g * na + px[i + 1] * (1 - na));
  px[i + 2] = Math.round(b * na + px[i + 2] * (1 - na));
  px[i + 3] = Math.max(px[i + 3], a);
}

function lerp(a, b, t) { return a + (b - a) * t; }

// Anti-aliased rounded rect fill, gradient between two colors (vertical t).
function roundedRect(x0, y0, w, h, r, c1, c2, alpha = 255, vertical = true) {
  for (let y = y0; y < y0 + h; y++) {
    for (let x = x0; x < x0 + w; x++) {
      const dx = Math.max(x0 + r - x, 0, x - (x0 + w - 1 - r));
      const dy = Math.max(y0 + r - y, 0, y - (y0 + h - 1 - r));
      const d = Math.hypot(dx, dy);
      let cov = d <= r - 1 ? 1 : d >= r ? 0 : (r - d);
      if (cov <= 0) continue;
      const t = vertical ? (y - y0) / h : (x - x0) / w;
      setPx(x, y, Math.round(lerp(c1[0], c2[0], t)),
                   Math.round(lerp(c1[1], c2[1], t)),
                   Math.round(lerp(c1[2], c2[2], t)),
                   Math.round(alpha * Math.min(1, cov)));
    }
  }
}

// Radial-ish glow behind the button.
function glow(cx, cy, radius, color, maxAlpha) {
  for (let y = cy - radius; y <= cy + radius; y++) {
    for (let x = cx - radius; x <= cx + radius; x++) {
      const d = Math.hypot(x - cx, y - cy);
      if (d > radius) continue;
      const a = Math.round(maxAlpha * (1 - d / radius) ** 2);
      if (a > 0) setPx(x, y, color[0], color[1], color[2], a);
    }
  }
}

// Thick anti-aliased circular-arc stroke (for the bridge waves).
function arc(cx, cy, radius, startDeg, endDeg, thickness, color, alpha) {
  const steps = Math.max(64, Math.round(radius));
  for (let s = 0; s <= steps; s++) {
    const ang = (startDeg + (endDeg - startDeg) * (s / steps)) * Math.PI / 180;
    const px0 = cx + Math.cos(ang) * radius;
    const py0 = cy + Math.sin(ang) * radius;
    for (let oy = -thickness; oy <= thickness; oy++) {
      for (let ox = -thickness; ox <= thickness; ox++) {
        const d = Math.hypot(ox, oy);
        if (d > thickness) continue;
        const cov = d <= thickness - 1 ? 1 : thickness - d;
        setPx(Math.round(px0 + ox), Math.round(py0 + oy),
              color[0], color[1], color[2], Math.round(alpha * cov));
      }
    }
  }
}

// --- Compose the logo ----------------------------------------------------
const PURPLE_TOP = [0x6D, 0x3F, 0xE0];
const PURPLE_BOT = [0x45, 0x27, 0xA0];
const ORANGE_TOP = [0xFF, 0xB7, 0x4D];
const ORANGE_BOT = [0xF5, 0x7C, 0x00];
const WHITE = [255, 255, 255];

// 1. Background rounded square (the whole canvas is the rounded square).
roundedRect(0, 0, SIZE, SIZE, 112, PURPLE_TOP, PURPLE_BOT, 255, true);

// 2. Bridge signal waves, left & right of the button.
arc(232, 256, 100, 130, 230, 10, WHITE, 150);
arc(232, 256, 140, 120, 240, 10, WHITE, 95);
arc(280, 256, 100, -50, 50, 10, WHITE, 150);
arc(280, 256, 140, -60, 60, 10, WHITE, 95);

// 3. Glow behind the button.
glow(256, 256, 150, [0xFF, 0xC1, 0x07], 55);

// 4. The orange One-Tap button (vertical pill).
roundedRect(216, 150, 80, 212, 40, ORANGE_TOP, ORANGE_BOT, 255, true);

// 5. Highlight on the button.
roundedRect(232, 168, 18, 52, 9, [255, 255, 255], [255, 255, 255], 140, false);

// --- Encode PNG ----------------------------------------------------------
function crc32(buf) {
  let c = ~0;
  for (let i = 0; i < buf.length; i++) {
    c ^= buf[i];
    for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xEDB88320 & -(c & 1));
  }
  return ~c >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length, 0);
  const t = Buffer.from(type, 'ascii');
  const body = Buffer.concat([t, data]);
  const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(body), 0);
  return Buffer.concat([len, body, crc]);
}

const raw = Buffer.alloc((SIZE * 4 + 1) * SIZE);
for (let y = 0; y < SIZE; y++) {
  raw[y * (SIZE * 4 + 1)] = 0; // filter: none
  px.copy(raw, y * (SIZE * 4 + 1) + 1, y * SIZE * 4, (y + 1) * SIZE * 4);
}

const ihdr = Buffer.alloc(13);
ihdr.writeUInt32BE(SIZE, 0);
ihdr.writeUInt32BE(SIZE, 4);
ihdr[8] = 8;   // bit depth
ihdr[9] = 6;   // color type RGBA
ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;

const png = Buffer.concat([
  Buffer.from([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]),
  chunk('IHDR', ihdr),
  chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
  chunk('IEND', Buffer.alloc(0)),
]);

const outDir = __dirname;
fs.writeFileSync(path.join(outDir, 'onetap-logo.png'), png);
console.log('Wrote', path.join(outDir, 'onetap-logo.png'), png.length, 'bytes');
