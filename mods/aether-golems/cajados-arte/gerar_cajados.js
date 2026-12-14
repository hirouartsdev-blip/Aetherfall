// Gera cajados no formato do Blockbench (.bbmodel, "Modelo genérico"), com textura pixel-art, partes que brilham e
// animação (a fita/cordinha balança, o cristal flutua). Também exporta .obj/.mtl para renderizar a prévia no Blender.
//
// Uso: node gerar_cajados.js   (gera tudo na pasta "saida")
//
// Unidades: pixels do Minecraft (16 = 1 bloco). Rotação dos cubos igual à do Blockbench (three.js, ordem ZYX:
// aplica X, depois Y, depois Z).
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');
const crypto = require('crypto');

const OUT = path.join(__dirname, 'saida');
fs.mkdirSync(OUT, { recursive: true });

// ------------------------------------------------------------------ aleatório com semente
function rng(seed) {
  let s = seed >>> 0;
  return () => { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; };
}

// ------------------------------------------------------------------ textura (atlas 128x128, quadros 16x16)
const TEX = 128, CELL = 16;
// cada material: quadro no atlas, gerador de pixel, brilha?
const MATS = {};
let nextCell = 0;
function mat(name, glow, painter) {
  const i = nextCell++;
  MATS[name] = { name, glow, cx: (i % (TEX / CELL)) * CELL, cy: Math.floor(i / (TEX / CELL)) * CELL, painter };
}
const hex = (h) => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16)];
const pick = (pal, t) => hex(pal[Math.max(0, Math.min(pal.length - 1, Math.floor(t * pal.length)))]);

