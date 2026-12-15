// Gera as texturas dos círculos mágicos (brancas com transparência; o jogo pinta na cor da escola).
//   node ferramentas/gerar_circulos.js
// Saída: src/main/resources/assets/aethergolems/textures/magic_circle/
//   anel_<n>.png   anel de fora com runas (3 variações, sorteadas por escola)
//   <motivo>.png   símbolo do meio de cada escola
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const OUT = path.join(__dirname, '..', 'src', 'main', 'resources', 'assets', 'aethergolems', 'textures', 'magic_circle');
fs.mkdirSync(OUT, { recursive: true });
const S = 256, C = S / 2;
/** Resolução final: 64 px, pixels duros (estilo Minecraft). O desenho é feito em 256 e amostrado a cada 4. */
const R = 64, K = S / R;

function rng(seed) { let s = seed >>> 0; return () => { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; }; }

// ------------------------------------------------------------ formas (distância até o traço, em pixels)
const P = (r, a) => [C + Math.cos(a) * r, C + Math.sin(a) * r];
function segDist(px, py, a, b) {
  const dx = b[0] - a[0], dy = b[1] - a[1];
  const t = Math.max(0, Math.min(1, ((px - a[0]) * dx + (py - a[1]) * dy) / (dx * dx + dy * dy || 1)));
  return Math.hypot(px - a[0] - t * dx, py - a[1] - t * dy);
}
class Canvas {
  constructor() { this.shapes = []; }
  ring(r, w, a = 1) { this.shapes.push({ d: (x, y) => Math.abs(Math.hypot(x - C, y - C) - r), w, a }); }
  disc(cx, cy, r, a = 1) { this.shapes.push({ d: (x, y) => Math.max(0, Math.hypot(x - cx, y - cy) - r), w: 0.01, a }); }
  ringAt(cx, cy, r, w, a = 1) { this.shapes.push({ d: (x, y) => Math.abs(Math.hypot(x - cx, y - cy) - r), w, a }); }
  seg(p, q, w, a = 1) {
    const minx = Math.min(p[0], q[0]) - w - 2, maxx = Math.max(p[0], q[0]) + w + 2, miny = Math.min(p[1], q[1]) - w - 2, maxy = Math.max(p[1], q[1]) + w + 2;
    this.shapes.push({ d: (x, y) => (x < minx || x > maxx || y < miny || y > maxy) ? 1e9 : segDist(x, y, p, q), w, a });
  }
  poly(pts, w, a = 1, closed = true) {
    for (let i = 0; i < pts.length - (closed ? 0 : 1); i++) this.seg(pts[i], pts[(i + 1) % pts.length], w, a);
  }
  ngon(n, r, rot, w, a = 1) { this.poly([...Array(n)].map((_, i) => P(r, rot + i * Math.PI * 2 / n)), w, a); }
  star(n, ro, ri, rot, w, a = 1) {
    this.poly([...Array(n * 2)].map((_, i) => P(i % 2 ? ri : ro, rot + i * Math.PI / n)), w, a);
  }
  arc(cx, cy, r, a0, a1, w, a = 1, steps = 24) {
    const pts = [...Array(steps + 1)].map((_, i) => { const t = a0 + (a1 - a0) * i / steps; return [cx + Math.cos(t) * r, cy + Math.sin(t) * r]; });
    this.poly(pts, w, a, false);
  }
  render() {
    const px = Buffer.alloc(R * R * 4);
    for (let y = 0; y < R; y++) for (let x = 0; x < R; x++) {
      const cx = (x + 0.5) * K, cy = (y + 0.5) * K;
      let best = 0;
      for (const s of this.shapes) {
        if (s.d(cx, cy) > Math.max(s.w / 2, K / 2)) continue; // todo traço vira pelo menos 1 pixel inteiro
        const a = s.a >= 0.9 ? 1 : 0.6; // só dois tons: cheio e apagado
        if (a > best) best = a;
        if (best >= 1) break;
      }
      const a = best, i = (y * R + x) * 4;
      { const v = Math.round(a * 255); px[i] = px[i + 1] = px[i + 2] = v; px[i + 3] = v; } // cor já multiplicada pela transparência: o desenho soma luz e ignora o alfa
    }
    return px;
  }
}

