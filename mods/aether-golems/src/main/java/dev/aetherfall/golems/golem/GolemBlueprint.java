package dev.aetherfall.golems.golem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.joml.Vector3d;

import java.util.*;

/**
 * Forma do golem humanoide, em "espaço do golem": origem no centro do núcleo (dentro do peito),
 * +Y para cima, +Z para a frente, +X para a esquerda dele. 1 unidade = 1 bloco do Minecraft.
 * <p>
 * Silhueta em V: trapézio e ombreiras altas, peito largo, cintura fina, quadril marcado, braços
 * compridos e levemente abertos, pernas afastadas com pé comprido. Cada parte é um corpo físico;
 * entre elas há uma folga ({@link Part#gap}) que deixa as juntas visíveis, como se a magia segurasse
 * os pedaços.
 */
public final class GolemBlueprint {

    private static final double J = 0.35; // folga visível de cada junta

    public enum Part {
        TORSO(shape(
                box(-4, 4, 2, 3, -1, 1),   // trapézio / linha dos ombros
                box(-3, 3, 0, 1, -1, 1),   // peito
                box(-2, 2, 0, 3, 2, 2),    // peitoral saltado na frente
                box(-2, 2, -2, -1, -1, 1), // cintura fina
                box(-3, 3, -3, -3, -1, 1)  // quadril
        ).cut(0, 0, 0), new Vector3d(0, 2 * J, 0)),

        HEAD(shape(
                box(-1, 1, 4, 6, -1, 1),   // crânio
                box(-1, 1, 4, 4, 2, 2),    // mandíbula para a frente
                box(-2, 2, 6, 6, -1, 0)    // testa larga
        ), new Vector3d(0, 3 * J, 0)),

        UPPER_ARM_LEFT(UPPER_ARM_LEFT_SHAPE(), new Vector3d(J, 2 * J, 0)),
        UPPER_ARM_RIGHT(mirror(UPPER_ARM_LEFT_SHAPE()), new Vector3d(-J, 2 * J, 0)),

        FOREARM_LEFT(FOREARM_LEFT_SHAPE(), new Vector3d(J, J, 0)),
        FOREARM_RIGHT(mirror(FOREARM_LEFT_SHAPE()), new Vector3d(-J, J, 0)),

        THIGH_LEFT(shape(box(1, 3, -6, -4, -1, 1)), new Vector3d(0, J, 0)),
        THIGH_RIGHT(shape(box(-3, -1, -6, -4, -1, 1)), new Vector3d(0, J, 0)),

        SHIN_LEFT(shape(
                box(1, 3, -9, -7, -1, 1),  // canela
                box(1, 3, -10, -10, -1, 2) // pé comprido
        ), new Vector3d(0, 0, 0)),
        SHIN_RIGHT(shape(
                box(-3, -1, -9, -7, -1, 1),
                box(-3, -1, -10, -10, -1, 2)
        ), new Vector3d(0, 0, 0));

        /** Voxels na ordem em que devem ser preenchidos (o primeiro é o âncora; cada um encosta num anterior). */
        public final List<BlockPos> voxels;
        public final BlockPos anchor;
        public final Vector3d gap;
        /** Ordem de crescimento: do âncora para fora, por distância, para a parte crescer arredondada. */
        public final List<BlockPos> growthOrder;
        private final Set<BlockPos> voxelSet;

        Part(Shape shape, Vector3d gap) {
            this.voxelSet = Set.copyOf(shape.voxels);
            this.voxels = bfsOrder(new ArrayList<>(shape.voxels));
            this.anchor = this.voxels.get(0);
            this.gap = gap;
            List<BlockPos> g = new ArrayList<>(this.voxels);
            g.sort(Comparator.comparingDouble(v -> v.distSqr(this.anchor)));
            this.growthOrder = List.copyOf(g);
        }

        public boolean contains(BlockPos v) { return voxelSet.contains(v); }

        /** Centro do voxel {@code v} com a folga da junta, no espaço do golem (antes da pose). */
        public Vector3d local(BlockPos v) {
            return new Vector3d(v.getX(), v.getY(), v.getZ()).add(gap);
        }

        public boolean isLeg() {
            return this == THIGH_LEFT || this == THIGH_RIGHT || this == SHIN_LEFT || this == SHIN_RIGHT;
        }

        public boolean isLeftLeg() { return this == THIGH_LEFT || this == SHIN_LEFT; }

        public boolean isRightLeg() { return this == THIGH_RIGHT || this == SHIN_RIGHT; }

        // formas do lado esquerdo, para espelhar no direito (enums não podem se referir a si mesmos no construtor)
        /** Ombreira alta (3x3x3) e braço. */
        private static Shape UPPER_ARM_LEFT_SHAPE() {
            return shape(box(5, 7, 3, 5, -1, 1), box(5, 6, -1, 2, -1, 0));
        }

        /** Antebraço grosso e mão com dois dedos (vão no meio da ponta). */
        private static Shape FOREARM_LEFT_SHAPE() {
            return shape(box(5, 7, -5, -2, -1, 1), box(5, 7, -7, -6, -1, 2))
                    .cut(6, -7, -1).cut(6, -7, 0).cut(6, -7, 1).cut(6, -7, 2);
        }
    }