// madeira velha: veios verticais, nós escuros
function woodPainter(pal, seed) {
  return (x, y) => {
    const r = rng(seed + x * 131 + y * 7)();
    const grain = Math.sin(x * 1.9 + Math.sin(y * 0.45 + x) * 1.3) * 0.5 + 0.5;
    let t = 0.25 + grain * 0.5 + (r - 0.5) * 0.25;
    if ((x * 7 + y * 3) % 23 === 0) t -= 0.35; // risquinho escuro
    const kx = 10, ky = 6, d = Math.hypot(x - kx, (y - ky) * 0.8);
    if (d < 2.2) t = 0.05 + d * 0.08; // nó
    return pick(pal, Math.max(0, Math.min(0.999, t)));
  };
}
const WOOD = ['#2b1d14', '#3a281c', '#4a3425', '#5b4230', '#6b513c', '#7d6350'];
const WOOD_DARK = ['#2a190e', '#3a2414', '#4a2f1b', '#5b3b23', '#6c472b'];
mat('madeira', false, woodPainter(WOOD, 11));
mat('madeira_escura', false, woodPainter(WOOD_DARK, 23));
// tecido roxo enrolado: listras diagonais
function clothPainter(pal) {
  return (x, y) => {
    const band = (x + y * 2) % 6;
    return pick(pal, band < 1 ? 0.05 : band < 2 ? 0.3 : (0.55 + rng(x * 31 + y)() * 0.4));
  };
}
mat('fita_roxa', false, clothPainter(['#2a1550', '#3a1f6b', '#4c2b88', '#5e389f', '#7449b8']));
mat('fita_verde', false, clothPainter(['#1c3318', '#284a20', '#35612a', '#447836', '#578f45']));
// metal envelhecido
mat('metal', false, (x, y) => {
  const pal = ['#5d5a55', '#7b7770', '#9a958c', '#b8b2a6', '#d6cfc1'];
  const t = 0.3 + (y % 4 === 0 ? 0.5 : 0) + (rng(x * 17 + y * 5)() - 0.5) * 0.4;
  return pick(pal, Math.max(0, Math.min(0.999, t)));
});
// cristais (brilham): facetas com reflexo
function crystalPainter(pal) {
  return (x, y) => {
    let t = 0.35 + ((x + y) % 5) * 0.08 + (rng(x * 13 + y * 29)() - 0.5) * 0.2;
    if (x + y < 6 || (x === 3 && y < 10)) t = 0.95; // reflexo
    if (x > 12 || y > 12) t -= 0.25;
    return pick(pal, Math.max(0, Math.min(0.999, t)));
  };
}
mat('cristal_roxo', true, crystalPainter(['#4b2a8a', '#6a3fc0', '#8c5ee6', '#ae86ff', '#d0b5ff', '#f1e6ff']));
mat('cristal_ciano', true, crystalPainter(['#0f5a5c', '#18837f', '#26b3a6', '#52dccb', '#9df5e8', '#e6fffb']));
mat('gema_vermelha', true, crystalPainter(['#5e0b14', '#8c1420', '#bd2230', '#e3424b', '#ff8a8a', '#ffe0e0']));
// folha
mat('folha', false, (x, y) => {
  const pal = ['#2f5a1c', '#3f7524', '#53902e', '#6cab3a', '#8cc54d'];
  const vein = Math.abs(x - 8) < 1 ? 0.95 : 0;
  return pick(pal, vein || (0.2 + (rng(x * 7 + y * 41)() * 0.6)));
});
// cipó
mat('cipo', false, (x, y) => pick(['#2d4f1a', '#3c6a22', '#4f862c', '#64a036'], ((x + y) % 4) / 4 + 0.1));
// cogumelo
mat('cogumelo', false, (x, y) => {
  if ((x * 5 + y * 3) % 11 === 0) return hex('#f5e6c8'); // pintinhas
  return pick(['#8c2c12', '#b23d17', '#d4561f', '#ec7a35'], 0.2 + rng(x + y * 16)() * 0.7);
});
// cordinha
mat('corda', false, (x, y) => pick(['#4a3524', '#6b4f36', '#8a6a4b', '#a7885f'], ((y + (x % 2)) % 3) / 3 + 0.1));
// dente/osso
mat('osso', false, (x, y) => pick(['#a89c80', '#c7bc9f', '#e0d8bf', '#f3eedc'], 0.3 + rng(x * 3 + y * 9)() * 0.6));
// vidro do frasquinho (brilha) e líquido
mat('fita_azul', false, clothPainter(['#101a3a', '#18265a', '#223478', '#2e4494', '#4058b0']));
mat('fita_vermelha', false, clothPainter(['#3a0c10', '#561319', '#741b22', '#92262d', '#b0383c']));
mat('fita_branca', false, clothPainter(['#8f8a80', '#aaa59a', '#c4beb2', '#ddd7ca', '#f0ebdf']));
mat('fita_gelo', false, clothPainter(['#1d3c52', '#285470', '#356f8e', '#4a8cab', '#6eaac6']));
mat('fita_laranja', false, clothPainter(['#4a1d0a', '#6b2a0e', '#8e3a14', '#b04e1c', '#cf6a2c']));
mat('madeira_queimada', false, woodPainter(['#120c0a', '#1d1410', '#2a1d16', '#3a281d', '#4a3426'], 31));
mat('ouro', false, (x, y) => {
  const t = 0.3 + (y % 4 === 0 ? 0.5 : 0) + (rng(x * 19 + y * 7)() - 0.5) * 0.4;
  return pick(['#6b4a12', '#8f661a', '#b88a26', '#dcb045', '#f5d77a'], Math.max(0, Math.min(0.999, t)));
});
mat('teia', false, (x, y) => pick(['#b9bec9', '#d4d8e0', '#eceef2', '#ffffff'], 0.3 + rng(x * 5 + y * 11)() * 0.6));
mat('petala', false, (x, y) => pick(['#e6bccf', '#f1d2e0', '#f8e5ee', '#fdf3f7', '#ffffff'], Math.min(0.999, 0.25 + y / 22 + (rng(x * 3 + y)() - 0.5) * 0.2)));
mat('lua', true, crystalPainter(['#7d7a9a', '#a09dbc', '#c4c2dc', '#dfdef0', '#f2f1fb', '#ffffff']));
mat('pistilo', true, crystalPainter(['#7a4f05', '#a8700a', '#d39a16', '#f2c23a', '#ffe27a', '#fff6cf']));
mat('cristal_gelo', true, crystalPainter(['#2a5f7a', '#3f86a8', '#62acd0', '#93d2ee', '#c8ecfb', '#f4fdff']));
mat('brasa', true, crystalPainter(['#5a1200', '#8f2400', '#c84300', '#f07010', '#ffad40', '#ffe7a8']));
mat('madeira_clara', false, woodPainter(['#8a7556', '#a08b6a', '#b6a17f', '#c9b694', '#dccaa8'], 41));
mat('madeira_branca', false, woodPainter(['#b9b2a4', '#cbc4b6', '#dad4c7', '#e8e3d8', '#f4f1ea'], 53));
mat('fita_preta', false, clothPainter(['#0e0d12', '#18161e', '#22202b', '#2e2b39', '#3b3848']));
mat('pocao', true, crystalPainter(['#1a5c3a', '#24864f', '#35b56b', '#62e08f', '#b0ffcb', '#efffef']));

function buildAtlas(glowOnly) {
  const px = Buffer.alloc(TEX * TEX * 4, 0);
  for (const m of Object.values(MATS)) {
    for (let y = 0; y < CELL; y++) for (let x = 0; x < CELL; x++) {
      const i = ((m.cy + y) * TEX + (m.cx + x)) * 4;
      if (glowOnly && !m.glow) continue;
      const c = m.painter(x, y);
      px[i] = c[0]; px[i + 1] = c[1]; px[i + 2] = c[2]; px[i + 3] = 255;
    }
  }
  return px;
}

// PNG mínimo (RGBA 8 bits)
const CRC = (() => { const t = []; for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; } return t; })();
function crc32(buf) { let c = 0xffffffff; for (const b of buf) c = CRC[(c ^ b) & 0xff] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; }
function chunk(type, data) {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
  const td = Buffer.concat([Buffer.from(type), data]);
  const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(td));
  return Buffer.concat([len, td, crc]);
}
function png(w, h, rgba) {
  const raw = Buffer.alloc((w * 4 + 1) * h);
  for (let y = 0; y < h; y++) { raw[y * (w * 4 + 1)] = 0; rgba.copy(raw, y * (w * 4 + 1) + 1, y * w * 4, (y + 1) * w * 4); }
  const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(w, 0); ihdr.writeUInt32BE(h, 4); ihdr[8] = 8; ihdr[9] = 6;
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}