// runas: traços curtinhos dentro de uma célula, de pé em relação ao círculo
const GLIFOS = [
  ['111', '100', '110', '100'], ['101', '111', '001', '001'], ['010', '111', '010', '010'], ['110', '010', '011', '010'],
  ['111', '101', '100', '100'], ['100', '111', '101', '001'], ['011', '010', '110', '010'], ['101', '010', '101', '100'],
  ['111', '001', '011', '001'], ['100', '110', '010', '111'], ['010', '011', '110', '010'], ['111', '010', '010', '011'],
];
function runeBand(cv, r0, r1, n, seed) {
  const Rn = rng(seed), escolha = [...Array(n)].map(() => GLIFOS[Math.floor(Rn() * GLIFOS.length)]);
  const linhas = 4, passo = (r1 - r0) / linhas, cel = TAU_R / n;
  cv.shapes.push({ w: 0.01, a: 1, d: (x, y) => {
    const rr = Math.hypot(x - C, y - C); if (rr < r0 || rr >= r1) return 1e9;
    let ang = Math.atan2(y - C, x - C); if (ang < 0) ang += TAU_R;
    const kk = Math.round(ang / cel), k = kk % n, off = (ang - kk * cel) * rr; // deslocamento ao longo do anel, em unidades de desenho
    const col = Math.floor(off / passo + 1.5); if (col < 0 || col > 2) return 1e9;
    const lin = linhas - 1 - Math.floor((rr - r0) / passo);
    return escolha[k][lin][col] === '1' ? 0 : 1e9;
  } });
}
const TAU_R = Math.PI * 2;
function runeBandAntigo(cv, r0, r1, n, seed, w = 1.6) {
  const R = rng(seed);
  for (let k = 0; k < n; k++) {
    const a = k * Math.PI * 2 / n, da = (Math.PI * 2 / n) * 0.32;
    const pt = (u, v) => P(r0 + (r1 - r0) * v, a + da * (u * 2 - 1)); // u: largura, v: altura (0..1)
    const strokes = 2 + Math.floor(R() * 3);
    const nodes = [[0, 0], [0.5, 0], [1, 0], [0, 0.5], [0.5, 0.5], [1, 0.5], [0, 1], [0.5, 1], [1, 1]];
    for (let s = 0; s < strokes; s++) {
      const p = nodes[Math.floor(R() * 9)], q = nodes[Math.floor(R() * 9)];
      if (p === q) continue;
      cv.seg(pt(...p), pt(...q), w);
    }
    if (R() < 0.3) cv.disc(...pt(0.5, R() < 0.5 ? 0.15 : 0.85), 1.3);
  }
}

// ------------------------------------------------------------ anel de fora (runas entre dois aros)
function anel(seed) {
  const cv = new Canvas();
  cv.ring(124, 2.6); // aro de fora
  runeBand(cv, 100, 118, 18, seed);
  cv.ring(96, 1.8);
  // marquinhas como de relógio
  for (let i = 0; i < 16; i++) { const a = i * Math.PI * 2 / 16; cv.seg(P(92, a), P(84, a), 1.0); }
  cv.ring(80, 1.0, 0.6);
  return cv;
}

