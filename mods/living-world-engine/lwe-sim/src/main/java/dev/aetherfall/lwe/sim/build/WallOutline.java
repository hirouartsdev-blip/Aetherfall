package dev.aetherfall.lwe.sim.build;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Por onde passa a muralha de uma vila: não é um quadrado, é a borda de uma "mancha" em volta das casas (pedido do dono,
 * 2026-12-16: "pode ser todo torto, curvo; o que importa é proteger a cidade e o desenho ficar bom").
 *
 * <p>Como a mancha é feita:
 * <ol>
 *   <li>cada construção ganha uma folga em volta ({@code margin}), e a praça (círculo no centro) entra também;</li>
 *   <li>os vãos estreitos entre casas vizinhas são fechados (dilata e depois encolhe a mancha pelo mesmo tanto), então o
 *   muro faz curvas suaves e pega a casa que ficou mais de fora em vez de passar entre as casas;</li>
 *   <li>buracos dentro da mancha são preenchidos e só a maior parte fica.</li>
 * </ol>
 * A borda da mancha, em ordem e ligada lado a lado (4 vizinhos), é a linha do muro.
 */
public final class WallOutline {
    /** Um retângulo no chão: construção ou lote reservado. */
    public record Rect(int x, int z, int w, int d) {}

    /** A linha do muro (em ordem, fechada) e o que fica dentro. */
    public record Result(List<int[]> loop, Set<Long> inside, int minX, int minZ, int maxX, int maxZ) {
        public boolean isInside(int x, int z) { return inside.contains(key(x, z)); }
    }

    private WallOutline() {}

    public static long key(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }

