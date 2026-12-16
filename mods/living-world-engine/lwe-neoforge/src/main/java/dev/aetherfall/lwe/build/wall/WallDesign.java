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
        return new WallDesign(style, ground, seed).run(x0, z0, x1, z1, gateSide);
    }

    // ------------------------------------------------------------------ contorno

    private record Col(int x, int z, Direction out, Direction along, boolean corner) {}

    private Plan run(int x0, int z0, int x1, int z1, Direction gateSide) {
        List<Col> ring = ring(x0, z0, x1, z1);
        int n = ring.size();
        int[] base = new int[n], walk = new int[n];
        for (int i = 0; i < n; i++) base[i] = ground.at(ring.get(i).x, ring.get(i).z);
        // Passarela no máximo um degrau entre vizinhos, sempre pelo menos WALK acima do chão. A Goblin varia (torta).
        for (int i = 0; i < n; i++) walk[i] = base[i] + WALK + (style == Style.GOBLIN ? random.nextInt(2) : 0);
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < 2 * n; i++) { int a = i % n, b = (i + 1) % n; walk[b] = Math.max(walk[b], walk[a] - 1); }
            for (int i = 2 * n; i > 0; i--) { int a = i % n, b = (i - 1 + n) % n; walk[b] = Math.max(walk[b], walk[a] - 1); }
        }
        // Portão: no meio do lado escolhido.
        int gate = -1;
        List<Integer> side = new ArrayList<>();
        for (int i = 0; i < n; i++) if (ring.get(i).out == gateSide && !ring.get(i).corner) side.add(i);
        if (!side.isEmpty()) gate = side.get(side.size() / 2);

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
        for (int i = 0; i < n; i++) if (ring.get(i).corner) towers.add(tower(ring.get(i), walk[i]));
        if (gate >= 0) gates.add(gate(ring, gate, base, walk));
        // Escadas: uma de cada lado do portão (pouco depois dele) e uma no lado oposto.
        if (gate >= 0) {
            stair(ring, base, walk, (gate + GATE_WIDTH / 2 + 4) % n, +1).ifPresent(stairs::add);
            stair(ring, base, walk, (gate - GATE_WIDTH / 2 - 4 + n) % n, -1).ifPresent(stairs::add);
            stair(ring, base, walk, (gate + n / 2) % n, +1).ifPresent(stairs::add);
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
        boolean loophole = i % 3 == 1;                  // abertura para atirar
        boolean post = i % 4 == 0;                      // poste mais alto
        int top = loophole ? walk : walk + 1;
        if (style == Style.GOBLIN) top += random.nextInt(3) - 1;
        for (int y = base + 1; y <= top; y++) put(c.x, y, c.z, wallBlock(y, base, c), y == base + 1 ? Role.FOUNDATION : Role.WALL);
        // Alicerce: onde o chão afunda sob a parede, pedra até 4 blocos abaixo (nada pendurado).
        for (int y = base; y > base - 4 && y >= walk - 12; y--) if (ground.at(c.x, c.z) < y) put(c.x, y, c.z, foundation(), Role.FOUNDATION);
        // Topo: ponta, ameia ou lanterna.
        if (!loophole) cap(c, top, post);
        // Passarela por dentro: tábuas (pedra: tábuas também, como nas fotos) e suportes até o chão.
        int ix = c.x + in.getStepX(), iz = c.z + in.getStepZ();
        put(ix, walk - 1, iz, walkway(), Role.WALKWAY);
        if (i % 3 == 0) {
            int g = ground.at(ix, iz);
            for (int y = g + 1; y < walk - 1; y++) put(ix, y, iz, support(), Role.WALKWAY);
        }
        // Lado de fora: tocha a cada 8 colunas (pedra: lanterna no muro).
        if (i % 8 == 4 && style != Style.GOBLIN) {
            put(c.x + c.out.getStepX(), walk - 1, c.z + c.out.getStepZ(),
                    Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, c.out), Role.DECOR);
        }
        if (loophole) firing.add(new DefenseSite.FiringSpot(new BlockPos(ix, walk, iz), c.out));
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
        int n = ring.size();
        Col c = ring.get(at);
        if (c.corner) return java.util.Optional.empty();
        Direction in = c.out.getOpposite();
        Direction run = dir > 0 ? c.along.getOpposite() : c.along; // desce para longe do ponto de chegada
        int lx = c.x + in.getStepX() * 2, lz = c.z + in.getStepZ() * 2;
        int top = walk[at] - 1;
        put(lx, top, lz, walkway(), Role.STAIRS); // patamar ao lado da passarela
        BlockPos bottom = null;
        for (int k = 1; k < 12; k++) {
            int x = lx + run.getStepX() * k, z = lz + run.getStepZ() * k, y = top - k;
            int g = ground.at(x, z);
            if (y <= g) { bottom = new BlockPos(x, g + 1, z); break; }
            put(x, y, z, stairsOf(run.getOpposite()), Role.STAIRS);
            for (int f = g + 1; f < y; f++) put(x, f, z, f == y - 1 ? walkway() : support(), Role.STAIRS);
            bottom = new BlockPos(x, y + 1, z);
        }
        if (bottom == null) return java.util.Optional.empty();
        return java.util.Optional.of(new DefenseSite.Stairs(bottom, new BlockPos(lx, top + 1, lz)));
    }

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