// ------------------------------------------------------------------ geometria
const rad = (d) => d * Math.PI / 180;
/** Altura final de todo cajado, em pixels: 30 ≈ a altura do jogador (1,8 bloco). */
const ALTURA = 30;
/** O galho sai mais grosso antes de encolher, para não virar palito. */
const THICK = 1.17; // 10% mais fino que antes (1,3)
// v' = Rz * Ry * Rx * v  (three.js 'ZYX': aplica X, depois Y, depois Z)
function rot(v, r) {
  let [x, y, z] = v;
  const [ax, ay, az] = r.map(rad);
  [y, z] = [y * Math.cos(ax) - z * Math.sin(ax), y * Math.sin(ax) + z * Math.cos(ax)];
  [x, z] = [x * Math.cos(ay) + z * Math.sin(ay), -x * Math.sin(ay) + z * Math.cos(ay)];
  [x, y] = [x * Math.cos(az) - y * Math.sin(az), x * Math.sin(az) + y * Math.cos(az)];
  return [x, y, z];
}
const add = (a, b) => [a[0] + b[0], a[1] + b[1], a[2] + b[2]];
const r2 = (v) => Math.round(v * 100) / 100;

class Staff {
  constructor(name) { this.name = name; this.cubes = []; this.groups = { raiz: { origin: [0, 0, 0], children: [] } }; this.anims = []; }
  group(name, origin, parent = 'raiz') { this.groups[name] = { origin, children: [], parent }; this.groups[parent].children.push({ group: name }); return name; }
  cube(name, from, size, mat, { origin, rotation = [0, 0, 0], group = 'raiz', inflate = 0 } = {}) {
    const c = { name, from, to: add(from, size), origin: origin || add(from, size.map((s) => s / 2)), rotation, mat, inflate, uuid: crypto.randomUUID() };
    this.cubes.push(c);
    this.groups[group].children.push({ cube: c });
    return c;
  }
  /**
   * Galho: uma corrente de segmentos que vai girando aos poucos (aspecto torto de galho velho).
   * steps: [{len, w, rx, rz}] com a inclinação acumulada de cada segmento.
   */
  branch(name, start, steps, matName, opts = {}) {
    let p = start;
    const ends = [];
    steps.forEach((s, i) => {
      const w = s.w * THICK, d = (s.d ?? s.w) * THICK;
      const rotation = [s.rx || 0, s.ry || 0, s.rz || 0];
      this.cube(`${name}_${i}`, [p[0] - w / 2, p[1] - 0.3, p[2] - d / 2], [w, s.len + 0.6, d], s.mat || matName, { origin: p, rotation, group: opts.group });
      p = add(p, rot([0, s.len, 0], rotation));
      ends.push(p);
    });
    return ends;
  }
}

// ------------------------------------------------------------------ receita comum (todos os cajados da família)
// Mesma proporção e construção em todos: pé fino com ponteira de metal, galho velho em S engrossando até a cabeça
// (por onde a magia sai), duas faixas de pano com anéis de metal (pegada embaixo e uma no alto) e um pingente que
// balança pendurado na faixa de cima. O que muda de um cajado para o outro é o tema: a cabeça, a cor do pano e os enfeites.

/** Galho da família: fino no pé, engrossando para cima, ondulando em S. {@code wave}: quanto ondula; {@code twist}: torção. */
function hasteFamilia(st, R, { segs = 11, wave = 1, twist = 6, mat = 'madeira', tip = 'metal' } = {}) {
  const steps = [];
  for (let i = 0; i < segs; i++) {
    const rx = wave * 9 * Math.sin(i * 0.55 + 0.4) + (R() - 0.5) * 5 * wave;
    const rz = wave * 13 * Math.sin(i * 0.42 - 0.9) + (R() - 0.5) * 6 * wave;
    steps.push({ len: 4, w: r2(1.5 + i * 0.12), ry: i * twist, rx: r2(rx), rz: r2(rz) });
  }
  const shaft = st.branch('haste', [0, 0, 0], steps, mat);
  st.cube('ponteira', [-1.0 * THICK, -0.6, -1.0 * THICK], [2.0 * THICK, 1.6, 2.0 * THICK], tip);
  return { steps, shaft, base: (i) => (i === 0 ? [0, 0, 0] : shaft[i - 1]) };
}