// ------------------------------------------------------------ símbolos do meio (raio útil ~76)
const TAU = Math.PI * 2;
const MOTIFS = {
  // arcano / evocação (Zoltraak): hexagrama com círculos nas pontas
  arcano(cv) {
    cv.ngon(3, 70, -Math.PI / 2, 2); cv.ngon(3, 70, Math.PI / 2, 2);
    cv.ring(36, 1.6); cv.ngon(6, 36, 0, 1.2, 0.8);
    for (let i = 0; i < 6; i++) { const [x, y] = P(70, -Math.PI / 2 + i * TAU / 6); cv.ringAt(x, y, 6, 1.4); cv.disc(x, y, 1.8); }
    cv.ring(14, 1.6); cv.disc(C, C, 4);
    runeBand(cv, 40, 56, 9, 901);
  },
  // fogo: triângulo para cima, labaredas em volta
  fogo(cv) {
    cv.ngon(3, 64, -Math.PI / 2, 2.4); cv.ngon(3, 40, Math.PI / 2, 1.4);
    for (let i = 0; i < 9; i++) {
      const a = -Math.PI / 2 + i * TAU / 9;
      const b = P(54, a - 0.12), tip = P(76, a + 0.08), c2 = P(54, a + 0.12), mid = P(66, a - 0.06);
      cv.poly([b, mid, tip, c2], 1.5, 1, false);
    }
    cv.disc(C, C + 6, 6); cv.poly([P(10, -Math.PI / 2 - 0.9), [C, C - 22], P(10, -Math.PI / 2 + 0.9)], 1.6, 1, false);
    cv.ring(22, 1.2, 0.8);
  },
  // gelo: floco de neve de seis pontas dentro de um hexágono
  gelo(cv) {
    cv.ngon(6, 72, 0, 1.6); cv.ngon(6, 30, Math.PI / 6, 1.2);
    for (let i = 0; i < 6; i++) {
      const a = i * TAU / 6;
      cv.seg(P(8, a), P(66, a), 2);
      for (const [r, l] of [[30, 12], [48, 10]]) {
        const base = P(r, a);
        cv.seg(base, P(r + l, a + 0.32), 1.3); cv.seg(base, P(r + l, a - 0.32), 1.3);
      }
      cv.disc(...P(66, a), 2.6);
    }
    cv.disc(C, C, 5);
  },
  // raio: estrela de quatro pontas e raios em zigue-zague
  raio(cv) {
    cv.star(4, 72, 18, -Math.PI / 2, 2.2); cv.star(4, 46, 14, -Math.PI / 4, 1.3, 0.8);
    for (let i = 0; i < 4; i++) {
      const a = Math.PI / 4 + i * TAU / 4;
      cv.poly([P(24, a), P(40, a + 0.22), P(46, a - 0.1), P(64, a + 0.15)], 1.6, 1, false);
    }
    cv.ring(10, 1.4); cv.disc(C, C, 3);
  },
  // sagrado: sol de doze raios e uma cruz
  sagrado(cv) {
    for (let i = 0; i < 24; i++) { const a = i * TAU / 24; cv.seg(P(40, a), P(i % 2 ? 58 : 72, a), i % 2 ? 1.0 : 1.8); }
    cv.ring(36, 1.8); cv.ring(30, 1.0);
    cv.seg([C, C - 24], [C, C + 24], 3); cv.seg([C - 16, C - 6], [C + 16, C - 6], 3);
  },
  // ender: estrela de oito pontas, pontinhos e um olho no meio
  ender(cv) {
    cv.star(8, 72, 42, 0, 1.6);
    for (let i = 0; i < 8; i++) cv.disc(...P(54, Math.PI / 8 + i * TAU / 8), 2.6);
    cv.arc(C, C + 14, 26, -Math.PI * 0.82, -Math.PI * 0.18, 1.8);
    cv.arc(C, C - 14, 26, Math.PI * 0.18, Math.PI * 0.82, 1.8);
    cv.ring(8, 1.8); cv.disc(C, C, 3.5);
  },
  // sangue: gota no meio e um anel de espinhos
  sangue(cv) {
    cv.ring(56, 1.6);
    for (let i = 0; i < 20; i++) { const a = i * TAU / 20; cv.poly([P(56, a - 0.08), P(70, a + 0.04), P(56, a + 0.12)], 1.3, 1, false); }
    cv.arc(C, C + 8, 16, -0.25, Math.PI + 0.25, 2.2, 1, 30);
    cv.seg(P(16, -0.25).map((v, k) => k ? v + 8 : v), [C, C - 28], 2.2);
    cv.seg(P(16, Math.PI + 0.25).map((v, k) => k ? v + 8 : v), [C, C - 28], 2.2);
    runeBand(cv, 32, 48, 8, 77);
  },
  // natureza: flor de seis pétalas com folhinhas
  natureza(cv) {
    for (let i = 0; i < 6; i++) {
      const a = i * TAU / 6;
      const [cx, cy] = P(34, a);
      // pétala: dois arcos
      const n = [Math.cos(a + Math.PI / 2), Math.sin(a + Math.PI / 2)];
      cv.arc(cx + n[0] * 14, cy + n[1] * 14, 38, a + Math.PI / 2 + 0.95, a + Math.PI / 2 + 2.2, 1.6, 1, 20);
      cv.arc(cx - n[0] * 14, cy - n[1] * 14, 38, a - Math.PI / 2 - 2.2, a - Math.PI / 2 - 0.95, 1.6, 1, 20);
      const l = P(66, a + Math.PI / 6);
      cv.ringAt(l[0], l[1], 4, 1.2); cv.seg(P(56, a + Math.PI / 6), l, 1.1);
    }
    cv.ring(12, 1.6); cv.disc(C, C, 4);
  },
  // eldritch: três braços em espiral
  eldritch(cv) {
    for (let k = 0; k < 3; k++) {
      const pts = [];
      for (let t = 0; t <= 1; t += 0.04) { const a = k * TAU / 3 + t * 4.2; pts.push(P(10 + t * 62, a)); }
      cv.poly(pts, 2 - 0.6, 1, false);
      for (let t = 0.3; t < 1; t += 0.23) { const a = k * TAU / 3 + t * 4.2; cv.disc(...P(10 + t * 62, a), 1.2 + t * 1.6); }
    }
    cv.ring(70, 1.0, 0.7); cv.ring(8, 1.6);
  },
};