    /**
     * @param rects   construções (e lotes reservados para crescer)
     * @param cx      centro da praça
     * @param plaza   raio da praça
     * @param margin  folga entre a casa e o muro
     * @param close   quanto os vãos entre casas são fechados (raio da dilatação/erosão)
     */
    public static Result of(List<Rect> rects, int cx, int cz, int plaza, int margin, int close) {
        int minX = cx - plaza, maxX = cx + plaza, minZ = cz - plaza, maxZ = cz + plaza;
        for (Rect r : rects) {
            minX = Math.min(minX, r.x); minZ = Math.min(minZ, r.z);
            maxX = Math.max(maxX, r.x + r.w - 1); maxZ = Math.max(maxZ, r.z + r.d - 1);
        }
        int pad = margin + close + 3;
        int ox = minX - pad, oz = minZ - pad, W = maxX - minX + 1 + 2 * pad, D = maxZ - minZ + 1 + 2 * pad;
        boolean[] g = new boolean[W * D];
        // 1. Folga em volta de cada construção (cantos arredondados) e a praça.
        for (Rect r : rects) {
            for (int x = r.x - margin; x < r.x + r.w + margin; x++) for (int z = r.z - margin; z < r.z + r.d + margin; z++) {
                int dx = x < r.x ? r.x - x : x >= r.x + r.w ? x - (r.x + r.w - 1) : 0;
                int dz = z < r.z ? r.z - z : z >= r.z + r.d ? z - (r.z + r.d - 1) : 0;
                if (dx * dx + dz * dz <= margin * margin) g[(x - ox) * D + (z - oz)] = true;
            }
        }
        for (int x = cx - plaza; x <= cx + plaza; x++) for (int z = cz - plaza; z <= cz + plaza; z++)
            if ((x - cx) * (x - cx) + (z - cz) * (z - cz) <= plaza * plaza) g[(x - ox) * D + (z - oz)] = true;
        // Corredor de cada construção até a praça: a mancha fica numa peça só e o muro faz a curva para pegar a casa que
        // ficou mais de fora, em vez de deixá-la sozinha.
        for (Rect r : rects) {
            double ax = r.x + r.w / 2.0, az = r.z + r.d / 2.0;
            int steps = (int) Math.ceil(Math.hypot(ax - cx, az - cz));
            int rad = Math.max(2, margin - 1);
            for (int k = 0; k <= steps; k++) {
                double t = steps == 0 ? 0 : k / (double) steps;
                int px = (int) Math.round(cx + (ax - cx) * t), pz = (int) Math.round(cz + (az - cz) * t);
                for (int dx = -rad; dx <= rad; dx++) for (int dz = -rad; dz <= rad; dz++)
                    if (dx * dx + dz * dz <= rad * rad) g[(px + dx - ox) * D + (pz + dz - oz)] = true;
            }
        }
        // 2. Fecha os vãos: dilata e encolhe (disco).
        g = morph(g, W, D, close, true);
        g = morph(g, W, D, close, false);
        // 3. Só a parte que tem a praça; buracos preenchidos (o que não alcança a borda pelo lado de fora).
        g = keepComponent(g, W, D, cx - ox, cz - oz);
        g = fillHoles(g, W, D);
        // 4. Sem muro estreito (pedido do dono, 2026-12-16): onde a mancha é fina demais (menos de 2·close de largura),
        //    ela engorda até ficar redonda. Encolhe e dilata de novo (tira os "pescoços") e junta com a mancha.
        boolean[] round = morph(morph(g, W, D, close, false), W, D, close + 2, true);
        for (int i = 0; i < g.length; i++) g[i] |= round[i];
        g = fillHoles(g, W, D);
        // 5. Borda lisa (pedido do dono, 2026-12-16: a linha tem que ser uma curva só, sem recortes nem "braços"): cada
        //    célula fica dentro se a maioria do disco de raio 4 em volta dela está dentro. Duas passadas.
        boolean[] must = new boolean[W * D];
        for (Rect r : rects) for (int x = r.x - 3; x < r.x + r.w + 3; x++) for (int z = r.z - 3; z < r.z + r.d + 3; z++) {
            int ix = x - ox, iz = z - oz;
            if (ix >= 0 && iz >= 0 && ix < W && iz < D) must[ix * D + iz] = true;
        }
        for (int pass = 0; pass < 2; pass++) g = majority(g, W, D, 4, must);
        g = keepComponent(g, W, D, cx - ox, cz - oz);
        g = fillHoles(g, W, D);
        List<int[]> loop = trace(g, W, D, ox, oz);
        Set<Long> inside = new HashSet<>();
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) if (g[x * D + z]) inside.add(key(x + ox, z + oz));
        return new Result(loop, inside, ox, oz, ox + W - 1, oz + D - 1);
    }

    /**
     * Lotes de construções futuras em volta das que já existem: cada tamanho {largura, fundo} vai para o lugar livre mais
     * perto do centro, a {@code gap} blocos das outras (casas e lotes já reservados).
     */
    public static List<Rect> futureLots(List<Rect> existing, int cx, int cz, List<int[]> sizes, int gap) {
        List<Rect> all = new ArrayList<>(existing), out = new ArrayList<>();
        for (int[] sz : sizes) {
            Rect best = null;
            double bestD = Double.MAX_VALUE;
            for (int r = 0; r <= 60 && best == null; r += 2) {
                for (int dx = -r; dx <= r; dx += 2) for (int dz = -r; dz <= r; dz += 2) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    Rect c = new Rect(cx + dx - sz[0] / 2, cz + dz - sz[1] / 2, sz[0], sz[1]);
                    boolean free = true;
                    for (Rect o : all) if (c.x < o.x + o.w + gap && o.x < c.x + c.w + gap && c.z < o.z + o.d + gap && o.z < c.z + c.d + gap) { free = false; break; }
                    if (!free) continue;
                    double d = Math.hypot(dx, dz);
                    if (d < bestD) { bestD = d; best = c; }
                }
            }
            if (best == null) continue;
            all.add(best);
            out.add(best);
        }
        return out;
    }

    /**
     * O que fica dentro de uma linha de muro já traçada (células {@code x<<32 | z}): tudo que não é alcançado de fora
     * sem atravessar a linha. A linha conta como dentro.
     */
    public static Set<Long> insideOf(List<Long> loop) {
        Set<Long> wall = new HashSet<>(loop);
        if (loop.isEmpty()) return wall;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long c : loop) {
            int x = (int) (c >> 32), z = (int) c;
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        minX--; minZ--; maxX++; maxZ++;
        Set<Long> outside = new HashSet<>();
        ArrayDeque<long[]> q = new ArrayDeque<>();
        q.add(new long[] {minX, minZ});
        outside.add(key(minX, minZ));
        int[][] n4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            long[] c = q.poll();
            for (int[] d : n4) {
                int nx = (int) c[0] + d[0], nz = (int) c[1] + d[1];
                if (nx < minX || nz < minZ || nx > maxX || nz > maxZ) continue;
                long k = key(nx, nz);
                if (wall.contains(k) || !outside.add(k)) continue;
                q.add(new long[] {nx, nz});
            }
        }
        Set<Long> in = new HashSet<>();
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            long k = key(x, z);
            if (!outside.contains(k)) in.add(k);
        }
        return in;
    }

    private static boolean[] majority(boolean[] g, int W, int D, int r, boolean[] must) {
        boolean[] out = new boolean[W * D];
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            int in = 0, all = 0;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                all++;
                int nx = x + dx, nz = z + dz;
                if (nx >= 0 && nz >= 0 && nx < W && nz < D && g[nx * D + nz]) in++;
            }
            out[x * D + z] = in * 2 > all;
        }
        // Nunca tira de dentro uma célula que já era construção (as casas ficam sempre dentro): só a borda muda.
        for (int i = 0; i < out.length; i++) out[i] |= must[i];
        return out;
    }

    private static boolean[] morph(boolean[] g, int W, int D, int r, boolean dilate) {
        boolean[] out = new boolean[W * D];
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            boolean v = !dilate;
            search:
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                int nx = x + dx, nz = z + dz;
                boolean cell = nx >= 0 && nz >= 0 && nx < W && nz < D && g[nx * D + nz];
                if (dilate && cell) { v = true; break search; }
                if (!dilate && !cell) { v = false; break search; }
            }
            out[x * D + z] = v;
        }
        return out;
    }

    private static boolean[] keepComponent(boolean[] g, int W, int D, int sx, int sz) {
        boolean[] out = new boolean[W * D];
        if (sx < 0 || sz < 0 || sx >= W || sz >= D || !g[sx * D + sz]) return g;
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {sx, sz});
        out[sx * D + sz] = true;
        int[][] n4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : n4) {
                int nx = c[0] + d[0], nz = c[1] + d[1];
                if (nx < 0 || nz < 0 || nx >= W || nz >= D || out[nx * D + nz] || !g[nx * D + nz]) continue;
                out[nx * D + nz] = true;
                q.add(new int[] {nx, nz});
            }
        }
        return out;
    }

    private static boolean[] fillHoles(boolean[] g, int W, int D) {
        boolean[] outside = new boolean[W * D];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) {
            if ((x == 0 || z == 0 || x == W - 1 || z == D - 1) && !g[x * D + z]) { outside[x * D + z] = true; q.add(new int[] {x, z}); }
        }
        int[][] n4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : n4) {
                int nx = c[0] + d[0], nz = c[1] + d[1];
                if (nx < 0 || nz < 0 || nx >= W || nz >= D || outside[nx * D + nz] || g[nx * D + nz]) continue;
                outside[nx * D + nz] = true;
                q.add(new int[] {nx, nz});
            }
        }
        boolean[] out = new boolean[W * D];
        for (int i = 0; i < out.length; i++) out[i] = !outside[i];
        return out;
    }

    /**
     * A borda da mancha em ordem: anda pelas arestas entre blocos de dentro e de fora com a mancha sempre à direita, e
     * guarda o bloco de dentro de cada aresta. Nas quinas para dentro, acrescenta o bloco do canto, para cada passo
     * andar 1 bloco para um dos 4 lados.
     */
    static List<int[]> trace(boolean[] g, int W, int D, int ox, int oz) {
        List<int[]> loop = new ArrayList<>();
        int sx = -1, sz = -1;
        outer:
        for (int z = 0; z < D; z++) for (int x = 0; x < W; x++) if (g[x * D + z]) { sx = x; sz = z; break outer; }
        if (sx < 0) return loop;
        // Começa na aresta de cima do primeiro bloco, indo para leste (a mancha fica ao sul = à direita).
        int vx = sx, vz = sz, hx = 1, hz = 0;
        List<int[]> cells = new ArrayList<>();
        for (int guard = 0; guard < 4 * W * D; guard++) {
            cells.add(new int[] {ar(vx, hx, -hz), ar(vz, hz, hx)});
            vx += hx; vz += hz;
            if (vx == sx && vz == sz && hx == 1 && hz == 0 && guard > 0) break;
            // Na nova quina: decide virar.
            int rx = -hz, rz = hx;
            boolean right = in(g, W, D, ar(vx, hx, rx), ar(vz, hz, rz));
            boolean left = in(g, W, D, ar(vx, hx, -rx), ar(vz, hz, -rz));
            if (!right) { int t = hx; hx = rx; hz = rz; if (t == 0) {} }            // vira à direita
            else if (left) { int nx = hz, nz = -hx; hx = nx; hz = nz; }             // vira à esquerda
            if (vx == sx && vz == sz && hx == 1 && hz == 0) break;
        }
        // Tira repetidos seguidos e preenche passos na diagonal com o bloco do canto que está dentro.
        for (int[] c : cells) {
            if (!loop.isEmpty()) {
                int[] p = loop.get(loop.size() - 1);
                if (p[0] == c[0] && p[1] == c[1]) continue;
                if (p[0] != c[0] && p[1] != c[1]) loop.add(in(g, W, D, p[0], c[1]) ? new int[] {p[0], c[1]} : new int[] {c[0], p[1]});
            }
            loop.add(c);
        }
        while (loop.size() > 1 && loop.get(0)[0] == loop.get(loop.size() - 1)[0] && loop.get(0)[1] == loop.get(loop.size() - 1)[1])
            loop.remove(loop.size() - 1);
        if (loop.size() > 1) {
            int[] a = loop.get(loop.size() - 1), b = loop.get(0);
            if (a[0] != b[0] && a[1] != b[1]) loop.add(in(g, W, D, a[0], b[1]) ? new int[] {a[0], b[1]} : new int[] {b[0], a[1]});
        }
        for (int[] c : loop) { c[0] += ox; c[1] += oz; }
        return loop;
    }

    /** Coordenada do bloco à frente e ao lado {@code side} de uma quina, indo na direção {@code h}. */
    private static int ar(int v, int h, int side) {
        return v + (h + side < 0 ? -1 : 0);
    }

    private static boolean in(boolean[] g, int W, int D, int x, int z) {
        return x >= 0 && z >= 0 && x < W && z < D && g[x * D + z];
    }
}
