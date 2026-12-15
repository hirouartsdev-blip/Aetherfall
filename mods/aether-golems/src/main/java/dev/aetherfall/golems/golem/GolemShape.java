package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.golem.GolemBlueprint.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.joml.Vector3d;

import java.util.*;

/**
 * A forma do golem num tamanho ({@code scale}): o mesmo desenho do {@link GolemBlueprint} (feito para o golem
 * grande, escala 1), redesenhado em blocos maiores ou menores. Escala 1 é exatamente o golem de sempre.
 * <p>
 * Tudo que depende do tamanho mora aqui: os blocos de cada parte, a altura dos pés, onde ficam o punho, o pé e os
 * olhos. Os ângulos das juntas não mudam com o tamanho; as distâncias (pivôs e deslocamentos da pose) escalam.
 */
public final class GolemShape {

    /** Uma parte do corpo neste tamanho. */
    public static final class Geo {
        public final Part part;
        public final List<BlockPos> voxels;
        public final BlockPos anchor;
        public final List<BlockPos> growthOrder;
        public final Vector3d gap;
        private final Set<BlockPos> set;
        private final double scale;

        Geo(Part part, List<BlockPos> voxels, Vector3d gap, double scale) {
            this.part = part;
            this.voxels = voxels;
            this.anchor = voxels.get(0);
            this.gap = gap;
            this.scale = scale;
            this.set = Set.copyOf(voxels);
            List<BlockPos> g = new ArrayList<>(voxels);
            g.sort(Comparator.comparingDouble(v -> v.distSqr(anchor)));
            this.growthOrder = List.copyOf(g);
        }

        public boolean contains(BlockPos v) { return set.contains(v); }

        /** Centro do voxel com a folga da junta, no espaço do golem (antes da pose), já no tamanho. */
        public Vector3d local(BlockPos v) {
            return new Vector3d(v.getX(), v.getY(), v.getZ()).add(gap);
        }

        /** O voxel equivalente no golem de escala 1 (para as regras de acabamento: topo, mão, pé…). */
        public BlockPos unit(BlockPos v) {
            if (scale == 1.0) return v;
            BlockPos u = new BlockPos((int) Math.round(v.getX() / scale), (int) Math.round(v.getY() / scale), (int) Math.round(v.getZ() / scale));
            if (part.contains(u)) return u;
            BlockPos best = part.anchor;
            double bd = Double.MAX_VALUE;
            for (BlockPos p : part.voxels) {
                double d = p.distToCenterSqr(v.getX() / scale + 0.5, v.getY() / scale + 0.5, v.getZ() / scale + 0.5);
                if (d < bd) { bd = d; best = p; }
            }
            return best;
        }
    }

    public final double scale;
    private final EnumMap<Part, Geo> geo = new EnumMap<>(Part.class);
    private final int footLayer;
    private final double feetY;
    private final List<BlockPos> footprint = new ArrayList<>();
    private final BlockPos eyeL, eyeR;
    private final int total;

    private static final Map<Integer, GolemShape> CACHE = new HashMap<>();

    /** Menor e maior tamanho aceitos (escala 1 = o golem grande de sempre). */
    public static final double MIN_SCALE = 0.3, MAX_SCALE = 1.25;