// ------------------------------------------------------------ PNG
const CRC = (() => { const t = []; for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; } return t; })();
const crc32 = (b) => { let c = 0xffffffff; for (const x of b) c = CRC[(c ^ x) & 0xff] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; };
const chunk = (t, d) => { const l = Buffer.alloc(4); l.writeUInt32BE(d.length); const td = Buffer.concat([Buffer.from(t), d]); const c = Buffer.alloc(4); c.writeUInt32BE(crc32(td)); return Buffer.concat([l, td, c]); };
function png(rgba) {
  const raw = Buffer.alloc((R * 4 + 1) * R);
  for (let y = 0; y < R; y++) rgba.copy(raw, y * (R * 4 + 1) + 1, y * R * 4, (y + 1) * R * 4);
  const h = Buffer.alloc(13); h.writeUInt32BE(R, 0); h.writeUInt32BE(R, 4); h[8] = 8; h[9] = 6;
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', h), chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

for (let i = 0; i < 3; i++) { fs.writeFileSync(path.join(OUT, `anel_${i}.png`), png(anel(1000 + i * 37).render())); console.log('anel', i); }
for (const [nome, f] of Object.entries(MOTIFS)) { const cv = new Canvas(); f(cv); fs.writeFileSync(path.join(OUT, `${nome}.png`), png(cv.render())); console.log(nome); }

// ------------------------------------------------------------ folha de prévia (fundo escuro, cores das escolas)
if (process.argv[2]) {
  const cores = { arcano: [0.85, 0.75, 1], fogo: [1, 0.55, 0.2], gelo: [0.55, 0.9, 1], raio: [1, 0.95, 0.5], sagrado: [1, 0.85, 0.45],
    ender: [0.8, 0.4, 1], sangue: [1, 0.2, 0.25], natureza: [0.5, 1, 0.45], eldritch: [0.3, 0.9, 0.8] };
  const nomes = Object.keys(MOTIFS), cols = 3, rows = 3, W = S * cols, H = S * rows;
  const sheet = Buffer.alloc(W * H * 4);
  for (let i = 0; i < W * H; i++) { sheet[i * 4] = 14; sheet[i * 4 + 1] = 12; sheet[i * 4 + 2] = 22; sheet[i * 4 + 3] = 255; }
  const ring = anel(1000).render();
  nomes.forEach((nome, k) => {
    const cv = new Canvas(); MOTIFS[nome](cv); const m = cv.render(); const c = cores[nome];
    const ox = (k % cols) * S, oy = Math.floor(k / cols) * S;
    for (let y = 0; y < S; y++) for (let x = 0; x < S; x++) {
      const q = (Math.floor(y / K) * R + Math.floor(x / K)) * 4, a = Math.min(1, (ring[q + 3] + m[q + 3]) / 255);
      const i = ((oy + y) * W + ox + x) * 4;
      for (let ch = 0; ch < 3; ch++) sheet[i + ch] = Math.min(255, sheet[i + ch] + a * 255 * c[ch]);
    }
  });
  const raw = Buffer.alloc((W * 4 + 1) * H);
  for (let y = 0; y < H; y++) sheet.copy(raw, y * (W * 4 + 1) + 1, y * W * 4, (y + 1) * W * 4);
  const h = Buffer.alloc(13); h.writeUInt32BE(W, 0); h.writeUInt32BE(H, 4); h[8] = 8; h[9] = 6;
  fs.writeFileSync(process.argv[2], Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', h), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]));
}