    /** Olhos: voxels da frente do crânio onde brilham os olhos. */
    public static final BlockPos EYE_LEFT = new BlockPos(1, 5, 1);
    public static final BlockPos EYE_RIGHT = new BlockPos(-1, 5, 1);

    /** Ponto mais baixo do golem (base dos pés), relativo ao núcleo. */
    public static final double FEET_Y = -10.5;

    /** Pés, para proteger o chão embaixo deles: voxels da base das pernas. */
    public static List<BlockPos> footprint() {
        List<BlockPos> out = new ArrayList<>();
        for (Part p : new Part[]{Part.SHIN_LEFT, Part.SHIN_RIGHT}) {
            for (BlockPos v : p.voxels) if (v.getY() == -10) out.add(v);
        }
        return out;
    }

    public static int totalBlocks() {
        int n = 0;
        for (Part p : Part.values()) n += p.voxels.size();
        return n;
    }

    // ------------------------------------------------------------------ acabamento

    /** Como um voxel da borda deve ser "lapidado" para arredondar a silhueta. */
    public enum Bevel { NONE, STAIRS, SLAB }

    /** Detalhe da escada: para onde aponta a parte alta, se é de cabeça para baixo e se é uma quina (canto externo). */
    public static final class Cut {
        public Direction facing = Direction.NORTH;
        public boolean upsideDown;
        /** 0 = reta, 1 = quina para a esquerda (da direção da parte alta), 2 = quina para a direita. */
        public int corner;
    }

    /**
     * Arredonda a silhueta com escadas do mesmo material:
     * <ul>
     *   <li>borda de cima: escada com a parte alta para dentro;</li>
     *   <li>quina de cima (dois lados abertos): escada de canto, um quarto de bloco alto no lado de dentro;</li>
     *   <li>borda e quina de baixo (punhos, queixo, barriga, ombreiras): o mesmo, de cabeça para baixo
     *       — menos na sola dos pés, que precisa ficar reta para pisar.</li>
     * </ul>
     */
    public static Bevel bevel(Part part, BlockPos v, Cut cut) {
        boolean openUp = !part.contains(v.above()), openDown = !part.contains(v.below());
        if (openUp == openDown) return Bevel.NONE; // nada aberto em cima/embaixo, ou lâmina fina (as duas abertas)
        if (openDown && (part == Part.SHIN_LEFT || part == Part.SHIN_RIGHT)) return Bevel.NONE; // sola do pé
        List<Direction> open = new ArrayList<>();
        for (Direction d : Direction.Plane.HORIZONTAL) if (!part.contains(v.relative(d))) open.add(d);
        cut.upsideDown = openDown;
        if (open.size() == 1) {
            cut.facing = open.get(0).getOpposite();
            cut.corner = 0;
            return Bevel.STAIRS;
        }
        if (open.size() == 2 && open.get(0).getAxis() != open.get(1).getAxis()) {
            cut.facing = open.get(0).getOpposite();
            Direction tallSide = open.get(1).getOpposite();
            cut.corner = tallSide == cut.facing.getCounterClockWise() ? 1 : 2;
            return Bevel.STAIRS;
        }
        return Bevel.NONE;
    }

    // ------------------------------------------------------------------

    /** Conjunto de voxels montado com caixas, com voxels recortados. */
    static final class Shape {
        final Set<BlockPos> voxels = new LinkedHashSet<>();

        Shape cut(int x, int y, int z) {
            voxels.remove(new BlockPos(x, y, z));
            return this;
        }
    }

    @SafeVarargs
    private static Shape shape(List<BlockPos>... boxes) {
        Shape s = new Shape();
        for (List<BlockPos> b : boxes) s.voxels.addAll(b);
        return s;
    }

    private static Shape mirror(Shape s) {
        Shape m = new Shape();
        for (BlockPos v : s.voxels) m.voxels.add(new BlockPos(-v.getX(), v.getY(), v.getZ()));
        return m;
    }

    private static List<BlockPos> box(int x0, int x1, int y0, int y1, int z0, int z1) {
        List<BlockPos> out = new ArrayList<>();
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++) out.add(new BlockPos(x, y, z));
        return out;
    }

    /** Âncora = voxel mais perto do centro da parte; depois busca em largura, para cada bloco novo encostar num já colocado. */
    static List<BlockPos> bfsOrder(List<BlockPos> box) {
        double cx = 0, cy = 0, cz = 0;
        for (BlockPos v : box) { cx += v.getX(); cy += v.getY(); cz += v.getZ(); }
        cx /= box.size(); cy /= box.size(); cz /= box.size();
        BlockPos anchor = box.get(0);
        double best = Double.MAX_VALUE;
        for (BlockPos v : box) {
            double d = v.distToCenterSqr(cx + 0.5, cy + 0.5, cz + 0.5);
            if (d < best) { best = d; anchor = v; }
        }
        Set<BlockPos> remaining = new HashSet<>(box);
        List<BlockPos> order = new ArrayList<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(anchor);
        remaining.remove(anchor);
        while (!queue.isEmpty()) {
            BlockPos v = queue.poll();
            order.add(v);
            for (Direction d : Direction.values()) {
                BlockPos n = v.relative(d);
                if (remaining.remove(n)) queue.add(n);
            }
        }
        if (!remaining.isEmpty()) {
            throw new IllegalStateException("Parte do golem desconectada: " + remaining);
        }
        return List.copyOf(order);
    }

    private GolemBlueprint() {}
}