/** Faixa de pano enrolada nos segmentos idx..idx+n-1, com um anel de metal em cada borda. */
function faixaFamilia(st, h, name, idx, n, mat, ringMat = 'metal') {
  const { steps, base } = h;
  for (let k = 0; k < n; k++) {
    const s = steps[idx + k], b = base(idx + k), w = s.w * THICK + 0.6;
    st.cube(`${name}_${k}`, [b[0] - w / 2, b[1] + 0.2, b[2] - w / 2], [w, 3.6, w], mat, { origin: b, rotation: [s.rx, s.ry || 0, s.rz] });
  }
  for (const [i, nm] of [[idx, 'a'], [idx + n, 'b']]) {
    const j = Math.min(i, steps.length - 1), b = base(i), w = steps[j].w * THICK + 1.0;
    st.cube(`${name}_anel_${nm}`, [b[0] - w / 2, b[1] - 0.6, b[2] - w / 2], [w, 1.2, w], ringMat, { origin: b, rotation: [steps[j].rx, steps[j].ry || 0, steps[j].rz] });
  }
}

// ------------------------------------------------------------------ cajado 1: galho velho, fitas roxas, pingente vermelho
function cajadoFrieren() {
  const st = new Staff('cajado_galho_velho');
  const R = rng(7);
  // haste: fina no pé (apoio no chão) e engrossando para cima, até a cabeça grossa por onde ela mira
  const h = hasteFamilia(st, R, { wave: 0.7 });
  const { steps, shaft } = h;
  const rx = steps[steps.length - 1].rx, rz = steps[steps.length - 1].rz;
  // cabeça: engrossa e curva para a frente (cabo de bengala grosso, de galho)
  const top = shaft[shaft.length - 1];
  const head = st.branch('cabeca', top, [
    { len: 3, w: 3.2, rx: r2(rx + 8), rz: r2(rz) },
    { len: 3, w: 3.6, rx: r2(rx + 25), rz: r2(rz - 4) },
    { len: 3, w: 3.5, rx: r2(rx + 55), rz: r2(rz - 6) },
    { len: 2.6, w: 3.0, rx: r2(rx + 90), rz: r2(rz - 6) },
    { len: 2.2, w: 2.4, rx: r2(rx + 125), rz: r2(rz - 4), mat: 'madeira_escura' },
  ], 'madeira');
  // galhinho seco saindo do lado
  st.branch('graveto', add(shaft[8], [0.8, 0, 0]), [
    { len: 2.5, w: 0.8, rz: -40 }, { len: 2, w: 0.6, rz: -25, rx: 10 },
  ], 'madeira_escura');
  // faixas de pano roxo enroladas (como no cajado da Fern)
  faixaFamilia(st, h, 'pano_alto', 7, 2, 'fita_roxa');
  faixaFamilia(st, h, 'pano_baixo', 1, 2, 'fita_roxa');
  // fita solta que balança, com a gema vermelha na ponta (grupo animado)
  const at = shaft[8];
  const g = st.group('fita_solta', [at[0] + 1.7 * THICK, at[1] + 2.2, at[2] + 0.4]);
  const o = st.groups[g].origin;
  st.cube('no_da_fita', [o[0] - 0.9, o[1] - 0.9, o[2] - 0.7], [1.8, 1.8, 1.4], 'fita_roxa', { group: g, origin: o, rotation: [0, 0, 45] });
  st.cube('fita_cauda_a', [o[0] - 0.6, o[1] - 9, o[2] - 0.2], [1.2, 9, 0.4], 'fita_roxa', { group: g, origin: o, rotation: [0, 12, 4] });
  st.cube('fita_cauda_a2', [o[0] - 0.5, o[1] - 14, o[2] - 0.2], [1.0, 5.4, 0.4], 'fita_roxa', { group: g, origin: [o[0], o[1] - 8.8, o[2]], rotation: [0, 20, -5] });
  st.cube('fita_cauda_b', [o[0] - 0.5, o[1] - 6.5, o[2] - 0.2], [1.0, 6.5, 0.4], 'fita_roxa', { group: g, origin: o, rotation: [0, -25, -14] });
  st.cube('capinha', [o[0] - 0.6, o[1] - 14.9, o[2] - 0.6], [1.2, 0.9, 1.2], 'metal', { group: g, origin: [o[0], o[1] - 14, o[2]], rotation: [0, 20, -5] });
  st.cube('gema', [o[0] - 1.1, o[1] - 17, o[2] - 1.1], [2.2, 2.2, 2.2], 'gema_vermelha', { group: g, origin: [o[0], o[1] - 15.9, o[2]], rotation: [0, 20, 45] });
  // cristal roxo no oco da curva da cabeça, preso por uma garrinha de metal
  const hc = [(head[1][0] + head[4][0]) / 2, (head[1][1] + head[4][1]) / 2 - 0.4, (head[1][2] + head[4][2]) / 2];
  st.cube('cristal_cabeca', [hc[0] - 1.1, hc[1] - 1.6, hc[2] - 1.1], [2.2, 3.2, 2.2], 'cristal_roxo', { origin: hc, rotation: [20, 45, 10] });
  st.cube('cristal_garra', [hc[0] - 1.4, hc[1] + 1.2, hc[2] - 1.4], [2.8, 0.8, 2.8], 'metal', { origin: hc, rotation: [20, 45, 10] });
  // nós do galho: calombos escuros nas emendas (mais na parte de cima, que é mais grossa)
  [4, 7, 9].forEach((i, k) => {
    const b = shaft[i], a = k * 140 + 30, r = steps[i].w * THICK * 0.45;
    const off = [Math.sin(rad(a)) * r, 0, Math.cos(rad(a)) * r];
    st.cube(`no_${k}`, add(b, add(off, [-0.9, -0.9, -0.9])), [1.8, 1.8, 1.8], 'madeira_escura', { origin: add(b, off), rotation: [0, a, 0] });
  });
  st.anims.push({
    name: 'balanco', length: 2.4,
    tracks: [{ group: g, channel: 'rotation', keys: [[0, [0, 0, -9]], [0.6, [5, 0, 0]], [1.2, [0, 0, 9]], [1.8, [-5, 0, 0]], [2.4, [0, 0, -9]]] }],
  });
  return st;
}

