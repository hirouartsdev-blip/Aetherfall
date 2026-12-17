package dev.aetherfall.lwe.build.wall;

import dev.aetherfall.lwe.combat.site.DefenseSite;
import dev.aetherfall.lwe.combat.site.GateInfo;
import dev.aetherfall.lwe.sim.combat.GateTactics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Desenho da muralha de uma vila: um retângulo em volta dela, seguindo o terreno, com passarela por dentro, escada de
 * bloco para subir (o pathfinding não usa escada de mão), torres nos cantos e um portão com grade que sobe e desce.
 *
 * <p>Quatro estilos (pedido do dono, 2026-12-16, com fotos de referência só de ideia):
 * <ul>
 *   <li>{@link Style#PALISADE}: paliçada de troncos dos Villagers (Aldeia e Vila);</li>
 *   <li>{@link Style#STONE}: muralha de pedra dos Villagers (Cidade e Capital), com ameias e musgo;</li>
 *   <li>{@link Style#PILLAGER}: troncos escuros com ponta de pedra;</li>
 *   <li>{@link Style#GOBLIN}: paliçada torta, de troncos misturados, pontas de osso e caveiras, estacas do lado de fora.</li>
 * </ul>
 *
 * <p>O desenho é só a lista de blocos, de baixo para cima, e os lugares que o combate usa ({@link DefenseSite}). Quem põe
 * os blocos no mundo é outro (a obra, bloco por bloco, com material do estoque).
 */
public final class WallDesign {
    public enum Style { PALISADE, STONE, PILLAGER, GOBLIN }

    /** Altura do chão (último bloco firme) numa coluna. */
    @FunctionalInterface
    public interface Ground {
        int at(int x, int z);
    }

    /** Um bloco do desenho e o papel dele (o portão é o que sobe e desce). */
    public record Piece(BlockPos pos, BlockState state, Role role) {}

    public enum Role { FOUNDATION, WALL, WALKWAY, STAIRS, TOWER, ROOF, GATE, GATE_FRAME, DECOR, PATH }

    /** O desenho pronto. */
    public record Plan(List<Piece> pieces, List<GateInfo> gates, List<DefenseSite.FiringSpot> firingSpots,
                       List<DefenseSite.Stairs> stairs, List<BlockPos> towerTops) {}

    /** Altura da passarela acima do chão (onde se pisa). */
    static final int WALK = 5;
    /** Largura do portão. */
    static final int GATE_WIDTH = 3;

    private final Style style;
    private final Ground ground;
    private final SplittableRandom random;
    private final Map<BlockPos, Piece> out = new LinkedHashMap<>();

    private WallDesign(Style style, Ground ground, long seed) {
        this.style = style;
        this.ground = ground;
        this.random = new SplittableRandom(seed);
    }

    /**
     * Desenha a muralha na linha do retângulo {@code (x0, z0)–(x1, z1)} (inclusive), com o portão no meio do lado
     * {@code gateSide}.
     */
    public static Plan design(Style style, int x0, int z0, int x1, int z1, Direction gateSide, Ground ground, long seed) {
        WallDesign d = new WallDesign(style, ground, seed);
        List<Col> ring = ring(x0, z0, x1, z1);
        int gate = -1;
        List<Integer> side = new ArrayList<>();
        for (int i = 0; i < ring.size(); i++) if (ring.get(i).out == gateSide && !ring.get(i).corner) side.add(i);
        if (!side.isEmpty()) gate = side.get(side.size() / 2);
        return d.run(ring, (x, z) -> x > x0 && x < x1 && z > z0 && z < z1, gate);
    }

    /** O que fica dentro do muro. */
    @FunctionalInterface
    public interface Inside {
        boolean at(int x, int z);
    }

    /**
     * Muralha torta e curva pela linha {@code loop} (em ordem, cada passo 1 bloco para um lado; ver
     * {@code WallOutline}). As torres vão nas curvas mais fortes; o portão, num trecho reto virado para {@code toward}
     * (dx, dz), com uma área livre de 5 de fundo e 7 de largura por dentro ({@code free}) para os guardas.
     */
    public static Plan designLoop(Style style, List<int[]> loop, Inside inside, double towardX, double towardZ,
                                  java.util.function.BiPredicate<Integer, Integer> free, Ground ground, long seed) {
        WallDesign d = new WallDesign(style, ground, seed);
        d.free = free;
        List<Col> ring = loopRing(loop, inside);
        int gate = pickGate(ring, inside, towardX, towardZ, free, ground);
        markTowers(ring, gate);
        return d.run(ring, inside, gate);
    }

    /**
     * Cerca básica da vila pequena (pedido do dono, 2026-12-16: "pode até começar com casas que são conectadas com o
     * muro; aí tem que ser um muro bem básico"): postes de tronco a cada 3 colunas, cerca de 2 de altura entre eles,
     * portão de cancela de 3 virado para {@code toward}. Onde a linha passa por dentro de uma casa ({@code house}), não
     * põe nada: a parede da casa faz o papel do muro. Sem corredor nem torre.
     */
    public static Plan designFence(Style style, List<int[]> loop, Inside inside, double towardX, double towardZ,
                                   java.util.function.BiPredicate<Integer, Integer> free, Inside house, Ground ground, long seed) {
        WallDesign d = new WallDesign(style, ground, seed);
        List<Col> ring = loopRing(loop, inside);
        int gate = pickGate(ring, inside, towardX, towardZ, free, ground);
        int n = ring.size();
        List<GateInfo> gates = new ArrayList<>();
        java.util.Set<Integer> gateIdx = new java.util.HashSet<>();
        if (gate >= 0) for (int k = -1; k <= 1; k++) gateIdx.add((gate + k + n) % n);
        for (int i = 0; i < n; i++) {
            Col c = ring.get(i);
            if (house.at(c.x, c.z) || gateIdx.contains(i)) continue;
            int g = ground.at(c.x, c.z);
            boolean post = i % 3 == 0;
            if (post) {
                int h = style == Style.GOBLIN ? 2 + d.random.nextInt(2) : 3;
                for (int y = g + 1; y <= g + h; y++) d.put(c.x, y, c.z, d.post(), Role.WALL);
                BlockState top = switch (style) {
                    case GOBLIN -> d.random.nextInt(4) == 0 ? Blocks.SKELETON_SKULL.defaultBlockState() : Blocks.BONE_BLOCK.defaultBlockState();
                    case PILLAGER -> dripUp();
                    default -> i % 9 == 0 ? Blocks.LANTERN.defaultBlockState() : d.support();
                };
                d.put(c.x, g + h + 1, c.z, top, Role.DECOR);
            } else {
                for (int y = g + 1; y <= g + 2; y++) d.put(c.x, y, c.z, d.support(), Role.WALL);
            }
        }
        if (gate >= 0) {
            Col c = ring.get(gate);
            List<BlockPos> blocks = new ArrayList<>();
            int floor = Integer.MAX_VALUE;
            for (int k = -1; k <= 1; k++) floor = Math.min(floor, ground.at(ring.get((gate + k + n) % n).x, ring.get((gate + k + n) % n).z));
            for (int k = -1; k <= 1; k++) {
                Col col = ring.get((gate + k + n) % n);
                BlockPos p = new BlockPos(col.x, floor + 1, col.z);
                d.put(col.x, floor + 1, col.z, d.fenceGate(c.along), Role.GATE);
                blocks.add(p);
                for (int dist = 0; dist <= 4; dist++) {
                    int px = col.x + c.out.getStepX() * dist, pz = col.z + c.out.getStepZ() * dist;
                    d.put(px, ground.at(px, pz), pz, Blocks.DIRT_PATH.defaultBlockState(), Role.PATH);
                }
            }
            // Dois postes mais altos no portão, com lanterna.
            for (int side : new int[] {-2, 2}) {
                Col col = ring.get((gate + side + n) % n);
                if (house.at(col.x, col.z)) continue;
                int g = ground.at(col.x, col.z);
                for (int y = g + 1; y <= g + 4; y++) d.put(col.x, y, col.z, d.post(), Role.GATE_FRAME);
                d.put(col.x, g + 5, col.z, style == Style.GOBLIN ? Blocks.SKELETON_SKULL.defaultBlockState() : Blocks.LANTERN.defaultBlockState(), Role.DECOR);
            }
            gates.add(new GateInfo("main", new BlockPos(c.x, floor + 1, c.z), c.out, 3, blocks, false, GateTactics.State.CLOSED));
        }
        List<Piece> pieces = new ArrayList<>(d.out.values());
        pieces.sort((a, b) -> {
            int da = attached(a.state) ? 1 : 0, db = attached(b.state) ? 1 : 0;
            if (da != db) return da - db;
            return Integer.compare(a.pos.getY(), b.pos.getY());
        });
        return new Plan(pieces, gates, List.of(), List.of(), List.of());
    }

    private BlockState fenceGate(Direction along) {
        Block b = switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_FENCE_GATE;
            case GOBLIN -> Blocks.OAK_FENCE_GATE;
            default -> Blocks.SPRUCE_FENCE_GATE;
        };
        return b.defaultBlockState().setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, along.getClockWise());
    }

    /** Colunas da linha torta: para onde ela anda e qual lado é fora (o vizinho que não está dentro). */
    private static List<Col> loopRing(List<int[]> loop, Inside inside) {
        int n = loop.size();
        List<Col> r = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int[] a = loop.get(i), b = loop.get((i + 1) % n);
            Direction along = Direction.getNearest(b[0] - a[0], 0, b[1] - a[1]);
            Direction out = along.getCounterClockWise();
            if (inside.at(a[0] + out.getStepX(), a[1] + out.getStepZ()) && !inside.at(a[0] - out.getStepX(), a[1] - out.getStepZ()))
                out = out.getOpposite();
            if (inside.at(a[0] + out.getStepX(), a[1] + out.getStepZ()))
                for (Direction d : Direction.Plane.HORIZONTAL) if (!inside.at(a[0] + d.getStepX(), a[1] + d.getStepZ())) { out = d; break; }
            r.add(new Col(a[0], a[1], out, along, false));
        }
        return r;
    }

    /** Portão: trecho reto de 5 colunas com a área livre atrás, o mais virado para {@code toward}. */
    private static int pickGate(List<Col> ring, Inside inside, double tx, double tz,
                                java.util.function.BiPredicate<Integer, Integer> free, Ground ground) {
        int n = ring.size(), best = -1;
        double bestScore = -1e9;
        double tl = Math.max(1e-6, Math.hypot(tx, tz));
        for (int i = 0; i < n; i++) {
            Col c = ring.get(i);
            boolean straight = true;
            for (int k = -2; k <= 2 && straight; k++) {
                Col o = ring.get((i + k + n) % n);
                if (o.out != c.out || o.along != c.along) straight = false;
            }
            if (!straight) continue;
            Direction in = c.out.getOpposite();
            boolean clear = true;
            for (int depth = 1; depth <= 5 && clear; depth++) for (int w = -3; w <= 3 && clear; w++) {
                int x = c.x + in.getStepX() * depth + c.along.getStepX() * w, z = c.z + in.getStepZ() * depth + c.along.getStepZ() * w;
                if (!inside.at(x, z) || !free.test(x, z)) clear = false;
            }
            // Chão plano no portão e na área de dentro: desnível pesa muito (portão no meio da descida fica com pilares
            // enormes e a área dos guardas vira rampa).
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int depth = -2; depth <= 5; depth++) for (int w = -3; w <= 3; w++) {
                int x = c.x + in.getStepX() * depth + c.along.getStepX() * w, z = c.z + in.getStepZ() * depth + c.along.getStepZ() * w;
                int g = ground.at(x, z);
                lo = Math.min(lo, g); hi = Math.max(hi, g);
            }
            double score = (c.out.getStepX() * tx + c.out.getStepZ() * tz) / tl + (clear ? 2 : 0) - 1.5 * Math.max(0, hi - lo - 1);
            if (score > bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    /** Torres só nas curvas bem fortes, a pelo menos 45 colunas uma da outra e no máximo 80 sem torre (pedido do dono: não precisa de tantas); longe do portão. */
    private static void markTowers(List<Col> ring, int gate) {
        int n = ring.size();
        double[] turn = new double[n];
        for (int i = 0; i < n; i++) {
            Col a = ring.get((i - 7 + n) % n), b = ring.get(i), c = ring.get((i + 7) % n);
            double ux = b.x - a.x, uz = b.z - a.z, vx = c.x - b.x, vz = c.z - b.z;
            double lu = Math.hypot(ux, uz), lv = Math.hypot(vx, vz);
            turn[i] = lu == 0 || lv == 0 ? 0 : Math.acos(Math.max(-1, Math.min(1, (ux * vx + uz * vz) / (lu * lv))));
        }
        boolean[] tower = new boolean[n];
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, (p, q) -> Double.compare(turn[q], turn[p]));
        for (int i : order) {
            if (turn[i] < Math.toRadians(60)) break;
            if (near(i, gate, n, 12) || nearAny(tower, i, n, 45)) continue;
            tower[i] = true;
        }
        // Trechos longos sem torre ganham uma no meio.
        for (int guard = 0; guard < n; guard++) {
            int gapStart = -1, gapLen = 0, bestStart = -1, bestLen = 0;
            int first = -1;
            for (int i = 0; i < n; i++) if (tower[i]) { first = i; break; }
            if (first < 0) { tower[gate >= 0 ? (gate + n / 2) % n : 0] = true; continue; }
            for (int k = 1; k <= n; k++) {
                int i = (first + k) % n;
                gapLen++;
                if (tower[i]) {
                    if (gapLen > bestLen) { bestLen = gapLen; bestStart = (i - gapLen + n) % n; }
                    gapLen = 0;
                }
            }
            if (bestLen <= 80) break;
            int mid = (bestStart + bestLen / 2) % n;
            if (near(mid, gate, n, 7)) mid = (mid + 8) % n;
            tower[mid] = true;
        }
        for (int i = 0; i < n; i++) if (tower[i]) { Col c = ring.get(i); ring.set(i, new Col(c.x, c.z, c.out, c.along, true)); }
    }

    private static boolean near(int i, int j, int n, int d) {
        if (j < 0) return false;
        int k = Math.abs(i - j);
        return Math.min(k, n - k) <= d;
    }

    private static boolean nearAny(boolean[] t, int i, int n, int d) {
        for (int k = -d; k <= d; k++) if (t[(i + k + n) % n]) return true;
        return false;
    }

    // ------------------------------------------------------------------ contorno

    private record Col(int x, int z, Direction out, Direction along, boolean corner) {}

    private Plan run(List<Col> ring, Inside inside, int gate) {
        int n = ring.size();
        java.util.Set<Long> wallCells = new java.util.HashSet<>();
        for (Col c : ring) wallCells.add(BlockPos.asLong(c.x, 0, c.z));
        this.inside = inside;
        this.wallCells = wallCells;
        int[] base = new int[n], walk = new int[n];
        for (int i = 0; i < n; i++) base[i] = ground.at(ring.get(i).x, ring.get(i).z);
        // Altura que acompanha o relevo (pedido do dono, 2026-12-16: "não tá descendo e subindo acompanhando o relevo"):
        // o corredor fica WALK acima do chão médio das 5 colunas em volta, sobe e desce com o morro, e entre vizinhos o
        // degrau é de no máximo 1 (vira degrau de escada no corredor). Nunca menos de 3 acima do chão da própria coluna.
        for (int i = 0; i < n; i++) {
            int sum = 0;
            for (int k = -2; k <= 2; k++) sum += base[(i + k + n) % n];
            walk[i] = Math.round(sum / 5f) + WALK + (style == Style.GOBLIN ? random.nextInt(2) : 0);
        }
        for (int pass = 0; pass < 8; pass++) {
            boolean changed = false;
            for (int i = 0; i < n; i++) {
                int a = i, b = (i + 1) % n;
                if (walk[b] - walk[a] > 1) { walk[b]--; walk[a]++; changed = true; }
                else if (walk[a] - walk[b] > 1) { walk[a]--; walk[b]++; changed = true; }
            }
            if (!changed) break;
        }
        for (int i = 0; i < n; i++) walk[i] = Math.max(walk[i], base[i] + 3);

        List<DefenseSite.FiringSpot> firing = new ArrayList<>();
        List<DefenseSite.Stairs> stairs = new ArrayList<>();
        List<BlockPos> towers = new ArrayList<>();
        List<GateInfo> gates = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            Col c = ring.get(i);
            if (c.corner) continue; // a torre ocupa o canto
            boolean inGate = gate >= 0 && Math.abs(i - gate) <= GATE_WIDTH / 2;
            if (inGate) continue;
            column(c, i, base[i], walk[i], firing);
        }
        walkwayBand(ring, walk, gate);
        for (int i = 0; i < n; i++) if (ring.get(i).corner) towers.add(tower(ring.get(i), walk[i]));
        if (gate >= 0) gates.add(gate(ring, gate, base, walk));
        // Escadas: uma de cada lado do portão (pouco depois dele) e uma no lado oposto.
        if (gate >= 0) {
            // Uma de cada lado do portão (fora da área livre) e uma do outro lado da vila; se o lugar não serve, tenta adiante.
            int[][] wants = {{gate + GATE_WIDTH / 2 + 5, +1}, {gate - GATE_WIDTH / 2 - 5, -1}, {gate + n / 2, +1}};
            for (int[] w : wants) {
                for (int t = 0; t < 12; t++) {
                    int at = ((w[0] + w[1] * t) % n + n) % n;
                    var st = stair(ring, base, walk, at, w[1]);
                    if (st.isPresent()) { stairs.add(st.get()); break; }
                }
            }
        }
        if (style == Style.GOBLIN) stakes(ring, base, gate);
        List<Piece> pieces = new ArrayList<>(out.values());
        // De baixo para cima; o que se apoia em outro bloco (tocha, lanterna, caveira, ponta) depois.
        pieces.sort((a, b) -> {
            int da = attached(a.state) ? 1 : 0, db = attached(b.state) ? 1 : 0;
            if (da != db) return da - db;
            return Integer.compare(a.pos.getY(), b.pos.getY());
        });
        return new Plan(pieces, gates, firing, stairs, towers);
    }

    /** As colunas da linha do retângulo, em volta, com a direção para fora e a direção do caminho. */
    private static List<Col> ring(int x0, int z0, int x1, int z1) {
        List<Col> r = new ArrayList<>();
        for (int x = x0; x < x1; x++) r.add(new Col(x, z0, Direction.NORTH, Direction.EAST, x == x0));
        for (int z = z0; z < z1; z++) r.add(new Col(x1, z, Direction.EAST, Direction.SOUTH, z == z0));
        for (int x = x1; x > x0; x--) r.add(new Col(x, z1, Direction.SOUTH, Direction.WEST, x == x1));
        for (int z = z1; z > z0; z--) r.add(new Col(x0, z, Direction.WEST, Direction.NORTH, z == z1));
        return r;
    }

    // ------------------------------------------------------------------ muro

    /** Uma coluna do muro: troncos (ou pedra) do chão até a altura do peito na passarela, com a passarela por dentro. */
    private void column(Col c, int i, int base, int walk, List<DefenseSite.FiringSpot> firing) {
        Direction in = c.out.getOpposite();
        boolean loophole = i % 3 == 1;                  // abertura para atirar (o parapeito fica na altura do corredor)
        boolean post = i % 3 == 0;                      // poste escuro saindo para fora
        int top = loophole ? walk : walk + 1;
        if (style == Style.GOBLIN) top += random.nextInt(3) - 1;
        for (int y = base + 1; y <= top; y++) put(c.x, y, c.z, wallBlock(y, base, c), y == base + 1 ? Role.FOUNDATION : Role.WALL);
        // Alicerce: onde o chão afunda sob a parede, pedra até 4 blocos abaixo (nada pendurado).
        for (int y = base; y > base - 4 && y >= walk - 12; y--) if (ground.at(c.x, c.z) < y) put(c.x, y, c.z, foundation(), Role.FOUNDATION);
        if (!loophole) cap(c, top, i % 6 == 0);
        // Poste de fora (contraforte): 1 bloco para fora, do chão até acima do parapeito, com ponta ou lanterna.
        if (post && style != Style.STONE) {
            int ox = c.x + c.out.getStepX(), oz = c.z + c.out.getStepZ();
            int g = ground.at(ox, oz);
            for (int y = g + 1; y <= walk + 2; y++) put(ox, y, oz, post(), Role.WALL);
            put(ox, walk + 3, oz, i % 6 == 0 ? Blocks.LANTERN.defaultBlockState() : style == Style.GOBLIN ? Blocks.BONE_BLOCK.defaultBlockState()
                    : style == Style.PILLAGER ? dripUp() : support(), Role.DECOR);
        } else if (post) {
            // Pedra: contraforte de pedra mais largo embaixo, com tocha.
            int ox = c.x + c.out.getStepX(), oz = c.z + c.out.getStepZ();
            int g = ground.at(ox, oz);
            for (int y = g + 1; y <= walk - 1; y++) put(ox, y, oz, y < g + 3 ? Blocks.COBBLESTONE.defaultBlockState() : stoneBrick(), Role.WALL);
            put(ox, walk, oz, Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, in), Role.WALL);
        }
        int ix = c.x + in.getStepX(), iz = c.z + in.getStepZ();
        if (i % 6 == 3 && style != Style.GOBLIN) {
            put(c.x + c.out.getStepX(), walk - 1, c.z + c.out.getStepZ(),
                    Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, c.out), Role.DECOR);
        }
        if (loophole && inside.at(ix, iz) && !wallCells.contains(BlockPos.asLong(ix, 0, iz)))
            firing.add(new DefenseSite.FiringSpot(new BlockPos(ix, walk, iz), c.out));
    }

    private Inside inside = (x, z) -> true;
    private java.util.Set<Long> bandCells = java.util.Set.of(), innerCells = java.util.Set.of();
    private java.util.Set<Long> wallCells = java.util.Set.of();

    /**
     * Muro grosso de 3 (pedido do dono, 2026-12-16: "tem que ter um corredor no meio para os arqueiros"): a face de fora
     * (a linha), o miolo cheio com o corredor de tábuas em cima e, por dentro, uma camada cheia com corrimão de cerca.
     * O corredor sobe e desce com o muro: onde o vizinho está 1 acima, o piso vira degrau de escada. No vão do portão o
     * miolo e a camada de dentro não descem até o chão (é ponte sobre a passagem).
     */
    private void walkwayBand(List<Col> ring, int[] walk, int gate) {
        int n = ring.size();
        java.util.Set<Long> gateCells = new java.util.HashSet<>();
        if (gate >= 0) for (int k = -GATE_WIDTH / 2 - 1; k <= GATE_WIDTH / 2 + 1; k++) {
            Col g = ring.get((gate + k + n) % n);
            gateCells.add(BlockPos.asLong(g.x, 0, g.z));
        }
        Map<Long, Integer> band = new LinkedHashMap<>();
        java.util.Set<Long> overGate = new java.util.HashSet<>();
        for (int i = 0; i < n; i++) {
            Col c = ring.get(i);
            boolean g = gateCells.contains(BlockPos.asLong(c.x, 0, c.z));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int x = c.x + d.getStepX(), z = c.z + d.getStepZ();
                long k = BlockPos.asLong(x, 0, z);
                if (!inside.at(x, z) || wallCells.contains(k)) continue;
                band.merge(k, walk[i], Math::max);
                if (g) overGate.add(k);
            }
        }
        // Camada de dentro: vizinha do corredor, dentro, fora do muro e do corredor.
        Map<Long, Integer> inner = new LinkedHashMap<>();
        java.util.Set<Long> innerGate = new java.util.HashSet<>();
        for (Map.Entry<Long, Integer> e : band.entrySet()) {
            int x = BlockPos.getX(e.getKey()), z = BlockPos.getZ(e.getKey());
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int nx = x + d.getStepX(), nz = z + d.getStepZ();
                long k = BlockPos.asLong(nx, 0, nz);
                if (!inside.at(nx, nz) || wallCells.contains(k) || band.containsKey(k)) continue;
                inner.merge(k, e.getValue(), Math::max);
                if (overGate.contains(e.getKey())) innerGate.add(k);
            }
        }
        bandCells = new java.util.HashSet<>(band.keySet());
        innerCells = new java.util.HashSet<>(inner.keySet());
        for (Map.Entry<Long, Integer> e : band.entrySet()) {
            int x = BlockPos.getX(e.getKey()), z = BlockPos.getZ(e.getKey()), w = e.getValue();
            int g = ground.at(x, z);
            boolean bridge = overGate.contains(e.getKey());
            if (!bridge) for (int y = g + 1; y < w - 1; y++) put(x, y, z, core(y, g), Role.WALL);
            // Piso do corredor; degrau de escada onde o vizinho do corredor está 1 acima.
            BlockState floor = walkway();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                Integer nw = band.get(BlockPos.asLong(x + d.getStepX(), 0, z + d.getStepZ()));
                if (nw != null && nw == w + 1) { floor = stairsOf(d); break; }
            }
            put(x, w - 1, z, floor, Role.WALKWAY);
        }
        for (Map.Entry<Long, Integer> e : inner.entrySet()) {
            int x = BlockPos.getX(e.getKey()), z = BlockPos.getZ(e.getKey()), w = e.getValue();
            int g = ground.at(x, z);
            if (innerGate.contains(e.getKey())) continue; // passagem do portão livre
            for (int y = g + 1; y < w; y++) put(x, y, z, y == w - 1 ? beamOf() : core(y, g), Role.WALL);
            put(x, w, z, support(), Role.WALKWAY); // corrimão
        }
    }

    /** Miolo do muro: a vista de dentro (troncos ou pedra). */
    private BlockState core(int y, int g) {
        return switch (style) {
            case STONE -> y <= g + 1 ? Blocks.COBBLESTONE.defaultBlockState() : stoneBrick();
            case PILLAGER -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
            case GOBLIN -> random.nextInt(3) == 0 ? Blocks.MUD_BRICKS.defaultBlockState() : Blocks.OAK_PLANKS.defaultBlockState();
            default -> Blocks.SPRUCE_PLANKS.defaultBlockState();
        };
    }

    /** Viga deitada no alto da camada de dentro. */
    private BlockState beamOf() {
        return switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_LOG.defaultBlockState();
            case STONE -> Blocks.SPRUCE_LOG.defaultBlockState();
            default -> Blocks.SPRUCE_LOG.defaultBlockState();
        };
    }

    private void cap(Col c, int top, boolean post) {
        switch (style) {
            case PALISADE -> {
                if (post) {
                    put(c.x, top + 1, c.z, Blocks.SPRUCE_LOG.defaultBlockState(), Role.WALL);
                    put(c.x, top + 2, c.z, Blocks.LANTERN.defaultBlockState(), Role.DECOR);
                } else put(c.x, top + 1, c.z, Blocks.SPRUCE_FENCE.defaultBlockState(), Role.DECOR);
            }
            case STONE -> put(c.x, top + 1, c.z, (c.x + c.z) % 2 == 0 ? stoneBrick() : Blocks.STONE_BRICK_WALL.defaultBlockState(), Role.WALL);
            case PILLAGER -> put(c.x, top + 1, c.z, dripUp(), Role.DECOR);
            case GOBLIN -> {
                if (random.nextInt(7) == 0) put(c.x, top + 1, c.z, Blocks.SKELETON_SKULL.defaultBlockState()
                        .setValue(SkullBlock.ROTATION, c.out.get2DDataValue() * 4), Role.DECOR);
                else if (random.nextInt(3) > 0) put(c.x, top + 1, c.z, Blocks.BONE_BLOCK.defaultBlockState(), Role.DECOR);
            }
        }
    }

    private BlockState wallBlock(int y, int base, Col c) {
        return switch (style) {
            case PALISADE -> (c.x + c.z) % 4 == 0 ? Blocks.SPRUCE_LOG.defaultBlockState() : Blocks.STRIPPED_OAK_LOG.defaultBlockState();
            case STONE -> y == base + 1 ? Blocks.COBBLESTONE.defaultBlockState() : stoneBrick();
            case PILLAGER -> y == base + 1 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.DARK_OAK_LOG.defaultBlockState();
            case GOBLIN -> y == base + 1 ? Blocks.MUD_BRICKS.defaultBlockState() : switch (random.nextInt(4)) {
                case 0 -> Blocks.SPRUCE_LOG.defaultBlockState();
                case 1 -> Blocks.DARK_OAK_LOG.defaultBlockState();
                case 2 -> Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
                default -> Blocks.OAK_LOG.defaultBlockState();
            };
        };
    }

    private BlockState stoneBrick() {
        int r = random.nextInt(10);
        return r < 3 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : r < 4 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
                : Blocks.STONE_BRICKS.defaultBlockState();
    }

    private BlockState foundation() {
        return style == Style.GOBLIN ? Blocks.MUD_BRICKS.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
    }

    private BlockState walkway() {
        return switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
            case GOBLIN -> Blocks.OAK_PLANKS.defaultBlockState();
            default -> Blocks.SPRUCE_PLANKS.defaultBlockState();
        };
    }

    private BlockState support() {
        return switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_FENCE.defaultBlockState();
            case GOBLIN -> Blocks.OAK_FENCE.defaultBlockState();
            default -> Blocks.SPRUCE_FENCE.defaultBlockState();
        };
    }

    private BlockState stairsOf(Direction up) {
        Block b = switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_STAIRS;
            case GOBLIN -> Blocks.OAK_STAIRS;
            case STONE -> Blocks.STONE_BRICK_STAIRS;
            default -> Blocks.SPRUCE_STAIRS;
        };
        return b.defaultBlockState().setValue(StairBlock.FACING, up);
    }

    private BlockState roofStairs(Direction up) {
        Block b = switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_STAIRS;
            case GOBLIN -> Blocks.SPRUCE_STAIRS;
            default -> Blocks.SPRUCE_STAIRS;
        };
        return b.defaultBlockState().setValue(StairBlock.FACING, up);
    }

    private static BlockState dripUp() {
        return Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.UP)
                .setValue(PointedDripstoneBlock.THICKNESS, DripstoneThickness.TIP);
    }

    private BlockState post() {
        return switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_LOG.defaultBlockState();
            case STONE -> Blocks.STONE_BRICKS.defaultBlockState();
            case GOBLIN -> Blocks.SPRUCE_LOG.defaultBlockState();
            default -> Blocks.SPRUCE_LOG.defaultBlockState();
        };
    }

    // ------------------------------------------------------------------ torre

    /** Torre 5×5 no canto: pilares, piso na altura da passarela, parapeito e telhado em pirâmide com lanterna. */
    private BlockPos tower(Col c, int walk) {
        int cx = c.x, cz = c.z;
        int roof = walk + 3 + (style == Style.STONE ? 1 : 0);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            int x = cx + dx, z = cz + dz;
            int g = ground.at(x, z);
            boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            boolean pillar = Math.abs(dx) == 2 && Math.abs(dz) == 2;
            if (style == Style.STONE) {
                if (edge) for (int y = g + 1; y < walk; y++) put(x, y, z, y == g + 1 ? Blocks.COBBLESTONE.defaultBlockState() : stoneBrick(), Role.TOWER);
            } else if (pillar) {
                for (int y = g + 1; y < roof; y++) put(x, y, z, post(), Role.TOWER);
            } else if (edge && (dx + dz) % 2 == 0) {
                for (int y = g + 1; y < walk - 1; y++) put(x, y, z, support(), Role.TOWER); // escoras
            }
            put(x, walk - 1, z, walkway(), Role.TOWER); // piso
            if (edge && !pillar) {
                // Parapeito (abertura onde a passarela chega).
                boolean opening = (dx == 0 || dz == 0);
                if (!opening) put(x, walk, z, style == Style.STONE ? stoneBrick() : support(), Role.TOWER);
                if (style == Style.STONE && !opening && (dx + dz) % 2 == 0) put(x, walk + 1, z, stoneBrick(), Role.TOWER);
            }
            if (style == Style.STONE && pillar) for (int y = walk; y < roof; y++) put(x, y, z, Blocks.SPRUCE_LOG.defaultBlockState(), Role.TOWER);
        }
        // Telhado: pirâmide de degraus (3 camadas) e a ponta.
        for (int layer = 0; layer < 3; layer++) {
            int r = 3 - layer, y = roof + layer;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                Direction up = Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? Direction.WEST : Direction.EAST) : (dz > 0 ? Direction.NORTH : Direction.SOUTH);
                put(cx + dx, y, cz + dz, roofStairs(up), Role.ROOF);
            }
            if (layer < 2) for (int dx = -r + 1; dx <= r - 1; dx++) for (int dz = -r + 1; dz <= r - 1; dz++)
                if (Math.max(Math.abs(dx), Math.abs(dz)) == r - 1 && layer == 1) put(cx + dx, y, cz + dz, walkway(), Role.ROOF);
        }
        put(cx, roof + 2, cz, walkway(), Role.ROOF);
        put(cx, roof + 3, cz, style == Style.GOBLIN ? Blocks.BONE_BLOCK.defaultBlockState() : support(), Role.ROOF);
        put(cx, roof + 4, cz, style == Style.PILLAGER ? Blocks.RED_WOOL.defaultBlockState() : style == Style.GOBLIN
                ? Blocks.SKELETON_SKULL.defaultBlockState() : support(), Role.ROOF);
        // Lanterna pendurada embaixo do telhado.
        put(cx, roof - 1, cz, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), Role.DECOR);
        put(cx, roof, cz, walkway(), Role.ROOF);
        return new BlockPos(cx, walk, cz);
    }

    // ------------------------------------------------------------------ portão

    /** Portão: vão de 3, dois pilares altos, viga em cima com a passarela, grade que sobe e desce e caminho de terra. */
    private GateInfo gate(List<Col> ring, int g, int[] base, int[] walk) {
        Col c = ring.get(g);
        int n = ring.size();
        int floor = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
        for (int k = -GATE_WIDTH / 2; k <= GATE_WIDTH / 2; k++) {
            floor = Math.min(floor, base[(g + k + n) % n]);
            top = Math.max(top, walk[(g + k + n) % n]);
        }
        List<BlockPos> grate = new ArrayList<>();
        Direction in = c.out.getOpposite();
        for (int k = -GATE_WIDTH / 2; k <= GATE_WIDTH / 2; k++) {
            Col col = ring.get((g + k + n) % n);
            // Chão do vão no nível do portão; a grade de baixo até a viga.
            for (int y = floor + 1; y <= top - 2; y++) {
                BlockPos p = new BlockPos(col.x, y, col.z);
                put(col.x, y, col.z, gateBlock(), Role.GATE);
                grate.add(p);
            }
            put(col.x, top - 1, col.z, beam(c.along), Role.GATE_FRAME);
            put(col.x, top, col.z, style == Style.STONE ? stoneBrick() : beam(c.along), Role.GATE_FRAME);
            if (style == Style.STONE) put(col.x, top + 1, col.z, k == 0 ? stoneBrick() : Blocks.STONE_BRICK_WALL.defaultBlockState(), Role.WALL);
            put(col.x + in.getStepX(), top - 1, col.z + in.getStepZ(), walkway(), Role.WALKWAY);
            // Caminho de terra saindo do portão.
            for (int d = 0; d <= 6; d++) {
                int px = col.x + c.out.getStepX() * d, pz = col.z + c.out.getStepZ() * d;
                put(px, ground.at(px, pz), pz, Blocks.DIRT_PATH.defaultBlockState(), Role.PATH);
            }
        }
        // Pilares dos dois lados (2 de fundo), mais altos que o muro, com lanterna ou caveira.
        for (int side : new int[] {-1, 1}) {
            Col col = ring.get((g + side * (GATE_WIDTH / 2 + 1) + n) % n);
            for (int d = -1; d <= 1; d++) {
                int x = col.x + c.out.getStepX() * d, z = col.z + c.out.getStepZ() * d;
                if (d == -1) { x = col.x + in.getStepX(); z = col.z + in.getStepZ(); }
                int gr = ground.at(x, z);
                for (int y = gr + 1; y <= top + 2; y++) put(x, y, z, style == Style.STONE ? stoneBrick() : post(), Role.GATE_FRAME);
                if (d == 1) {
                    BlockState deco = switch (style) {
                        case GOBLIN -> Blocks.SKELETON_SKULL.defaultBlockState().setValue(SkullBlock.ROTATION, c.out.get2DDataValue() * 4);
                        case PILLAGER -> dripUp();
                        default -> Blocks.LANTERN.defaultBlockState();
                    };
                    put(x, top + 3, z, deco, Role.DECOR);
                }
            }
            if (style == Style.STONE) {
                // Guarita: os pilares viram torres pequenas com ameias.
                int x = col.x, z = col.z;
                put(x, top + 3, z, stoneBrick(), Role.GATE_FRAME);
                put(x + c.out.getStepX(), top + 3, z + c.out.getStepZ(), Blocks.STONE_BRICK_WALL.defaultBlockState(), Role.WALL);
            }
        }
        BlockPos center = new BlockPos(c.x, floor + 1, c.z);
        return new GateInfo("main", center, c.out, GATE_WIDTH, grate, false, GateTactics.State.CLOSED);
    }

    private BlockState gateBlock() {
        return switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_FENCE.defaultBlockState();
            case GOBLIN -> Blocks.OAK_FENCE.defaultBlockState();
            default -> Blocks.SPRUCE_FENCE.defaultBlockState();
        };
    }

    private BlockState beam(Direction along) {
        BlockState log = switch (style) {
            case PILLAGER -> Blocks.DARK_OAK_LOG.defaultBlockState();
            case STONE -> Blocks.SPRUCE_LOG.defaultBlockState();
            default -> Blocks.SPRUCE_LOG.defaultBlockState();
        };
        return log.setValue(RotatedPillarBlock.AXIS, along.getAxis());
    }

    // ------------------------------------------------------------------ escada e estacas

    /**
     * Escada de bloco por dentro, ao lado da passarela, subindo na direção do contorno ({@code dir} = +1 ou −1). Devolve
     * o pé e o topo.
     */
    private java.util.Optional<DefenseSite.Stairs> stair(List<Col> ring, int[] base, int[] walk, int at, int dir) {
        Col c = ring.get(at);
        if (c.corner) return java.util.Optional.empty();
        Direction in = c.out.getOpposite();
        Direction run = dir > 0 ? c.along.getOpposite() : c.along; // desce para longe do ponto de chegada
        // Patamar: a camada de dentro (2 para dentro) perde o corrimão ali; os degraus descem na fileira seguinte (3).
        int lx = c.x + in.getStepX() * 2, lz = c.z + in.getStepZ() * 2;
        int sx = c.x + in.getStepX() * 3, sz = c.z + in.getStepZ() * 3;
        int top = walk[at] - 1;
        List<int[]> steps = new ArrayList<>();
        BlockPos bottom = null;
        for (int k = 0; k < 12; k++) {
            int x = sx + run.getStepX() * k, z = sz + run.getStepZ() * k, y = top - 1 - k;
            if (!usable(x, z)) return java.util.Optional.empty();
            int g = ground.at(x, z);
            if (y <= g) { bottom = new BlockPos(x, g + 1, z); break; }
            steps.add(new int[] {x, y, z, g});
            bottom = new BlockPos(x, y + 1, z);
        }
        if (bottom == null) return java.util.Optional.empty();
        put(lx, top, lz, walkway(), Role.STAIRS);
        put(lx, top + 1, lz, Blocks.AIR.defaultBlockState(), Role.STAIRS); // abre o corrimão
        Direction up = steps.isEmpty() ? in.getOpposite() : run.getOpposite();
        for (int[] st : steps) {
            put(st[0], st[1], st[2], stairsOf(up), Role.STAIRS);
            for (int f = st[3] + 1; f < st[1]; f++) put(st[0], f, st[2], f == st[1] - 1 ? walkway() : support(), Role.STAIRS);
        }
        return java.util.Optional.of(new DefenseSite.Stairs(bottom, new BlockPos(lx, top + 1, lz)));
    }

    /** Coluna onde se pode pôr escada: dentro, fora do muro e da passarela, sem casa nem a área livre do portão. */
    private boolean usable(int x, int z) {
        long k = BlockPos.asLong(x, 0, z);
        if (!inside.at(x, z) || wallCells.contains(k) || bandCells.contains(k) || innerCells.contains(k)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) if (wallCells.contains(BlockPos.asLong(x + d.getStepX(), 0, z + d.getStepZ()))) return false;
        return free.test(x, z);
    }

    private java.util.function.BiPredicate<Integer, Integer> free = (x, z) -> true;

    /** Estacas dos Goblins do lado de fora: troncos curtos com ponta, a cada 4 colunas, 2 blocos fora do muro. */
    private void stakes(List<Col> ring, int[] base, int gate) {
        for (int i = 0; i < ring.size(); i++) {
            Col c = ring.get(i);
            if (c.corner || i % 4 != 2 || gate >= 0 && Math.abs(i - gate) <= GATE_WIDTH / 2 + 2) continue;
            int x = c.x + c.out.getStepX() * 3, z = c.z + c.out.getStepZ() * 3;
            int g = ground.at(x, z);
            put(x, g + 1, z, Blocks.SPRUCE_LOG.defaultBlockState(), Role.DECOR);
            put(x, g + 2, z, dripUp(), Role.DECOR);
            put(x + c.along.getStepX(), g + 1, z + c.along.getStepZ(), Blocks.SPRUCE_FENCE.defaultBlockState(), Role.DECOR);
            put(x - c.along.getStepX(), g + 1, z - c.along.getStepZ(), Blocks.SPRUCE_FENCE.defaultBlockState(), Role.DECOR);
        }
    }

    // ------------------------------------------------------------------ util

    private void put(int x, int y, int z, BlockState st, Role role) {
        BlockPos p = new BlockPos(x, y, z);
        out.put(p, new Piece(p, st, role));
    }

    private static boolean attached(BlockState st) {
        return st.getBlock() instanceof WallTorchBlock || st.getBlock() instanceof LanternBlock || st.getBlock() instanceof SkullBlock
                || st.getBlock() instanceof PointedDripstoneBlock || st.is(Blocks.DIRT_PATH);
    }

    /** Material da obra: quantos de cada bloco (para o estoque). */
    public static Map<Block, Integer> materials(Plan p) {
        Map<Block, Integer> m = new LinkedHashMap<>();
        for (Piece x : p.pieces) if (x.role != Role.PATH) m.merge(x.state.getBlock(), 1, Integer::sum);
        return m;
    }

    @SuppressWarnings("unused")
    private static BlockState slab(Block b) {
        return b.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
    }

    @SuppressWarnings("unused")
    private static BlockState upside(BlockState st) {
        return st.setValue(StairBlock.HALF, Half.TOP);
    }

    @SuppressWarnings("unused")
    private static UUID none() { return new UUID(0, 0); }
}