    /** A forma no tamanho pedido (arredondado a 0,05, para reaproveitar). */
    public static synchronized GolemShape of(double scale) {
        int key = (int) Math.round(Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale)) * 20);
        return CACHE.computeIfAbsent(key, k -> new GolemShape(k / 20.0));
    }

    private GolemShape(double scale) {
        this.scale = scale;
        // a folga entre as partes é física (o Sable faz as partes colidirem): ela não encolhe com o golem
        EnumMap<Part, List<BlockPos>> raw = new EnumMap<>(Part.class);
        for (Part p : Part.values()) raw.put(p, scale == 1.0 ? p.voxels : resample(p, scale));
        if (scale != 1.0) keepClearance(raw, scale);
        if (scale != 1.0) symmetrize(raw);
        for (Part p : Part.values()) geo.put(p, new Geo(p, raw.get(p), jointGap(p, scale), scale));
        int low = Integer.MAX_VALUE;
        for (Part p : new Part[]{Part.SHIN_LEFT, Part.SHIN_RIGHT}) for (BlockPos v : geo.get(p).voxels) low = Math.min(low, v.getY());
        footLayer = low;
        feetY = low - 0.5;
        for (Part p : new Part[]{Part.SHIN_LEFT, Part.SHIN_RIGHT}) for (BlockPos v : geo.get(p).voxels) if (v.getY() == low) footprint.add(v);
        eyeL = nearestIn(geo.get(Part.HEAD), GolemBlueprint.EYE_LEFT);
        eyeR = nearestIn(geo.get(Part.HEAD), GolemBlueprint.EYE_RIGHT);
        int n = 0;
        for (Geo g : geo.values()) n += g.voxels.size();
        total = n;
        if (scale != 1.0) dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] forma na escala {}: {} blocos, folga mínima entre partes {} (golem grande {})",
                scale, total, String.format("%.2f", minClearance(rawOf(), scale)), String.format("%.2f", unitClearance));
    }

    /**
     * Redesenhar em outro tamanho arredonda diferente nos dois lados (x negativo e positivo), e o golem saía com um
     * braço ou uma perna mais magra. Aqui o lado direito vira o espelho exato do esquerdo, e o tronco e a cabeça
     * ficam só com os blocos que têm par do outro lado.
     */
    private static void symmetrize(EnumMap<Part, List<BlockPos>> raw) {
        for (Part p : Part.values()) {
            String n = p.name();
            if (n.endsWith("_LEFT")) {
                Part r = Part.valueOf(n.substring(0, n.length() - 5) + "_RIGHT");
                List<BlockPos> m = new ArrayList<>();
                for (BlockPos v : raw.get(p)) m.add(new BlockPos(-v.getX(), v.getY(), v.getZ()));
                raw.put(r, m);
            } else if (!n.endsWith("_RIGHT")) {
                Set<BlockPos> set = new HashSet<>(raw.get(p));
                List<BlockPos> keep = new ArrayList<>();
                for (BlockPos v : raw.get(p)) if (set.contains(new BlockPos(-v.getX(), v.getY(), v.getZ()))) keep.add(v);
                if (!keep.isEmpty()) raw.put(p, keep);
            }
        }
    }

    /** Onde fica o voxel (centro) no espaço do golem, com a folga da junta, neste tamanho. */
    private static Vector3d at(Part p, BlockPos v, double scale) {
        return new Vector3d(v.getX(), v.getY(), v.getZ()).add(jointGap(p, scale));
    }

    /** A folga da junta: a do golem grande, sempre (ela tem que caber entre corpos físicos). */
    private static Vector3d jointGap(Part p, double scale) {
        return new Vector3d(p.gap);
    }

    /** Menor folga entre blocos de partes diferentes no golem grande (o quanto o desenho original deixa de espaço). */
    private static double unitClearance = Double.NaN;

    private static double chebyshev(Vector3d a, Vector3d b) {
        return Math.max(Math.abs(a.x - b.x), Math.max(Math.abs(a.y - b.y), Math.abs(a.z - b.z)));
    }

    private static double minClearance(EnumMap<Part, List<BlockPos>> parts, double scale) {
        double best = Double.MAX_VALUE;
        Part[] ps = Part.values();
        for (int i = 0; i < ps.length; i++) for (int j = i + 1; j < ps.length; j++)
            for (BlockPos a : parts.get(ps[i])) {
                Vector3d wa = at(ps[i], a, scale);
                for (BlockPos b : parts.get(ps[j])) best = Math.min(best, chebyshev(wa, at(ps[j], b, scale)) - 1.0);
            }
        return best;
    }

    /**
     * Tira dos membros (as partes que vêm depois na lista: braços, pernas) os blocos que ficaram encostados numa parte
     * vizinha ao redesenhar no tamanho novo, para sobrar pelo menos a mesma folga do golem grande. Sem isso as partes
     * do golem pequeno se empurram e as canelas enroscam.
     */
    private static void keepClearance(EnumMap<Part, List<BlockPos>> raw, double scale) {
        synchronized (GolemShape.class) {
            if (Double.isNaN(unitClearance)) {
                EnumMap<Part, List<BlockPos>> unit = new EnumMap<>(Part.class);
                for (Part p : Part.values()) unit.put(p, p.voxels);
                unitClearance = Math.max(0.0, minClearance(unit, 1.0));
            }
        }
        Part[] ps = Part.values();
        for (int j = 1; j < ps.length; j++) {
            List<BlockPos> keep = new ArrayList<>();
            for (BlockPos b : raw.get(ps[j])) {
                Vector3d wb = at(ps[j], b, scale);
                boolean ok = true;
                for (int i = 0; i < j && ok; i++)
                    for (BlockPos a : raw.get(ps[i])) if (chebyshev(at(ps[i], a, scale), wb) - 1.0 < unitClearance - 1e-6) { ok = false; break; }
                if (ok) keep.add(b);
            }
            if (keep.isEmpty()) keep.add(raw.get(ps[j]).get(0));
            raw.put(ps[j], GolemBlueprint.bfsOrder(largestComponent(new HashSet<>(keep))));
        }
    }

    private EnumMap<Part, List<BlockPos>> rawOf() {
        EnumMap<Part, List<BlockPos>> m = new EnumMap<>(Part.class);
        for (Part p : Part.values()) m.put(p, geo.get(p).voxels);
        return m;
    }

    public Geo geo(Part p) { return geo.get(p); }

    /** Base dos pés, relativa ao núcleo (−10,5 no golem grande). */
    public double feetY() { return feetY; }

    /** Altura (y do voxel) da sola do pé. */
    public int footLayer() { return footLayer; }

    /** Blocos da sola dos dois pés (para proteger o chão embaixo deles). */
    public List<BlockPos> footprint() { return footprint; }

    public BlockPos eye(boolean left) { return left ? eyeL : eyeR; }

    public int totalBlocks() { return total; }

    /** Um ponto do desenho grande (escala 1) trazido para este tamanho, em coordenadas de voxel. */
    public Vector3d point(double x, double y, double z) { return new Vector3d(x, y, z).mul(scale); }

    /** O voxel da parte mais perto de um ponto do desenho grande. */
    private BlockPos nearestIn(Geo g, BlockPos unit) {
        BlockPos want = new BlockPos((int) Math.round(unit.getX() * scale), (int) Math.round(unit.getY() * scale), (int) Math.round(unit.getZ() * scale));
        if (g.contains(want)) return want;
        BlockPos best = g.anchor;
        double bd = Double.MAX_VALUE;
        for (BlockPos v : g.voxels) {
            double d = v.distSqr(want);
            if (d < bd) { bd = d; best = v; }
        }
        return best;
    }

    /**
     * Redesenha a parte no tamanho: cada bloco do golem novo olha o bloco do desenho grande que fica no mesmo lugar
     * (vizinho mais perto). Pedacinhos soltos (um dedo fino que se separou) são descartados: só fica o maior pedaço
     * inteiro, para a parte ser um corpo só.
     */
    private static List<BlockPos> resample(Part p, double s) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos v : p.voxels) {
            minX = Math.min(minX, v.getX()); minY = Math.min(minY, v.getY()); minZ = Math.min(minZ, v.getZ());
            maxX = Math.max(maxX, v.getX()); maxY = Math.max(maxY, v.getY()); maxZ = Math.max(maxZ, v.getZ());
        }
        Set<BlockPos> out = new HashSet<>();
        for (int x = (int) Math.floor((minX - 0.5) * s) - 1; x <= (int) Math.ceil((maxX + 0.5) * s) + 1; x++)
            for (int y = (int) Math.floor((minY - 0.5) * s) - 1; y <= (int) Math.ceil((maxY + 0.5) * s) + 1; y++)
                for (int z = (int) Math.floor((minZ - 0.5) * s) - 1; z <= (int) Math.ceil((maxZ + 0.5) * s) + 1; z++) {
                    // cobertura: quanto do bloco novo cai dentro do desenho grande (3x3x3 amostras). Com um quarto ou mais,
                    // o bloco entra: golens pequenos ficam robustos em vez de virar um esqueleto de membros finos.
                    int in = 0;
                    for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) {
                        double sx = (x - 1.0 / 3 + i / 3.0) / s, sy = (y - 1.0 / 3 + j / 3.0) / s, sz = (z - 1.0 / 3 + k / 3.0) / s;
                        if (p.contains(new BlockPos(sym(sx), sym(sy), sym(sz)))) in++;
                    }
                    if (in >= 7) out.add(new BlockPos(x, y, z));
                }
        if (out.isEmpty()) {
            out.add(new BlockPos((int) Math.round(p.anchor.getX() * s), (int) Math.round(p.anchor.getY() * s), (int) Math.round(p.anchor.getZ() * s)));
        }
        return GolemBlueprint.bfsOrder(largestComponent(out));
    }

    /** Arredonda com o meio indo para longe do zero dos dois lados: o lado direito sai espelho exato do esquerdo. */
    private static int sym(double v) {
        return (int) (Math.signum(v) * Math.floor(Math.abs(v) + 0.5));
    }

    private static List<BlockPos> largestComponent(Set<BlockPos> all) {
        Set<BlockPos> left = new HashSet<>(all);
        List<BlockPos> best = List.of();
        while (!left.isEmpty()) {
            BlockPos start = left.iterator().next();
            List<BlockPos> comp = new ArrayList<>();
            Deque<BlockPos> q = new ArrayDeque<>();
            q.add(start);
            left.remove(start);
            while (!q.isEmpty()) {
                BlockPos v = q.poll();
                comp.add(v);
                for (Direction d : Direction.values()) {
                    BlockPos n = v.relative(d);
                    if (left.remove(n)) q.add(n);
                }
            }
            if (comp.size() > best.size()) best = comp;
        }
        return best;
    }
}