// ------------------------------------------------------------------ cajado 2: galho druida, cristal flutuando, amuletos
function cajadoDruida() {
  const st = new Staff('cajado_druida_cristal');
  const R = rng(42);
  const h = hasteFamilia(st, R, { segs: 10, wave: 0.9, twist: 14 }); // o do druida é mais retorcido
  const { steps, shaft } = h;
  faixaFamilia(st, h, 'pano_baixo', 1, 2, 'fita_verde');
  faixaFamilia(st, h, 'pano_alto', 6, 2, 'fita_verde');
  const top = shaft[shaft.length - 1];
  // três garras de galho que abraçam o cristal
  const claws = [];
  for (let k = 0; k < 3; k++) {
    const a = k * 120 + 15;
    const sx = Math.sin(rad(a)), sz = Math.cos(rad(a));
    claws.push(st.branch(`garra_${k}`, top, [
      { len: 3, w: 1.7, rx: r2(32 * sz), rz: r2(-32 * sx) },
      { len: 3.5, w: 1.4, rx: r2(14 * sz), rz: r2(-14 * sx) },
      { len: 3.2, w: 1.1, rx: r2(-14 * sz), rz: r2(14 * sx) },
      { len: 2.4, w: 0.8, rx: r2(-38 * sz), rz: r2(38 * sx), mat: 'madeira_escura' },
      { len: 1.2, w: 0.5, rx: r2(-60 * sz), rz: r2(60 * sx), mat: 'madeira_escura' },
    ], 'madeira'));
  }
  // cristal ciano flutuando no meio das garras (grupo animado: sobe, desce e gira)
  const c = add(top, [0, 9, 0]);
  const gc = st.group('cristal', c);
  st.cube('cristal_meio', [c[0] - 1.4, c[1] - 2.6, c[2] - 1.4], [2.8, 5.2, 2.8], 'cristal_ciano', { group: gc, origin: c, rotation: [0, 45, 0] });
  st.cube('cristal_ponta_cima', [c[0] - 0.9, c[1] + 2.2, c[2] - 0.9], [1.8, 1.8, 1.8], 'cristal_ciano', { group: gc, origin: [c[0], c[1] + 2.6, c[2]], rotation: [45, 45, 0] });
  st.cube('cristal_ponta_baixo', [c[0] - 0.9, c[1] - 4, c[2] - 0.9], [1.8, 1.8, 1.8], 'cristal_ciano', { group: gc, origin: [c[0], c[1] - 2.6, c[2]], rotation: [45, 45, 0] });
  st.cube('cristal_lasca', [c[0] + 1.2, c[1] - 1, c[2] - 0.5], [1, 2.4, 1], 'cristal_roxo', { group: gc, origin: [c[0] + 1.2, c[1], c[2]], rotation: [0, 20, -25] });
  // folhas saindo das garras
  claws.forEach((cl, k) => {
    const p = cl[1];
    st.cube(`folha_${k}`, [p[0] - 0.2, p[1] - 0.6, p[2]], [0.3, 1.4, 2.4], 'folha', { origin: p, rotation: [0, k * 120 + 60, 25] });
    st.cube(`folha_${k}b`, [p[0] - 0.2, p[1] - 1.8, p[2]], [0.3, 1.2, 2], 'folha', { origin: p, rotation: [0, k * 120 + 100, -30] });
  });
  // cipó enrolando a haste (espiral de pedacinhos)
  for (let i = 0; i < 18; i++) {
    const seg = Math.floor(i / 2.2) + 2;
    if (seg >= shaft.length) break;
    const b = shaft[seg - 1], a = i * 70;
    const off = [Math.sin(rad(a)) * 1.25 * THICK, (i % 2) * 1.8, Math.cos(rad(a)) * 1.25 * THICK];
    st.cube(`cipo_${i}`, add(b, add(off, [-0.3, 0, -0.3])), [0.6, 2.0, 0.6], 'cipo', { origin: add(b, off), rotation: [0, a, 62] });
    if (i % 4 === 1) st.cube(`folhinha_${i}`, add(b, add(off, [0, 0.4, -0.6])), [0.2, 1.0, 1.4], 'folha', { origin: add(b, off), rotation: [0, a + 90, 20] });
  }
  // cogumelos laranja no lado da haste
  [[3, 1.4, 0], [4, 1.3, 70], [2, 1.2, 200]].forEach(([i, s, a], k) => {
    const b = shaft[i];
    const o = add(b, [Math.sin(rad(a)) * 1.2 * THICK, 0, Math.cos(rad(a)) * 1.2 * THICK]);
    st.cube(`cogumelo_${k}`, [o[0] - s, o[1], o[2] - s * 0.7], [s * 2, 0.7, s * 1.4], 'cogumelo', { origin: o, rotation: [0, a, -12] });
  });
  // tira de couro/corda amarrada e a cordinha com amuletos que balança
  const tie = shaft[6]; // os amuletos pendem da faixa de cima, como a fita do cajado roxo
  const ga = st.group('amuletos', [tie[0] + 1.6 * THICK, tie[1] + 0.6, tie[2]]);
  const o = st.groups[ga].origin;
  st.cube('cordinha_1', [o[0] - 0.15, o[1] - 7, o[2] - 0.15], [0.3, 7, 0.3], 'corda', { group: ga, origin: o });
  st.cube('dente', [o[0] - 0.5, o[1] - 9.6, o[2] - 0.4], [1, 2.6, 0.8], 'osso', { group: ga, origin: [o[0], o[1] - 7, o[2]], rotation: [0, 0, 12] });
  st.cube('cordinha_2', [o[0] + 0.8, o[1] - 4.5, o[2] - 0.15], [0.3, 4.5, 0.3], 'corda', { group: ga, origin: [o[0] + 0.3, o[1], o[2]], rotation: [0, 0, 18] });
  st.cube('frasco', [o[0] + 1.5, o[1] - 7.2, o[2] - 0.6], [1.2, 2.2, 1.2], 'pocao', { group: ga, origin: [o[0] + 2, o[1] - 5, o[2]] });
  st.cube('frasco_rolha', [o[0] + 1.7, o[1] - 5.2, o[2] - 0.4], [0.8, 0.6, 0.8], 'madeira', { group: ga, origin: [o[0] + 2, o[1] - 5, o[2]] });
  st.cube('conta', [o[0] - 0.4, o[1] - 3.2, o[2] - 0.4], [0.8, 0.8, 0.8], 'cristal_roxo', { group: ga, origin: o });
  st.anims.push({
    name: 'balanco', length: 3,
    tracks: [
      { group: ga, channel: 'rotation', keys: [[0, [0, 0, -10]], [0.75, [6, 0, 0]], [1.5, [0, 0, 10]], [2.25, [-6, 0, 0]], [3, [0, 0, -10]]] },
      { group: gc, channel: 'position', keys: [[0, [0, 0, 0]], [1.5, [0, 0.8, 0]], [3, [0, 0, 0]]] },
      { group: gc, channel: 'rotation', keys: [[0, [0, 0, 0]], [3, [0, 360, 0]]] },
    ],
  });
  return st;
}

