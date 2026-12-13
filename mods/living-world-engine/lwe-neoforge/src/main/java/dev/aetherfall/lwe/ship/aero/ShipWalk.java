package dev.aetherfall.lwe.ship.aero;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Onde se anda dentro da nave (no plot, que não se mexe): todos os andares, escadas, cabines e portas, e o caminho de
 * um lugar a outro por esses blocos. Antes a tripulação só conhecia uns 12 pontos no andar do timão e ia em linha
 * reta até eles; agora anda pelo barco como um Villager anda pela vila.
 */
final class ShipWalk {
    private ShipWalk() {}

    /** Mapa da nave, refeito de tempos em tempos (o convés muda: corda instalada, estrago, conserto). */
    static final class Grid {
        final Set<BlockPos> cells = new HashSet<>();
        /** Lugar na amurada e o lado de fora (para onde se olha). */
        final List<Rail> rails = new ArrayList<>();
        /** Baú ou barril e onde ficar de pé para mexer nele. */
        final List<Chest> chests = new ArrayList<>();
        long builtAt;
    }

    record Rail(BlockPos cell, Direction out) {}

    record Chest(BlockPos cell, BlockPos box) {}

    private static final int REBUILD = 400;
    private static final Direction[] H = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

    @Nullable
    static Grid grid(ServerLevel level, AeroShip ship, long now) {
        if (ship.walkGrid != null && now - ship.walkGrid.builtAt < REBUILD) return ship.walkGrid;
        if (ship.designPos.isEmpty()) return null;
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (BlockPos p : ship.designPos) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        if (!level.isLoaded(new BlockPos(x0, y0, z0))) return ship.walkGrid;
        Grid g = new Grid();
        g.builtAt = now;
        for (BlockPos p : BlockPos.betweenClosed(x0 - 1, y0, z0 - 1, x1 + 1, y1 + 1, z1 + 1))
            if (walkable(level, p)) g.cells.add(p.immutable());
        // Beirada sem amurada (do lado, o vazio até lá embaixo): ninguém anda ali, senão cai de verdade.
        Set<BlockPos> all = new HashSet<>(g.cells);
        g.cells.removeIf(c -> !nearPost(ship, c) && dropBeside(level, all, c));
        // Fica só a parte ligada ao convés do timão. A maior parte plana da Akis é o topo do balão: escolhendo a maior,
        // a tripulação ia passear lá em cima, saindo pela beirada do convés (e caindo).
        if (ship.post != null) g.cells.removeIf(c -> c.getY() > ship.post.getY() + 2); // o balão fica bem acima do timão
        // A parte ligada ao timão (se ele está no mapa); senão a maior.
        Set<BlockPos> main = ship.post != null && g.cells.stream().anyMatch(c -> nearPost(ship, c))
                ? reachable(level, g.cells, ship.post) : largest(level, g.cells);
        g.cells.retainAll(main);
        for (BlockPos c : g.cells) {
            for (Direction d : H) {
                BlockPos n = c.relative(d);
                if (g.cells.contains(n)) continue;
                BlockState s = level.getBlockState(n);
                if (s.getBlock() instanceof Container || level.getBlockEntity(n) instanceof Container) {
                    if (!g.cells.contains(n.above())) g.chests.add(new Chest(c, n.immutable())); // barril de piso não conta
                    continue;
                }
                // Amurada: um bloco baixo (cerca, muro, tábua) e depois dele o vazio.
                BlockPos beyond = n.relative(d);
                boolean rail = !s.getCollisionShape(level, n).isEmpty() && level.getBlockState(n.above()).getCollisionShape(level, n.above()).isEmpty();
                boolean open = level.getBlockState(beyond).isAir() && level.getBlockState(beyond.below()).isAir();
                if (rail && open) g.rails.add(new Rail(c, d));
            }
        }
        if (ship.walkGrid == null) {
            java.util.TreeMap<Integer, Integer> floors = new java.util.TreeMap<>();
            for (BlockPos c : g.cells) floors.merge(c.getY() - (ship.post == null ? 0 : ship.post.getY()), 1, Integer::sum);
            dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: nave {}: mapa do convés com {} lugares (andar relativo ao timão → lugares: {}), {} na amurada, {} baús",
                    ship.id, g.cells.size(), floors, g.rails.size(), g.chests.size());
        }
        ship.walkGrid = g;
        return g;
    }

    static boolean walkable(ServerLevel level, BlockPos p) {
        if (!passable(level, p) || !passable(level, p.above())) return false;
        BlockPos b = p.below();
        BlockState s = level.getBlockState(b);
        if (s.getBlock() instanceof DoorBlock) return false;
        VoxelShape sh = s.getCollisionShape(level, b);
        if (sh.isEmpty()) return false;
        double top = sh.max(Direction.Axis.Y);
        return top >= 0.45 && top <= 1.0;
    }

    static boolean passable(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock) return true;
        return s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty();
    }

    /**
     * Beirada perigosa: ao lado, dá para passar e o chão some (pisar ali é descer), sem que lá embaixo seja um degrau
     * ou escada do próprio convés. Antes contava só "3 blocos de vazio": em cima da parede do casco da Akis o casco se
     * alarga logo abaixo, a checagem achava seguro, e quem pisava ali escorregava pelo lado de fora e caía.
     */
    private static boolean dropBeside(ServerLevel level, Set<BlockPos> all, BlockPos c) {
        for (Direction d : H) {
            // Anda para fora: batendo em amurada/parede é seguro; se o chão some antes (sem ser escada), é beirada.
            for (int k = 1; k <= 4; k++) {
                BlockPos n = c.relative(d, k);
                if (!passable(level, n) || !passable(level, n.above())) break;
                if (all.contains(n.below())) break; // escada descendo
                if (level.getBlockState(n.below()).getCollisionShape(level, n.below()).isEmpty()) return true;
            }
        }
        return false;
    }

    /** Perto do timão, da portinhola ou da manivela: a tripulação precisa chegar lá, fica sempre no mapa. */
    private static boolean nearPost(AeroShip ship, BlockPos c) {
        for (BlockPos p : new BlockPos[] {ship.post, ship.board, ship.crankPost})
            if (p != null && c.getY() == p.getY() && Math.abs(c.getX() - p.getX()) <= 2 && Math.abs(c.getZ() - p.getZ()) <= 2) return true;
        return false;
    }

    /** As células ligadas (andando) à que fica mais perto do posto do capitão. */
    private static Set<BlockPos> reachable(ServerLevel level, Set<BlockPos> cells, @Nullable BlockPos post) {
        if (post == null) return largest(level, cells);
        BlockPos start = null;
        double bd = 16;
        for (BlockPos c : cells) {
            double d = c.distSqr(post);
            if (d < bd) { bd = d; start = c; }
        }
        if (start == null) return new HashSet<>();
        Set<BlockPos> part = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(start);
        part.add(start);
        while (!q.isEmpty()) for (BlockPos n : neighbours(level, cells, q.poll())) if (part.add(n)) q.add(n);
        return part;
    }

    private static Set<BlockPos> largest(ServerLevel level, Set<BlockPos> cells) {
        Set<BlockPos> seen = new HashSet<>(), best = new HashSet<>();
        for (BlockPos start : cells) {
            if (seen.contains(start)) continue;
            Set<BlockPos> part = new HashSet<>();
            ArrayDeque<BlockPos> q = new ArrayDeque<>();
            q.add(start);
            seen.add(start);
            while (!q.isEmpty()) {
                BlockPos c = q.poll();
                part.add(c);
                for (BlockPos n : neighbours(level, cells, c)) if (seen.add(n)) q.add(n);
            }
            if (part.size() > best.size()) best = part;
        }
        return best;
    }

    /** Vizinhos andáveis: dos lados, um degrau acima (com espaço para a cabeça) ou abaixo. */
    static List<BlockPos> neighbours(ServerLevel level, Set<BlockPos> cells, BlockPos c) {
        List<BlockPos> out = new ArrayList<>(4);
        for (Direction d : H) {
            BlockPos n = c.relative(d);
            if (cells.contains(n)) out.add(n);
            else if (cells.contains(n.above()) && passable(level, c.above(2))) out.add(n.above());
            else if (cells.contains(n.below()) && passable(level, n.above())) out.add(n.below());
        }
        return out;
    }

    /** Caminho (sem o ponto de partida) de {@code from} até {@code to}, ou nulo. */
    @Nullable
    static List<BlockPos> path(ServerLevel level, Grid g, BlockPos from, BlockPos to) {
        if (!g.cells.contains(from) || !g.cells.contains(to)) return null;
        if (from.equals(to)) return new ArrayList<>();
        Map<BlockPos, BlockPos> prev = new HashMap<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(from);
        prev.put(from, from);
        int budget = 6000;
        while (!q.isEmpty() && budget-- > 0) {
            BlockPos c = q.poll();
            if (c.equals(to)) break;
            for (BlockPos n : neighbours(level, g.cells, c)) if (!prev.containsKey(n)) { prev.put(n, c); q.add(n); }
        }
        if (!prev.containsKey(to)) return null;
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos c = to; !c.equals(from); c = prev.get(c)) out.add(0, c);
        return out;
    }

    /** O bloco andável mais perto de um ponto do plot (onde a pessoa está agora). */
    @Nullable
    static BlockPos nearest(Grid g, net.minecraft.world.phys.Vec3 plot) {
        BlockPos best = null;
        double bd = 9;
        for (BlockPos c : g.cells) {
            double d = c.distToCenterSqr(plot.x, plot.y + 0.5, plot.z);
            if (d < bd) { bd = d; best = c; }
        }
        return best;
    }

    /** Desenho do mapa por andar (para depurar): . andável, R amurada, C baú, H posto do capitão, # bloco sólido. */
    static String draw(ServerLevel level, AeroShip ship, Grid g) {
        if (g.cells.isEmpty()) return "mapa vazio";
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        java.util.TreeSet<Integer> ys = new java.util.TreeSet<>();
        for (BlockPos c : g.cells) { x0 = Math.min(x0, c.getX()); x1 = Math.max(x1, c.getX()); z0 = Math.min(z0, c.getZ()); z1 = Math.max(z1, c.getZ()); ys.add(c.getY()); }
        for (BlockPos c : new BlockPos[] {ship.board, ship.crankPost}) if (c != null) { x0 = Math.min(x0, c.getX()); x1 = Math.max(x1, c.getX()); z0 = Math.min(z0, c.getZ()); z1 = Math.max(z1, c.getZ()); ys.add(c.getY()); }
        Set<BlockPos> rails = new HashSet<>();
        for (Rail r : g.rails) rails.add(r.cell());
        StringBuilder sb = new StringBuilder();
        for (int y : ys.descendingSet()) {
            sb.append("\nandar ").append(ship.post == null ? y : y - ship.post.getY()).append(" (x ").append(x0).append("..").append(x1).append(")\n");
            for (int z = z0 - 1; z <= z1 + 1; z++) {
                for (int x = x0 - 1; x <= x1 + 1; x++) {
                    BlockPos p = new BlockPos(x, y, z);
                    char ch = ' ';
                    if (p.equals(ship.board)) ch = 'B';
                    else if (p.equals(ship.crankPost)) ch = 'K';
                    else if (p.equals(ship.post)) ch = 'H';
                    else if (rails.contains(p)) ch = 'R';
                    else if (g.cells.contains(p)) ch = '.';
                    else if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) ch = '#';
                    else if (!level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) ch = '_';
                    sb.append(ch);
                }
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    /** O lugar andável mais perto de um posto no mesmo andar (um bloco acima ou abaixo vale); senão, o mais perto. */
    @Nullable
    static BlockPos nearestSameFloor(Grid g, BlockPos post) {
        BlockPos best = null;
        double bd = 16;
        for (BlockPos c : g.cells) {
            if (Math.abs(c.getY() - post.getY()) > 1) continue;
            double dx = c.getX() - post.getX(), dz = c.getZ() - post.getZ(), d = dx * dx + dz * dz;
            if (d < bd) { bd = d; best = c; }
        }
        return best != null ? best : nearest(g, net.minecraft.world.phys.Vec3.atBottomCenterOf(post));
    }

    /** Abre uma porta (ou portão) no caminho; quem chama fecha depois. */
    static boolean open(ServerLevel level, BlockPos p, boolean open) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof DoorBlock door) {
            if (door.isOpen(s) != open) door.setOpen(null, level, s, p, open);
            return true;
        }
        if (s.getBlock() instanceof FenceGateBlock && s.getValue(BlockStateProperties.OPEN) != open) {
            level.setBlock(p, s.setValue(BlockStateProperties.OPEN, open), 10);
            return true;
        }
        return false;
    }
}