// ------------------------------------------------------------------ peças comuns dos cajados novos

/** Um fio fino de a até b (teia, corda esticada): um cubo comprido alinhado à direção. */
function fio(st, name, a, b, w, matName, group) {
  const d = [b[0] - a[0], b[1] - a[1], b[2] - a[2]];
  const L = Math.hypot(...d);
  const n = d.map((v) => v / L);
  const rx = Math.asin(Math.max(-1, Math.min(1, n[2]))) * 180 / Math.PI;
  const rz = Math.atan2(-n[0], n[1]) * 180 / Math.PI;
  st.cube(name, [a[0] - w / 2, a[1], a[2] - w / 2], [w, L, w], matName, { origin: a, rotation: [r2(rx), 0, r2(rz)], group });
}

/** Pingente da família: cordinha pendurada na faixa de cima, com capinha de metal e uma pedra que brilha (balança). */
function pingenteFamilia(st, h, idx, gemMat, cordMat = 'corda', len = 7) {
  const b = h.base(idx), w = h.steps[idx].w * THICK;
  const g = st.group('pingente', [b[0] + w / 2 + 0.6, b[1] + 1.2, b[2]]);
  const o = st.groups[g].origin;
  st.cube('pingente_no', [o[0] - 0.6, o[1] - 0.6, o[2] - 0.6], [1.2, 1.2, 1.2], cordMat, { group: g, origin: o, rotation: [0, 0, 45] });
  st.cube('pingente_cordinha', [o[0] - 0.15, o[1] - len, o[2] - 0.15], [0.3, len, 0.3], cordMat, { group: g, origin: o });
  st.cube('pingente_capa', [o[0] - 0.6, o[1] - len - 0.6, o[2] - 0.6], [1.2, 0.8, 1.2], 'metal', { group: g, origin: o });
  st.cube('pingente_pedra', [o[0] - 0.9, o[1] - len - 2.6, o[2] - 0.9], [1.8, 2.2, 1.8], gemMat, { group: g, origin: [o[0], o[1] - len - 1.5, o[2]], rotation: [0, 45, 0] });
  return { group: g, channel: 'rotation', keys: [[0, [0, 0, -9]], [0.6, [5, 0, 0]], [1.2, [0, 0, 9]], [1.8, [-5, 0, 0]], [2.4, [0, 0, -9]]] };
}

/** Faixas e pingente iguais em todos: pegada embaixo (segmentos 1-2), faixa no alto (7-8) e o pingente nela. */
function vestirFamilia(st, h, pano, gem, cord) {
  faixaFamilia(st, h, 'pano_baixo', 1, 2, pano);
  faixaFamilia(st, h, 'pano_alto', 7, 2, pano);
  return pingenteFamilia(st, h, 8, gem, cord);
}

// ------------------------------------------------------------------ saída: .bbmodel
const FACES = ['north', 'east', 'south', 'west', 'up', 'down'];
function faceSize(c, f) {
  const s = [c.to[0] - c.from[0], c.to[1] - c.from[1], c.to[2] - c.from[2]];
  if (f === 'north' || f === 'south') return [s[0], s[1]];
  if (f === 'east' || f === 'west') return [s[2], s[1]];
  return [s[0], s[2]];
}
function faceUV(c, f) {
  const m = MATS[c.mat];
  const [w, h] = faceSize(c, f);
  const fw = Math.max(1, Math.min(CELL, Math.round(w * 2))), fh = Math.max(1, Math.min(CELL, Math.round(h * 2)));
  // cada face pega um pedaço diferente do quadro do material (não fica tudo igual)
  const k = FACES.indexOf(f);
  if (false && c.align) {
    const [a, b] = f === 'north' || f === 'south' ? [c.from[0], c.from[1]] : f === 'east' || f === 'west' ? [c.from[2], c.from[1]] : [c.from[0], c.from[2]];
    const m16 = (v) => ((Math.round(v * 2) % CELL) + CELL) % CELL;
    const ax = Math.min(CELL - fw, m16(a)), ay = Math.min(CELL - fh, m16(-b - h));
    return [m.cx + ax, m.cy + ay, m.cx + ax + fw, m.cy + ay + fh];
  }
  const ox = Math.min(CELL - fw, (k * 5) % CELL), oy = Math.min(CELL - fh, (k * 3) % CELL);
  return [m.cx + ox, m.cy + oy, m.cx + ox + fw, m.cy + oy + fh];
}

function toBBModel(st, texB64) {
  const elements = st.cubes.map((c) => ({
    name: c.name, box_uv: false, rescale: false, locked: false, render_order: 'default', allow_mirror_modeling: true,
    from: c.from.map(r2), to: c.to.map(r2), autouv: 0, color: c.mat.length % 8, inflate: c.inflate,
    origin: c.origin.map(r2), rotation: c.rotation.map(r2),
    faces: Object.fromEntries(FACES.map((f) => [f, { uv: faceUV(c, f), texture: 0 }])),
    type: 'cube', uuid: c.uuid,
  }));
  const groupUUID = {};
  const outline = (name) => {
    const g = st.groups[name];
    groupUUID[name] = groupUUID[name] || crypto.randomUUID();
    return {
      name, origin: g.origin.map(r2), color: 0, uuid: groupUUID[name], export: true, isOpen: true, locked: false, visibility: true, autouv: 0,
      children: g.children.map((ch) => ch.cube ? ch.cube.uuid : outline(ch.group)),
    };
  };
  const root = outline('raiz');
  const animations = st.anims.map((a) => ({
    uuid: crypto.randomUUID(), name: a.name, loop: 'loop', override: false, length: a.length, snapping: 24, selected: false,
    anim_time_update: '', blend_weight: '', start_delay: '', loop_delay: '',
    animators: Object.fromEntries(Object.entries(a.tracks.reduce((acc, t) => { (acc[t.group] = acc[t.group] || []).push(t); return acc; }, {}))
      .map(([gname, tracks]) => [groupUUID[gname], {
        name: gname, type: 'bone',
        keyframes: tracks.flatMap((t) => t.keys.map(([time, v]) => ({
          channel: t.channel, data_points: [{ x: v[0], y: v[1], z: v[2] }], uuid: crypto.randomUUID(), time, color: -1, interpolation: 'catmullrom',
        }))),
      }])),
  }));
  return {
    meta: { format_version: '4.10', model_format: 'free', box_uv: false },
    name: st.name, model_identifier: st.name, visible_box: [1, 1, 0], variable_placeholders: '', variable_placeholder_buttons: [],
    timeline_setups: [], unhandled_root_fields: {},
    resolution: { width: TEX, height: TEX },
    elements, outliner: [root],
    textures: [{
      path: '', name: `${st.name}.png`, folder: 'block', namespace: '', id: '0', width: TEX, height: TEX, uv_width: TEX, uv_height: TEX,
      particle: false, use_as_default: false, layers_enabled: false, sync_to_project: '', render_mode: 'default', render_sides: 'auto',
      frame_time: 1, frame_order_type: 'loop', frame_order: '', frame_interpolate: false, visible: true, internal: true, saved: false,
      uuid: crypto.randomUUID(), relative_path: '', source: 'data:image/png;base64,' + texB64,
    }],
    animations,
  };
}

// ------------------------------------------------------------------ saída: .obj/.mtl (prévia no Blender)
function toOBJ(st) {
  const v = [], vt = [], lines = [`mtllib ${st.name}.mtl`];
  let vi = 1, ti = 1;
  const corners = (c) => {
    const [x0, y0, z0] = c.from, [x1, y1, z1] = c.to;
    const P = (x, y, z) => add(rot([x - c.origin[0], y - c.origin[1], z - c.origin[2]], c.rotation), c.origin);
    return {
      north: [P(x1, y0, z0), P(x0, y0, z0), P(x0, y1, z0), P(x1, y1, z0)],
      south: [P(x0, y0, z1), P(x1, y0, z1), P(x1, y1, z1), P(x0, y1, z1)],
      east: [P(x1, y0, z1), P(x1, y0, z0), P(x1, y1, z0), P(x1, y1, z1)],
      west: [P(x0, y0, z0), P(x0, y0, z1), P(x0, y1, z1), P(x0, y1, z0)],
      up: [P(x0, y1, z1), P(x1, y1, z1), P(x1, y1, z0), P(x0, y1, z0)],
      down: [P(x0, y0, z0), P(x1, y0, z0), P(x1, y0, z1), P(x0, y0, z1)],
    };
  };
  for (const c of st.cubes) {
    const q = corners(c);
    lines.push(`o ${c.name}`, `usemtl ${MATS[c.mat].glow ? 'brilho' : 'base'}`);
    for (const f of FACES) {
      const [u0, v0, u1, v1] = faceUV(c, f);
      const uv = [[u0, v1], [u1, v1], [u1, v0], [u0, v0]];
      const idx = [];
      for (let k = 0; k < 4; k++) {
        const p = q[f][k];
        // Blockbench Y para cima, 16 px = 1 bloco → Blender Z para cima, 1 bloco = 1 m
        v.push(`v ${(p[0] / 16).toFixed(4)} ${(p[1] / 16).toFixed(4)} ${(p[2] / 16).toFixed(4)}`); // Y para cima (o Blender converte)
        vt.push(`vt ${(uv[k][0] / TEX).toFixed(5)} ${(1 - uv[k][1] / TEX).toFixed(5)}`);
        idx.push(`${vi++}/${ti++}`);
      }
      lines.push(`f ${idx.join(' ')}`);
    }
  }
  return v.join('\n') + '\n' + vt.join('\n') + '\n' + lines.join('\n') + '\n';
}

/** Encolhe (ou estica) o cajado inteiro para ficar com ALTURA pixels, com o pé em y = 0. */
function fitHeight(st) {
  let lo = Infinity, hi = -Infinity;
  for (const c of st.cubes) {
    for (const x of [c.from[0], c.to[0]]) for (const y of [c.from[1], c.to[1]]) for (const z of [c.from[2], c.to[2]]) {
      const p = add(rot([x - c.origin[0], y - c.origin[1], z - c.origin[2]], c.rotation), c.origin);
      lo = Math.min(lo, p[1]); hi = Math.max(hi, p[1]);
    }
  }
  const k = st.voxel ? 1 : ALTURA / (hi - lo);
  const f = (v) => [v[0] * k, (v[1] - lo) * k, v[2] * k];
  for (const c of st.cubes) { c.from = f(c.from); c.to = f(c.to); c.origin = f(c.origin); }
  for (const g of Object.values(st.groups)) g.origin = f(g.origin);
  for (const a of st.anims) for (const t of a.tracks) if (t.channel === 'position') t.keys = t.keys.map(([time, v]) => [time, v.map((x) => x * k)]);
  console.log(`${st.name}: altura ${(hi - lo).toFixed(1)} px -> ${ALTURA} px (x${k.toFixed(2)})`);
  return st;
}

const atlas = png(TEX, TEX, buildAtlas(false));
const glow = png(TEX, TEX, buildAtlas(true));
for (const st of [cajadoFrieren(), cajadoDruida()].map(fitHeight)) {
  fs.writeFileSync(path.join(OUT, `${st.name}.png`), atlas);
  fs.writeFileSync(path.join(OUT, `${st.name}_glowmask.png`), glow);
  fs.writeFileSync(path.join(OUT, `${st.name}.bbmodel`), JSON.stringify(toBBModel(st, atlas.toString('base64'))));
  fs.writeFileSync(path.join(OUT, `${st.name}.obj`), toOBJ(st));
  fs.writeFileSync(path.join(OUT, `${st.name}.mtl`),
    `newmtl base\nmap_Kd ${st.name}.png\nnewmtl brilho\nmap_Kd ${st.name}.png\n`);
  console.log(`${st.name}: ${st.cubes.length} cubos, ${st.anims.length} animação`);
}
