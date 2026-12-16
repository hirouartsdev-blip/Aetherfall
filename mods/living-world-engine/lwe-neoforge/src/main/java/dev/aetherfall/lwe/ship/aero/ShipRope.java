package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.core.LweServer;
import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBehavior;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Embarque e desembarque pela corda.
 *
 * <p>A nave tem um carretel no costado, uma manivela no eixo dele e, na ponta da corda, um gancho solto
 * ({@link FreeRope}). Para descer: um tripulante sobe no gancho, outro gira a manivela e os dois descem juntos;
 * no chão, quem desceu finca um poste com um conector e amarra a corda (a nave fica ancorada). Os outros descem
 * pela corda, um de cada vez, e vão cuidar da vida em terra. Para subir: cada um volta ao pé da corda, sobe por
 * ela e, lá em cima, dá um pulo para o convés. O último solta a corda do poste, recolhe o poste e sobe no gancho
 * enquanto a manivela enrola a corda.
 *
 * <p>Ninguém que está na corda, em terra ou na manivela recebe ordens do {@link ShipCrew} até terminar.
 */
public final class ShipRope {
    private ShipRope() {}

    public enum Phase { STOWED, SETTLING, RIDER_TO_HOOK, LOWERING, TYING, SLACKING, MOORED, UNTYING, RAISING }

    /** Folga da corda depois de amarrar (blocos além da distância reta): a nave flutua reta, sem ser puxada. */
    private static final double SLACK = 1.5;

    /**
     * Folga que a corda amarrada deve ter: quanto mais alta a nave, mais ela balança e anda com o vento e o queimador,
     * então mais corda sobrando (um quarto da altura, no mínimo 3 blocos). Sem isso a corda fica esticada e puxa a
     * nave para o poste.
     */
    static double slackFor(double drop) {
        return Math.max(3, SLACK + 0.25 * Math.max(0, drop));
    }

    /** Escalada pela corda: blocos por tick. */
    private static final double SLIDE = 0.11, CLIMB = 0.085;
    /** Os pés ficam este tanto abaixo do ponto da corda em que a mão está. */
    private static final Vec3 HANG = new Vec3(0, -1.15, 0);
    /** Em pé em cima do gancho. */
    private static final Vec3 ON_HOOK = new Vec3(0, 0.3, 0);
    /** Quanto o corpo fica para fora da corda (o peito encostado nela). */
    private static final double GRIP = 0.32;

    private enum Step { TO_EDGE, TO_ROPE, ON_ROPE, JUMP, LAND, WALK_TO_ROPE }

    private static final class Climber {
        final UUID id;
        final boolean down;
        Step step;
        double s; // distância ao longo da corda, a partir do carretel
        @Nullable Vec3 apex; // ponto mais alto do pulo para o convés (fixo, para o alvo não ficar mudando)
        boolean pastApex;
        @Nullable Vec3 hop; // pulo extra para dentro do convés (ficou enroscado na borda)
        int walkStuck; // ticks andando até a corda sem chegar mais perto
        double walkBest = Double.MAX_VALUE;

        Climber(UUID id, boolean down) {
            this.id = id;
            this.down = down;
            this.step = down ? Step.TO_EDGE : Step.WALK_TO_ROPE;
        }
    }

    static final class Op {
        Phase phase = Phase.STOWED;
        UUID cranker, rider;
        final Deque<UUID> down = new ArrayDeque<>(), up = new ArrayDeque<>();
        final List<Climber> climbing = new ArrayList<>();
        final Set<UUID> ashore = new HashSet<>();
        BlockPos post; // conector do poste em terra
        int timer, stall;
        boolean recall, riderAtEdge, paying, recallWhenMoored;
        @Nullable Vec3 apex;
        final Map<UUID, Long> stroll = new HashMap<>();
        double lastHookY = Double.NaN;
        /** Altitude de cruzeiro (para voltar depois) e altitude de ancorar (o convés a MOOR_HEIGHT do chão). */
        double cruiseY = Double.NaN, moorY = Double.NaN;
        @Nullable Vec3 lastHop; // pulo extra para dentro do convés
        int hops;
        @Nullable Vec3 nudgeAt; // para onde a nave anda para o gancho cair em chão livre
        int nudges;
        int settle;
        String status = "corda recolhida";
        @Nullable Vec3 lastVel;
        /** Quem gira a manivela fora do convés (enroscado do lado de fora): ticks assim e o pulo de volta. */
        int crankOff;
        /** Passageiros que ficam no destino (do último embark): quem ainda estava descendo também fica. */
        final Set<UUID> stay = new HashSet<>();
        /** Gancho enroscado ao recolher: quantas vezes deu folga, até quando, e há quanto tempo o gancho não sobe. */
        int snags, stuckT;
        long slackUntil;
        double bestHookY = Double.NaN;
        @Nullable Vec3 crankHop;
    }

    private static final Map<Integer, Op> OPS = new HashMap<>();

    /**
     * O que da corda precisa sobreviver a um reinício do servidor: nave atracada, o poste e quem está em terra.
     * Antes isso ficava só na memória: ao reiniciar, a nave achava que todos estavam a bordo e o pessoal que estava
     * na vila reaparecia no convés. Fases de manobra (descendo, subindo) não são guardadas: ao voltar, quem estava na
     * corda fica a bordo e a corda solta é recolhida (reelHanging).
     */
    @Nullable
    static net.minecraft.nbt.CompoundTag save(AeroShip ship) {
        Op o = OPS.get(ship.id);
        if (o == null || o.post == null || !(o.phase == Phase.MOORED || o.phase == Phase.TYING || o.phase == Phase.SLACKING)) return null;
        net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
        t.putLong("post", o.post.asLong());
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        java.util.Set<UUID> ashore = new java.util.LinkedHashSet<>(o.ashore);
        for (Climber c : o.climbing) ashore.add(c.id);
        if (o.rider != null) ashore.add(o.rider);
        for (UUID u : ashore) l.add(net.minecraft.nbt.NbtUtils.createUUID(u));
        t.put("ashore", l);
        if (o.rider != null) t.putUUID("rider", o.rider);
        if (o.cranker != null) t.putUUID("cranker", o.cranker);
        if (!Double.isNaN(o.cruiseY)) t.putDouble("cruise_y", o.cruiseY);
        if (!Double.isNaN(o.moorY)) t.putDouble("moor_y", o.moorY);
        t.putBoolean("recall", o.recall || o.recallWhenMoored);
        return t;
    }

    static void restore(AeroShip ship, net.minecraft.nbt.CompoundTag t) {
        Op o = new Op();
        o.phase = Phase.MOORED;
        o.post = BlockPos.of(t.getLong("post"));
        for (net.minecraft.nbt.Tag x : t.getList("ashore", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) o.ashore.add(net.minecraft.nbt.NbtUtils.loadUUID(x));
        if (t.hasUUID("rider")) o.rider = t.getUUID("rider");
        if (t.hasUUID("cranker")) o.cranker = t.getUUID("cranker");
        if (t.contains("cruise_y")) o.cruiseY = t.getDouble("cruise_y");
        if (t.contains("moor_y")) o.moorY = t.getDouble("moor_y");
        o.recallWhenMoored = t.getBoolean("recall");
        o.status = "nave atracada (depois de reiniciar)";
        OPS.put(ship.id, o);
    }

    /** Fase da corda agora (STOWED se nunca foi usada). */
    /** Ainda tem gente para descer ou descendo pela corda? */
    public static boolean descending(AeroShip ship) {
        Op o = OPS.get(ship.id);
        return o != null && (!o.down.isEmpty() || o.climbing.stream().anyMatch(c -> c.down));
    }

    /** Já chamou a tripulação de volta (esperando todos subirem)? */
    public static boolean recalling(AeroShip ship) {
        Op o = OPS.get(ship.id);
        return o != null && o.recall;
    }

    public static Phase phase(AeroShip ship) {
        Op o = OPS.get(ship.id);
        return o == null ? Phase.STOWED : o.phase;
    }

    /** Quem desceu e está em terra. */
    static Set<UUID> ashore(AeroShip ship) {
        Op o = OPS.get(ship.id);
        return o == null ? Set.of() : Set.copyOf(o.ashore);
    }

    static Op op(AeroShip ship) {
        return OPS.computeIfAbsent(ship.id, k -> new Op());
    }

    /** Este tripulante está por conta da corda (não recebe posto do {@link ShipCrew})? */
    static boolean busy(AeroShip ship, UUID id) {
        Op o = OPS.get(ship.id);
        if (o == null || o.phase == Phase.STOWED) return false;
        // O capitão que vai no gancho ainda pilota a descida da nave até ela parar.
        if (id.equals(o.rider) && o.phase == Phase.SETTLING && !ship.crew.isEmpty() && id.equals(ship.crew.get(0))) return false;
        if (id.equals(o.rider) || o.ashore.contains(id)) return true;
        // Quem gira a manivela fica nela o tempo todo da manobra (só em terra ancorada ele fica livre, a não ser soltando folga).
        if (id.equals(o.cranker) && (o.phase != Phase.MOORED || o.paying)) return true;
        for (Climber c : o.climbing) if (c.id.equals(id)) return true;
        return false;
    }

    public static String status(ServerLevel level, AeroShip ship) {
        Op o = OPS.get(ship.id);
        if (ship.winch == null) return "sem corda";
        String where = AeroShips.worldPos(level, ship, ship.winch)
                .map(v -> String.format(java.util.Locale.ROOT, " · carretel em %.1f %.1f %.1f", v.x, v.y, v.z)).orElse("");
        BlockPos end = FreeRope.otherEnd(level, ship.winch);
        String ends = " · gancho " + (ship.hook == null ? "nenhum" : ship.hook.toShortString() + (FreeRope.isHook(level, ship.hook) ? "" : " (morto)"))
                + " · ponta da corda " + (end == null ? "nenhuma" : end.toShortString());
        return (o == null ? "corda recolhida" : o.status + (o.ashore.isEmpty() ? "" : " · " + o.ashore.size() + " em terra")) + where + ends;
    }

    // ------------------------------------------------------------------ instalação

    private static BlockState block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    /** Põe carretel, manivela e gancho num lado do convés com queda livre embaixo. */
    public static String install(ServerLevel level, AeroShip ship) {
        if (ship.winch != null) return "a nave já tem corda";
        String b = installUnderBalloon(level, ship);
        if (b != null) return b;
        BlockState base = block("simulated:rope_winch");
        if (base.hasProperty(DirectionalBlock.FACING)) base = base.setValue(DirectionalBlock.FACING, Direction.DOWN);
        // Só o convés aonde se chega andando do timão. A Starter tem uma plataforma solta do lado (em cima da carga da
        // hélice), sem chão até o convés: o carretel ia para lá (o lugar mais longe do timão) e ninguém alcançava a
        // portinhola; a nave ficava parada esperando (teste no pack, 2026-12-16).
        java.util.Set<BlockPos> deck = walkableDeck(level, ship);
        BlockPos best = null, bestCrank = null, bestStand = null;
        Direction bestDir = null;
        double bestScore = -1;
        // Carretel do lado de fora da amurada, com a queda livre embaixo; o eixo dele aponta para dentro do barco,
        // a manivela fica no convés, encostada nele, e quem gira fica de pé no convés, atrás da manivela.
        for (BlockPos d : deck) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos w = d.relative(dir);
                // Cerca, lanterna, alçapão da amurada: sai para dar lugar ao carretel (vira a portinhola).
                if (!decor(level.getBlockState(w))) continue;
                boolean clear = true;
                for (int k = 1; k <= 10 && clear; k++) clear = level.getBlockState(w.below(k)).isAir();
                if (!clear) continue;
                BlockPos stand = d.relative(dir.getOpposite());
                boolean standOk = standable(level, stand);
                if (!standOk || stand.equals(ship.post) || stand.equals(ship.helm)) continue;
                double score = d.distSqr(ship.helm); // longe do timão, para não atrapalhar o capitão
                if (score > bestScore) {
                    bestScore = score;
                    best = w;
                    bestCrank = d;
                    bestStand = stand;
                    bestDir = dir;
                }
            }
        }
        if (best == null) {
            // Casco mais largo que o convés (a gôndola do Akis tem cabine embaixo): o carretel fica dois blocos para
            // fora, a manivela no lugar da amurada, e quem gira fica de pé no convés.
            for (BlockPos d : deck) {
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos c = d.relative(dir), w = c.relative(dir);
                    // A manivela pode ficar no lugar da amurada fina (painel do Create, na Starter): o convés de três
                    // casas da Starter não tem outro lugar com queda livre do lado (teste no pack, 2026-12-16).
                    if (!(decor(level.getBlockState(c)) || railing(level.getBlockState(c))) || !level.getBlockState(c.above()).isAir() || !decor(level.getBlockState(w))) continue;
                    boolean clear = true;
                    for (int k = 1; k <= 10 && clear; k++) clear = level.getBlockState(w.below(k)).isAir();
                    if (!clear || d.equals(ship.post) || d.equals(ship.helm) || !standable(level, d)) continue;
                    double score = d.distSqr(ship.helm);
                    if (score > bestScore) {
                        bestScore = score;
                        best = w;
                        bestCrank = c;
                        bestStand = d;
                        bestDir = dir;
                    }
                }
            }
        }
        if (best == null) {
            // Convés estreito (a Starter: só o topo do baú de carga, dois blocos de largura): não cabe quem gira atrás
            // da manivela. A manivela fica na beirada, presa no carretel por fora, e quem gira fica ao lado dela.
            for (BlockPos d : deck) {
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos w = d.relative(dir);
                    if (!decor(level.getBlockState(w)) || d.equals(ship.post) || d.equals(ship.helm)) continue;
                    boolean clear = true;
                    for (int k = 1; k <= 10 && clear; k++) clear = level.getBlockState(w.below(k)).isAir();
                    if (!clear) continue;
                    for (Direction sd : new Direction[]{dir.getClockWise(), dir.getCounterClockWise()}) {
                        BlockPos stand = d.relative(sd);
                        if (!deck.contains(stand) || !standable(level, stand) || stand.equals(ship.post) || stand.equals(ship.helm)) continue;
                        double score = d.distSqr(ship.helm);
                        if (score > bestScore) {
                            bestScore = score;
                            best = w;
                            bestCrank = d;
                            bestStand = stand;
                            bestDir = dir;
                        }
                    }
                }
            }
        }
        if (best == null) {
            StringBuilder why = new StringBuilder();
            for (BlockPos d : ship.deck) why.append(' ').append(d.getX() - ship.helm.getX()).append(',').append(d.getY() - ship.helm.getY())
                    .append(',').append(d.getZ() - ship.helm.getZ());
            return "não achei lugar no costado com queda livre embaixo e convés atrás (convés, contando do timão:" + why + ")";
        }
        BlockState ws = null;
        for (BlockState cand : base.getBlock().getStateDefinition().getPossibleStates()) {
            if (cand.hasProperty(DirectionalBlock.FACING) && cand.getValue(DirectionalBlock.FACING) != Direction.DOWN) continue;
            if (((IRotate) cand.getBlock()).getRotationAxis(cand) == bestDir.getAxis()) { ws = cand; break; }
        }
        if (ws == null) return "o carretel não gira nesse eixo";
        level.setBlock(best, ws, Block.UPDATE_ALL);
        // A manivela aponta para longe do bloco em que está presa (o carretel, do lado de fora).
        level.setBlock(bestCrank, block("create:hand_crank").setValue(DirectionalBlock.FACING, bestDir.getOpposite()), Block.UPDATE_ALL);
        ship.winch = best;
        ship.crank = bestCrank;
        ship.crankPost = bestStand;
        ship.board = bestStand;
        AeroShips.dirty();
        Vec3 below = FreeRope.worldPos(level, best.below(2));
        ship.hook = FreeRope.spawnHook(level, best, BlockPos.containing(below));
        AeroShips.dirty();
        return (ship.hook == null ? "carretel posto, mas o gancho não foi criado" : "carretel, manivela e gancho instalados na amurada")
                + " (embaixo do balão não coube: " + lastWhy + ")";
    }

    /**
     * As casas do convés ligadas, andando, à que fica mais perto do posto do capitão (vizinhas de lado, subindo ou
     * descendo um bloco). Sem posto, o convés inteiro.
     */
    static java.util.Set<BlockPos> walkableDeck(ServerLevel level, AeroShip ship) {
        java.util.Set<BlockPos> all = new java.util.HashSet<>(ship.deck);
        if (ship.post == null || all.isEmpty()) return all;
        // O lugar do capitão e os vizinhos dele não estão na lista do convés (são só dele), mas passa-se por ali.
        java.util.Set<BlockPos> graph = new java.util.HashSet<>(all);
        graph.add(ship.post);
        for (Direction dir : Direction.Plane.HORIZONTAL) graph.add(ship.post.relative(dir));
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        Deque<BlockPos> todo = new ArrayDeque<>();
        todo.add(ship.post);
        seen.add(ship.post);
        while (!todo.isEmpty()) {
            BlockPos c = todo.poll();
            for (Direction dir : Direction.Plane.HORIZONTAL)
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos n = c.relative(dir).offset(0, dy, 0);
                    if (graph.contains(n) && seen.add(n)) todo.add(n);
                }
        }
        seen.retainAll(all);
        // Mais o mapa de andar da tripulação (ShipWalk), que já é só a parte ligada ao timão. Na Starter a lista do
        // convés só tinha a plataforma solta; o piso de verdade, na frente do timão, está só no mapa.
        ShipWalk.Grid g = ShipWalk.grid(level, ship, level.getGameTime());
        if (g != null) for (BlockPos c : g.cells) if (!c.equals(ship.post)) seen.add(c);
        // Nada ligado (mapa estranho): fica com o convés inteiro, como antes.
        return seen.isEmpty() ? all : seen;
    }

    /**
     * Carretel pendurado embaixo da borda do balão, por fora da amurada: a corda passa rente ao convés e quem sobe
     * só dá um passo para dentro. Como o carretel fica lá em cima, a manivela fica no convés e o giro sobe por um eixo
     * vertical até uma caixa de engrenagens ao lado do carretel. Nulo se o balão não sobra por fora do casco.
     */
    /**
     * Dá para ficar de pé ali o tempo todo: chão firme embaixo (alçapão aberto da escotilha não conta, cai no porão)
     * e espaço livre para o corpo.
     */
    private static boolean standable(ServerLevel level, BlockPos p) {
        BlockPos below = p.below();
        return !level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty();
    }

    /** Enfeite que pode sair para abrir passagem (portinhola na amurada): cerca, corrente, lanterna, alçapão, grade. */
    /** Amurada fina que a manivela pode substituir (painel do Create). */
    private static boolean railing(BlockState st) {
        return BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath().equals("copycat_panel");
    }

    private static boolean decor(BlockState st) {
        if (st.isAir()) return true;
        String id = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
        return id.endsWith("fence") || id.endsWith("chain") || id.endsWith("lantern") || id.endsWith("trapdoor")
                || id.endsWith("pane") || id.equals("iron_bars") || id.endsWith("button") || id.endsWith("_wall") || id.endsWith("banner");
    }

    /** Primeiro bloco de verdade (não enfeite) acima de {@code p}, até {@code max}; -1 se não há. */
    private static int roof(ServerLevel level, BlockPos p, int max) {
        for (int k = 1; k <= max; k++) if (!decor(level.getBlockState(p.above(k)))) return k;
        return -1;
    }

    /**
     * Carretel pendurado embaixo do balão, em cima de uma portinhola aberta na amurada: a corda desce rente ao
     * casco e quem sobe entra pela portinhola, na altura do convés. Como o carretel fica lá em cima, a manivela fica
     * no convés e o giro sobe por um eixo vertical até uma caixa de engrenagens ao lado do carretel.
     * Nulo se não há balão em cima da amurada.
     */
    @Nullable
    private static String installUnderBalloon(ServerLevel level, AeroShip ship) {
        Map<String, Integer> why = new java.util.TreeMap<>();
        BlockState base = block("simulated:rope_winch");
        java.util.Set<BlockPos> deck = walkableDeck(level, ship);
        BlockPos bestD = null;
        Direction bestDir = null, bestSide = null;
        int bestTop = 0;
        double bestScore = -1;
        for (BlockPos d : deck) {
            if (d.equals(ship.post) || d.equals(ship.helm)) continue;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos floor = d.below(), out = d.relative(dir);
                int hd = roof(level, floor, 7), ho = roof(level, out.below(), 8); // contado a partir do piso
                if (hd < 0 || ho < 0) { why.merge("sem balão em cima", 1, Integer::sum); continue; }
                int top = Math.min(hd, ho) - 1; // nível (acima do piso) das caixas de engrenagens e do carretel
                if (top < 3) { why.merge("balão baixo", 1, Integer::sum); continue; }
                // A beirada (onde se embarca) fica livre até a caixa de engrenagens lá em cima.
                boolean ok = level.getBlockState(d).isAir() && level.getBlockState(d.above()).isAir();
                for (int k = 1; k <= top && ok; k++) ok = decor(level.getBlockState(floor.above(k)));
                if (!ok) { why.merge("beirada ocupada", 1, Integer::sum); continue; }
                // Queda livre por fora: só ar ou enfeite (a portinhola) até 10 blocos embaixo do convés.
                for (int k = -10; k <= top && ok; k++) ok = decor(level.getBlockState(out.below().above(k)));
                if (!ok || level.getBlockState(out.below()).isFaceSturdy(level, out.below(), Direction.UP)) { why.merge("casco no caminho", 1, Integer::sum); continue; }
                // A manivela fica ao lado da beirada, ao longo da amurada, com quem gira de pé atrás dela.
                Direction side = null;
                for (Direction sd : new Direction[]{dir.getClockWise(), dir.getCounterClockWise()}) {
                    BlockPos sf = floor.relative(sd);
                    if (level.getBlockState(sf).isAir() || roof(level, sf, 7) <= top) continue;
                    boolean col = true;
                    for (int k = 1; k <= top && col; k++) col = decor(level.getBlockState(sf.above(k)));
                    if (!col) continue;
                    BlockPos stand = sf.above().relative(dir.getOpposite());
                    boolean standOk = standable(level, stand);
                    if (!standOk || stand.equals(ship.post) || stand.equals(ship.helm)) continue;
                    side = sd;
                    break;
                }
                if (side == null) { why.merge("sem lugar para a manivela", 1, Integer::sum); continue; }
                double score = d.distSqr(ship.helm);
                if (score > bestScore) { bestScore = score; bestD = d; bestDir = dir; bestTop = top; bestSide = side; }
            }
        }
        lastWhy = why.toString();
        if (bestD == null) return null;
        BlockState ws = null;
        for (BlockState cand : base.getBlock().getStateDefinition().getPossibleStates()) {
            if (cand.hasProperty(DirectionalBlock.FACING) && cand.getValue(DirectionalBlock.FACING) != Direction.DOWN) continue;
            if (((IRotate) cand.getBlock()).getRotationAxis(cand) == bestDir.getAxis()) { ws = cand; break; }
        }
        if (ws == null) return null;
        var AXIS = net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
        BlockPos floor = bestD.below();
        BlockPos outFloor = floor.relative(bestDir);
        BlockPos sideFloor = floor.relative(bestSide);
        // Abre a portinhola: tira os enfeites da coluna por onde a corda passa (e da coluna da manivela).
        for (int k = -10; k < bestTop; k++) {
            BlockPos p = outFloor.above(k);
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        for (int k = 1; k <= bestTop; k++) {
            if (!level.getBlockState(sideFloor.above(k)).isAir()) level.setBlock(sideFloor.above(k), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (!level.getBlockState(floor.above(k)).isAir()) level.setBlock(floor.above(k), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        // Manivela (no convés, ao lado da beirada) → eixo vertical → caixa de engrenagens → caixa de engrenagens em
        // cima da beirada → carretel por fora da amurada.
        BlockPos winch = outFloor.above(bestTop);
        BlockPos gear = floor.above(bestTop);        // em cima da beirada: liga o carretel e a outra caixa
        BlockPos gear2 = sideFloor.above(bestTop);   // em cima da manivela: desce o giro pelo eixo
        level.setBlock(winch, ws, Block.UPDATE_ALL);
        level.setBlock(gear, block("create:gearbox").setValue(AXIS, Direction.Axis.Y), Block.UPDATE_ALL);
        level.setBlock(gear2, block("create:gearbox").setValue(AXIS, bestDir.getAxis()), Block.UPDATE_ALL);
        ship.ropeParts.clear();
        ship.ropeParts.add(gear);
        ship.ropeParts.add(gear2);
        for (int k = 2; k < bestTop; k++) {
            level.setBlock(sideFloor.above(k), block("create:shaft").setValue(AXIS, Direction.Axis.Y), Block.UPDATE_ALL);
            ship.ropeParts.add(sideFloor.above(k));
        }
        BlockPos crank = sideFloor.above(1);
        level.setBlock(crank, block("create:hand_crank").setValue(DirectionalBlock.FACING, Direction.DOWN), Block.UPDATE_ALL);
        ship.winch = winch;
        ship.crank = crank;
        ship.crankPost = crank.relative(bestDir.getOpposite());
        ship.board = bestD;
        AeroShips.dirty();
        // O gancho fica na portinhola, na altura do convés.
        ship.hook = FreeRope.spawnHook(level, winch, BlockPos.containing(FreeRope.worldPos(level, bestD.relative(bestDir))));
        AeroShips.dirty();
        return ship.hook == null ? "carretel posto embaixo do balão, mas o gancho não foi criado"
                : "carretel embaixo do balão, portinhola aberta na amurada, manivela ao lado, gancho pronto";
    }

    /** Por que a última instalação não coube embaixo do balão (para depurar modelos de nave). */
    static String lastWhy = "";

    /** Tira carretel, manivela e gancho (a corda some com eles). */
    public static String remove(ServerLevel level, AeroShip ship) {
        if (ship.winch == null) return "a nave não tem corda";
        Op o = OPS.get(ship.id);
        if (o != null && o.phase != Phase.STOWED) return "a corda está em uso";
        if (ship.hook != null) level.setBlock(ship.hook, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(ship.winch, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (ship.crank != null) level.setBlock(ship.crank, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        for (BlockPos p : ship.ropeParts) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        ship.ropeParts.clear();
        ship.winch = ship.crank = ship.crankPost = ship.hook = ship.board = null;
        AeroShips.dirty();
        return "carretel, manivela e gancho retirados";
    }

    // ------------------------------------------------------------------ ordens

    public static String disembark(ServerLevel level, AeroShip ship, int count) {
        return disembark(level, ship, count, List.of());
    }

    /**
     * Desce pela corda: {@code first} (passageiros, quando há) descem antes de todos, depois da tripulação até somar
     * {@code count}. Passageiro nunca gira a manivela nem desce no gancho: isso é serviço da tripulação.
     */
    public static String disembark(ServerLevel level, AeroShip ship, int count, List<UUID> first) {
        Op o = op(ship);
        if (ship.winch == null || ship.hook == null) return "a nave não tem corda com gancho";
        if (o.phase != Phase.STOWED) return "a corda já está em uso (" + o.status + ")";
        if (ship.board != null && ship.moorPost == null && !walkableDeck(level, ship).contains(ship.board)) {
            // Portinhola num pedaço do convés aonde não se chega andando (save antigo): reinstala antes de descer.
            String r = remove(level, ship) + "; " + install(level, ship);
            LivingWorld.LOG.info("Living World: nave {}: portinhola sem caminho do timão; corda reinstalada ({})", ship.id, r);
            if (ship.winch == null || ship.hook == null) return "a corda não coube no convés: " + r;
        }
        // Passageiros (transporte) não são tripulação: nunca giram a manivela nem vão no gancho, e só descem quando
        // vêm em {@code first} (no destino deles). Antes, na parada para reabastecer, um passageiro ia no gancho e
        // outro girava a manivela, e os dois ficavam em terra como se fossem marinheiros (teste no pack, 2026-12-16).
        Set<UUID> riders = ship.mission == null ? Set.of() : Set.copyOf(ship.mission.passengers);
        List<UUID> crew = new ArrayList<>();
        for (UUID id : ship.crew)
            if (body(id) != null && !first.contains(id) && !riders.contains(id) && !ship.fallen.contains(id)) crew.add(id); // quem caiu está em terra
        if (crew.size() < 2) return "tripulação pequena demais: precisa de alguém na manivela e de quem desça";
        // Todos podem descer, até o capitão; só quem gira a manivela (o último) fica no convés para puxar a corda.
        // Quem desce no gancho é o penúltimo; numa nave de dois, é o próprio capitão (ele pilota a descida antes).
        o.cranker = crew.get(crew.size() - 1);
        o.rider = crew.get(crew.size() - 2);
        o.down.clear();
        for (UUID id : first) if (body(id) != null) o.down.add(id);
        // Depois dos passageiros, o resto da tripulação; o capitão por último (só se pedirem todos).
        for (int i = crew.size() - 3; i >= 0 && o.down.size() < count - 1; i--) o.down.add(crew.get(i));
        // Todos descem: por último, quem girou a manivela (baixa a corda, trava a manivela e desce também).
        // Na volta ele sobe primeiro, para puxar o gancho.
        if (o.down.size() < count - 1) o.down.add(o.cranker);
        o.ashore.clear();
        o.climbing.clear();
        o.recall = false;
        o.riderAtEdge = false;
        o.phase = Phase.SETTLING;
        o.moorY = Double.NaN;
        o.nudgeAt = null;
        o.nudges = 0;
        o.settle = 0;
        o.timer = 0;
        o.stall = 0;
        o.lastHookY = Double.NaN;
        ship.target = null; // nave parada, segurando a altitude
        return "descendo: " + name(o.rider) + " vai no gancho, " + name(o.cranker) + " gira a manivela, mais " + o.down.size() + " descem depois";
    }

    /**
     * A nave recebeu outra ordem (missão parada ou trocada): desfaz a descida que ainda não pôs ninguém para fora
     * e chama de volta quem já está em terra. Se a corda está no meio da descida, termina de amarrar e já chama de
     * volta. Sem isso a operação velha continuava e alguém montava no gancho com a nave indo para outro lugar.
     */
    public static String cancel(ServerLevel level, AeroShip ship) {
        Op o = OPS.get(ship.id);
        if (o == null || o.phase == Phase.STOWED) return "corda recolhida";
        switch (o.phase) {
            case SETTLING, RIDER_TO_HOOK -> {
                abort(level, ship, o, "a nave recebeu outra ordem");
                return "descida cancelada";
            }
            case MOORED -> { return embark(level, ship); }
            case UNTYING, RAISING -> { return "a corda já está subindo"; }
            default -> {
                o.recallWhenMoored = true;
                return "termina de amarrar e chama todos de volta";
            }
        }
    }

    public static String embark(ServerLevel level, AeroShip ship) {
        return embark(level, ship, Set.of());
    }

    /**
     * Chama de volta quem está em terra, menos {@code stay} (passageiros que chegaram ao destino): esses saem da
     * tripulação e ficam por conta da simulação, onde desceram.
     */
    public static String embark(ServerLevel level, AeroShip ship, Set<UUID> stay) {
        Op o = OPS.get(ship.id);
        if (o == null || o.phase != Phase.MOORED) return "a nave não está ancorada pela corda";
        for (UUID id : stay) {
            if (!o.ashore.remove(id)) continue;
            ship.crew.remove(id);
            LweServer.get().flatMap(LweServer::embodiment).ifPresent(e -> e.unpin(id));
        }
        o.stay.clear();
        o.stay.addAll(stay);
        o.up.clear();
        for (UUID id : o.ashore) if (!id.equals(o.rider)) o.up.add(id);
        if (o.up.remove(o.cranker)) o.up.addFirst(o.cranker); // quem gira a manivela sobe na frente
        o.down.clear();
        o.recall = true;
        o.status = "chamando a tripulação de volta";
        return "subindo: " + o.up.size() + " pela corda, depois " + name(o.rider) + " solta a corda e sobe no gancho";
    }

    // ------------------------------------------------------------------ tick

    public static void tick(ServerLevel level, AeroShip ship, long now) {
        Op o = OPS.get(ship.id);
        if (o == null && !Double.isNaN(ship.ropeCruiseY)) {
            // O servidor reiniciou com a nave ancorada: a operação se perdeu. Volta à altitude de cruzeiro; quem
            // ficou em terra sobe de volta sozinho (ShipCrew).
            ship.holdY = ship.ropeCruiseY;
            ship.ropeCruiseY = Double.NaN;
            AeroShips.dirty();
        }
        boolean idle = o == null || o.phase == Phase.STOWED;
        if (idle && ship.moorPost == null && ship.winch != null && (now % 100) == 7
                && (ship.hook == null || !FreeRope.isHook(level, ship.hook))) {
            // Save antigo (sem moor_post): descobre o poste pela própria corda do carretel.
            BlockPos end = FreeRope.otherEnd(level, ship.winch);
            if (end != null && dev.ryanhcode.sable.companion.SableCompanion.INSTANCE.getContaining(level, end) == null) ship.moorPost = end;
            LivingWorld.LOG.info("Living World: nave {}: corda sem gancho; outra ponta em {}", ship.id, end);
        }
        if (idle && ship.moorPost != null && ship.winch != null
                && (ship.hook == null || !FreeRope.isHook(level, ship.hook)) && level.isLoaded(ship.moorPost)) {
            // Reinício com a corda amarrada no poste: solta a ponta (vira gancho de novo) e desmonta o poste,
            // senão a nave fica presa ao chão e a corda não serve mais para nada.
            BlockPos mp = ship.moorPost;
            // Gancho novo junto da portinhola: a corda volta curta, como recolhida. Soltar a ponta lá no poste deixava
            // a corda do comprimento de amarrada, pendurada, e quem montava no gancho era jogado longe pela nave.
            BlockPos hook = null;
            if (ship.board != null && ship.crank != null && ship.crankPost != null) {
                Direction out = Direction.getNearest(ship.crank.getX() - ship.crankPost.getX(), 0, ship.crank.getZ() - ship.crankPost.getZ());
                BlockPos at = BlockPos.containing(FreeRope.worldPos(level, ship.board.relative(out)));
                if (level.getBlockState(at).isAir()) hook = FreeRope.spawnHook(level, ship.winch, at);
            }
            if (hook == null) hook = FreeRope.release(level, mp, Vec3.atCenterOf(mp).add(0, 1.2, 0));
            if (hook != null) {
                ship.hook = hook;
                level.destroyBlock(mp, false);
                level.destroyBlock(mp.below(), false);
                LivingWorld.LOG.info("nave {}: a corda tinha ficado amarrada no poste {} depois do reinício; soltei", ship.id, mp);
            }
            ship.moorPost = null;
            AeroShips.dirty();
        }
        if (idle && ship.moorPost == null && ship.board != null && ship.winch != null && (now % 200) == 23
                && ship.hook != null && FreeRope.isHook(level, ship.hook) && !walkableDeck(level, ship).contains(ship.board)) {
            // Save de antes da correção: a corda foi instalada num pedaço do convés aonde não se chega andando (a
            // plataforma solta da Starter). Tira e instala de novo no convés do timão.
            BlockPos old = ship.board;
            String r = remove(level, ship);
            LivingWorld.LOG.info("Living World: nave {}: a portinhola em {} não tem caminho do timão; corda reinstalada ({}; {})", ship.id,
                    old.toShortString(), r, install(level, ship));
            return;
        }
        if (idle && ship.moorPost == null && (now % 40) == 11) o = reelHanging(level, ship, o);
        if (o == null || o.phase == Phase.STOWED || ship.winch == null) return;
        if ((now % 5) == 0) jolt(level, ship, o);
        Optional<Vec3> winch = AeroShips.worldPos(level, ship, ship.winch);
        if (winch.isEmpty()) return;
        switch (o.phase) {
            case SETTLING -> settling(level, ship, o);
            case RIDER_TO_HOOK -> riderToHook(level, ship, o);
            case LOWERING -> lowering(level, ship, o);
            case TYING -> tying(level, ship, o);
            case SLACKING -> slacking(level, ship, o, now);
            case MOORED -> moored(level, ship, o, now);
            case UNTYING -> untying(level, ship, o);
            case RAISING -> raising(level, ship, o);
            default -> { }
        }
    }

    /**
     * Fiscal de tranco: durante a manobra da corda, avisa no log quando a nave inclina muito ou muda de velocidade de
     * repente (gente cai do convés num tranco). Só diagnóstico.
     */
    private static void jolt(ServerLevel level, AeroShip ship, Op o) {
        var body = AeroShips.body(level, ship).orElse(null);
        if (body == null) return;
        org.joml.Vector3d up = body.logicalPose().orientation().transform(new org.joml.Vector3d(0, 1, 0));
        double tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.y))));
        Vec3 v = AeroShips.velocity(body);
        double dv = o.lastVel == null ? 0 : v.subtract(o.lastVel).length();
        o.lastVel = v;
        if (o.phase != Phase.SETTLING && (tilt > 12 || dv > 0.6))
            LivingWorld.LOG.info("Living World: nave {}: tranco na corda ({}): inclinada {}°, velocidade {} (mudou {} em 5 ticks)", ship.id, o.phase,
                    String.format(java.util.Locale.ROOT, "%.0f", tilt), String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", v.x, v.y, v.z),
                    String.format(java.util.Locale.ROOT, "%.2f", dv));
    }

    /** Altura boa para ancorar: o convés (os pés de quem está nele) a tantos blocos do chão. */
    private static final double MOOR_HEIGHT = 7;

    /**
     * Antes de soltar o gancho, o capitão desce a nave devagar até a altura de ancorar e espera ela parar.
     * Enquanto isso quem vai no gancho anda até a portinhola.
     */
    private static void settling(ServerLevel level, AeroShip ship, Op o) {
        crankerStandBy(level, ship, o);
        CivilianBody r = body(o.rider);
        Optional<Vec3> hook = FreeRope.hookPos(level, ship.hook);
        var body = AeroShips.body(level, ship);
        double deck = deckY(level, ship);
        if (r == null || hook.isEmpty()) { abort(level, ship, o, "o gancho ou quem ia descer sumiu"); return; }
        if (body.isEmpty() || Double.isNaN(deck)) return;
        // O capitão que vai no gancho fica no timão pilotando a descida; só depois anda até a portinhola.
        boolean riderIsCaptain = !ship.crew.isEmpty() && ship.crew.get(0).equals(o.rider);
        if (!riderIsCaptain && !o.riderAtEdge && atEdge(level, ship, r, hook.get())) o.riderAtEdge = true;
        if (!riderIsCaptain) r.keepAboard(); // andando pelo convés até a portinhola: se escorregar, se agarra
        double py = body.get().logicalPose().position().y();
        if (Double.isNaN(o.moorY) && seekClearDrop(level, ship, o, body.get(), hook.get())) return;
        if (Double.isNaN(o.moorY)) {
            o.cruiseY = Double.isNaN(ship.holdY) ? py : ship.holdY;
            ship.ropeCruiseY = o.cruiseY;
            o.moorY = py + (groundY(level, hook.get()) + MOOR_HEIGHT - deck);
            // O casco inteiro tem de caber livre embaixo (casa, árvore): não desce mais do que isso; a corda é mais longa.
            var pp = body.get().logicalPose().position();
            double hullSafe = ShipApproach.safeY(level, ship, body.get(), pp.x(), pp.z()) - 1;
            if (hullSafe > o.moorY) {
                LivingWorld.LOG.info("Living World: nave {}: embaixo do casco tem algo alto; ancora {} blocos mais alto (topo {} em {} {}, casco desce {}, raio {}, convés {}, centro {})", ship.id, (int) Math.ceil(hullSafe - o.moorY), ShipApproach.footTop(level, pp.x(), pp.z(), ship.hullR + 1), ShipApproach.lastTopX, ShipApproach.lastTopZ, String.format(java.util.Locale.ROOT, "%.1f", ship.hullBelow), String.format(java.util.Locale.ROOT, "%.1f", ship.hullR), String.format(java.util.Locale.ROOT, "%.1f", deck), String.format(java.util.Locale.ROOT, "%.1f", py));
                o.moorY = hullSafe;
            }
            ship.holdY = o.moorY;
            ship.target = null;
            ship.resume = null; // parada para ancorar: não retoma rota antiga no meio da descida
            AeroShips.dirty();
        }
        double err = py - o.moorY, vy = AeroShips.velocity(body.get()).y;
        o.status = String.format(java.util.Locale.ROOT, "nave descendo devagar para ancorar (faltam %.0f blocos)", err);
        if (!o.riderAtEdge && !riderIsCaptain) {
            Vec3 edge = ShipCrew.at(level, ship, board(ship));
            if (edge != null) o.status += String.format(java.util.Locale.ROOT, " · %s a %.1f blocos da portinhola (%.1f de altura)%s",
                    name(o.rider), Math.sqrt(Math.pow(r.getX() - edge.x, 2) + Math.pow(r.getZ() - edge.z, 2)), r.getY() - edge.y,
                    ship.life.containsKey(r.personaId().orElse(r.getUUID())) ? " andando pelo convés" : "");
        }
        if (Math.abs(err) < 1.0 && Math.abs(vy) < 0.2) o.settle++;
        else if (err > 0 && err < 20 && AeroShips.throttle(level, ship) == 0 && Math.abs(vy) < 0.05) o.settle++; // queimador no mínimo e parou (subindo ainda não conta): fica nessa altura
        else o.settle = 0;
        // Parada na altura (ou no mais baixo que consegue) por 2 s seguidos, ou 5 minutos tentando: solta o gancho.
        if (++o.timer > 6000 && o.settle <= 40 && err > 25) {
            // Cinco minutos tentando e a nave não desce: a corda não alcançaria o chão daqui.
            abort(level, ship, o, String.format(java.util.Locale.ROOT, "a nave não conseguiu descer (ainda a %.0f blocos da altura de ancorar)", err));
            return;
        }
        // Quem vai no gancho não consegue parar exatamente na beirada (convés pequeno, gente no caminho): depois de
        // 1 minuto, perto dela já serve; depois de 2, desiste da descida aqui (antes a nave ficava parada para sempre).
        if (!o.riderAtEdge && !riderIsCaptain && o.timer > 1200) {
            Vec3 edge = ShipCrew.at(level, ship, board(ship));
            if (edge != null && Math.hypot(r.getX() - edge.x, r.getZ() - edge.z) < 1.2 && Math.abs(r.getY() - edge.y) < 1.0) o.riderAtEdge = true;
            else if (o.timer > 2400) {
                abort(level, ship, o, String.format(java.util.Locale.ROOT, "%s não alcançou a portinhola (ficou a %.1f blocos, %.1f de altura)",
                        name(o.rider), edge == null ? -1 : Math.hypot(r.getX() - edge.x, r.getZ() - edge.z), edge == null ? 0 : r.getY() - edge.y));
                return;
            }
        }
        if ((o.settle > 40 || o.timer > 6000) && (o.riderAtEdge || riderIsCaptain)) {
            o.phase = Phase.RIDER_TO_HOOK;
            o.timer = 0;
            say(ship, "nave parada a " + (int) MOOR_HEIGHT + " blocos do chão; " + name(o.rider) + " vai no gancho");
        }
    }

    /**
     * O capitão olha onde o gancho vai cair: árvore, telhado, água ou cerca embaixo e ele não chega ao chão (ou
     * fica preso nas folhas). Então anda a nave uns blocos para a frente ou para trás (sem virar, assim a portinhola
     * fica no mesmo lugar da nave) até ter chão livre embaixo. Devolve verdadeiro enquanto está ajustando.
     */
    private static boolean seekClearDrop(ServerLevel level, AeroShip ship, Op o, dev.ryanhcode.sable.companion.SubLevelAccess body, Vec3 h) {
        var pos = body.logicalPose().position();
        double rad = Math.toRadians(AeroShips.yaw(body, ship));
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        if (o.nudgeAt != null) {
            double along = (o.nudgeAt.x - pos.x()) * fx + (o.nudgeAt.z - pos.z()) * fz;
            Vec3 v = AeroShips.velocity(body);
            o.status = String.format(java.util.Locale.ROOT, "o capitão ajusta a nave para o gancho cair em chão livre (faltam %.1f blocos)", Math.abs(along));
            if (Math.abs(along) > 1.5 || Math.sqrt(v.x * v.x + v.z * v.z) > 0.25) {
                // Não chega: ancora onde está. O relógio volta a zero: o tempo do ajuste não conta como tempo de quem
                // anda até a portinhola (antes a descida desistia logo depois, "não alcançou a portinhola").
                if (++o.timer > 1200) { ship.nudge = null; o.nudgeAt = null; o.nudges = 99; o.timer = 0; }
                return true;
            }
            ship.nudge = null;
            o.nudgeAt = null;
            o.timer = 0;
        }
        if (o.nudges >= 4 || dropClear(level, h)) return false;
        for (int d = 2; d <= 24; d++) {
            for (int sign : AeroShips.canReverse(ship) ? new int[] {1, -1} : new int[] {1}) {
                Vec3 p = h.add(fx * d * sign, 0, fz * d * sign);
                if (!dropClear(level, p)) continue;
                o.nudgeAt = new Vec3(pos.x() + fx * d * sign, pos.y(), pos.z() + fz * d * sign);
                o.nudges++;
                o.timer = 0;
                ship.nudge = o.nudgeAt;
                ship.target = null;
                ship.resume = null;
                say(ship, "embaixo do gancho não tem chão livre; o capitão anda " + d + " blocos " + (sign > 0 ? "para a frente" : "de ré"));
                return true;
            }
        }
        o.nudges = 99; // nada livre por perto: tenta assim mesmo
        return false;
    }

    /** O gancho cai até o chão de verdade aqui (sem folha, telhado, cerca ou água no caminho, terreno plano em volta)? */
    private static boolean dropClear(ServerLevel level, Vec3 h) {
        int cx = (int) Math.floor(h.x), cz = (int) Math.floor(h.z);
        int center = level.getHeight(Heightmap.Types.MOTION_BLOCKING, cx, cz);
        if (h.y < center + 1) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int x = cx + dx, z = cz + dz;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (top != level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) || Math.abs(top - center) > 1) return false;
            BlockPos g = new BlockPos(x, top - 1, z);
            BlockState st = level.getBlockState(g);
            if (!st.getFluidState().isEmpty()) return false;
            boolean natural = st.is(net.minecraft.tags.BlockTags.DIRT) || st.is(net.minecraft.tags.BlockTags.SAND)
                    || st.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || st.is(Blocks.GRAVEL) || st.is(Blocks.DIRT_PATH)
                    || st.is(Blocks.SNOW_BLOCK) || st.is(Blocks.SNOW) || st.is(net.minecraft.tags.BlockTags.REPLACEABLE);
            if (!natural) return false;
        }
        return true;
    }

    /** A nave volta para a altitude em que estava antes de ancorar. */
    private static void restoreCruise(AeroShip ship, Op o) {
        ship.nudge = null;
        o.nudgeAt = null;
        if (!Double.isNaN(o.cruiseY)) {
            ship.holdY = o.cruiseY;
            AeroShips.dirty();
        }
        o.cruiseY = o.moorY = Double.NaN;
        ship.ropeCruiseY = Double.NaN;
    }

    private static void riderToHook(ServerLevel level, AeroShip ship, Op o) {
        CivilianBody r = body(o.rider);
        Optional<Vec3> hook = FreeRope.hookPos(level, ship.hook);
        if (r == null || hook.isEmpty()) { abort(level, ship, o, "o gancho ou quem ia descer sumiu"); return; }
        crankerStandBy(level, ship, o);
        if (!o.riderAtEdge) {
            // Primeiro anda pelo convés até a beirada da portinhola, com os pés no chão.
            r.keepAboard();
            o.timer++;
            Vec3 edge = ShipCrew.at(level, ship, board(ship));
            double dh = edge == null ? 99 : Math.hypot(r.getX() - edge.x, r.getZ() - edge.z), dy = edge == null ? 99 : r.getY() - edge.y;
            o.status = String.format(java.util.Locale.ROOT, "%s indo até a portinhola (a %.1f blocos, %.1f de altura)", name(o.rider), dh, dy);
            if (!atEdge(level, ship, r, hook.get())) {
                // Teste no pack (2026-12-16): o capitão de uma nave pequena parava a meio bloco da beirada (o lugar
                // exato é colado no de quem gira a manivela) e a nave esperava para sempre. Perto já serve depois de
                // 20 s; sem chegar perto em 90 s, desiste desta descida (quem chamou tenta de novo ou segue viagem).
                if (o.timer > 400 && dh < 1.3 && Math.abs(dy) < 1.0) {
                    LivingWorld.LOG.info("Living World: nave {}: {} perto da portinhola ({} blocos); vai assim mesmo", ship.id, name(o.rider), String.format(java.util.Locale.ROOT, "%.1f", dh));
                } else if (o.timer > 1800) {
                    abort(level, ship, o, String.format(java.util.Locale.ROOT, "%s não alcançou a portinhola (ficou a %.1f blocos, %.1f de altura)", name(o.rider), dh, dy));
                    return;
                } else return;
            }
            o.riderAtEdge = true;
        }
        // Da beirada, um passo para o gancho (que está ali, na portinhola), agarrado na corda acima dele.
        Vec3 stand = hook.get().add(ON_HOOK).add(outward(level, ship, hook.get()).scale(GRIP));
        r.setDuty(r.position(), hook.get());
        grip(level, ship, r, hook.get().add(0, 1.4, 0), hook.get().add(ON_HOOK));
        o.status = name(o.rider) + " subindo no gancho";
        if (r.position().distanceToSqr(stand) < 0.09) {
            o.phase = Phase.LOWERING;
            o.status = name(o.cranker) + " girando a manivela";
            say(ship, name(o.rider) + " no gancho; " + name(o.cranker) + " solta a corda");
        }
    }

    private static void lowering(ServerLevel level, AeroShip ship, Op o) {
        CivilianBody r = body(o.rider);
        Optional<Vec3> hook = FreeRope.hookPos(level, ship.hook);
        if (r == null || hook.isEmpty()) { abort(level, ship, o, "o gancho ou quem descia sumiu"); return; }
        Vec3 h = hook.get();
        grip(level, ship, r, h.add(0, 1.4, 0), h.add(ON_HOOK));
        double ground = groundY(level, h);
        // No chão só quando o gancho chegou e quem vai nele está agarrado nele (não ficou para trás, no ar).
        boolean near = h.y - ground < 1.3, down = near && r.distanceToClimbSqr() < 0.36;
        if (!near) crank(level, ship, o, false);
        else crankerStandBy(level, ship, o);
        // Corda no fim (alcance máximo) ou o gancho não desce mais: desiste e sobe.
        if (!Double.isNaN(o.lastHookY) && o.lastHookY - h.y < 0.005 && !near) {
            if (++o.stall > 200) { o.phase = Phase.RAISING; o.status = "a corda não alcança o chão: recolhendo"; say(ship, String.format(java.util.Locale.ROOT, "o gancho parou a %.0f blocos do chão; recolhendo (%s)", h.y - ground, crankerInfo(level, ship, o))); return; }
        } else o.stall = 0;
        o.lastHookY = h.y;
        o.status = String.format(java.util.Locale.ROOT, "%s descendo no gancho (%.0f blocos do chão) · %s", name(o.rider), h.y - ground, crankerInfo(level, ship, o));
        if (down) {
            r.setClimb(null);
            BlockPos spot = postSpot(level, h);
            r.setDuty(Vec3.atBottomCenterOf(spot).add(-0.9, 0, 0), Vec3.atCenterOf(spot));
            o.post = spot.above();
            o.timer = 30;
            o.phase = Phase.TYING;
            o.status = name(o.rider) + " fincando o poste";
        }
    }

    private static void tying(ServerLevel level, AeroShip ship, Op o) {
        CivilianBody r = body(o.rider);
        crankerStandBy(level, ship, o);
        if (r == null) { abort(level, ship, o, "quem desceu sumiu"); return; }
        if (--o.timer > 0) return;
        BlockPos fence = o.post.below();
        if (level.getBlockState(fence).canBeReplaced()) level.setBlock(fence, Blocks.SPRUCE_FENCE.defaultBlockState(), Block.UPDATE_ALL);
        BlockState cs = block("simulated:rope_connector");
        if (cs.hasProperty(DirectionalBlock.FACING)) cs = cs.setValue(DirectionalBlock.FACING, Direction.UP);
        level.setBlock(o.post, cs, Block.UPDATE_ALL);
        if (!FreeRope.tie(level, ship.hook, o.post)) {
            level.setBlock(o.post, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(fence, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            abort(level, ship, o, "não consegui amarrar a corda");
            return;
        }
        ship.hook = null;
        ship.moorPost = o.post;
        AeroShips.dirty();
        r.setDuty(r.position(), null); // em terra: passeia perto da corda (shoreLeave)
        o.ashore.add(o.rider);
        o.phase = Phase.SLACKING;
        o.timer = 0;
        o.status = name(o.cranker) + " dando folga na corda";
        say(ship, name(o.rider) + " amarrou a corda; " + name(o.cranker) + " dá folga");
        ShipShoreLife.landed(ship);
    }

    /** Solta mais corda depois de amarrar: amarrada esticada, a corda puxa o costado e a nave tomba. */
    private static void slacking(ServerLevel level, AeroShip ship, Op o, long now) {
        List<Vec3> rope = ropePoints(level, ship);
        if (rope.size() >= 2) shoreLeave(level, ship, o, rope.get(rope.size() - 1), now);
        Optional<Vec3> winch = AeroShips.worldPos(level, ship, ship.winch);
        boolean done = rope.size() < 2 || winch.isEmpty() || ++o.timer > 1200
                || length(rope) >= winch.get().distanceTo(Vec3.atCenterOf(o.post)) + slackFor(winch.get().y - o.post.getY());
        if (!done) { crank(level, ship, o, false); return; }
        crankerStandBy(level, ship, o);
        o.phase = Phase.MOORED;
        o.status = "nave ancorada";
        say(ship, "nave ancorada com folga na corda");
        if (o.recallWhenMoored) { o.down.clear(); say(ship, embark(level, ship)); }
    }

    private static void moored(ServerLevel level, AeroShip ship, Op o, long now) {
        List<Vec3> rope = ropePoints(level, ship);
        if (rope.size() < 2) return;
        if (o.recallWhenMoored && !o.recall) { // vinha chamando todos de volta quando o servidor reiniciou
            o.recallWhenMoored = false;
            say(ship, embark(level, ship));
        }
        // Quem caiu da nave antes e está por perto (vivo) junta-se ao pessoal em terra: volta pela corda com eles.
        Vec3 bottom = rope.get(rope.size() - 1);
        for (UUID id : ship.fallen) {
            if (o.ashore.contains(id)) continue;
            CivilianBody b = body(id);
            if (b == null) continue;
            double d2 = b.position().distanceToSqr(bottom);
            if (d2 > 160 * 160) continue;
            if (d2 > 48 * 48) {
                // Caiu longe daqui, mas a nave atracou ao alcance: ele vem andando até a corda.
                b.setDutyWalk(bottom, null);
                continue;
            }
            b.setDuty(null, null);
            o.ashore.add(id);
            if (o.recall && !o.up.contains(id)) o.up.add(id);
            LivingWorld.LOG.info("Living World: nave {}: {} (tinha caído) vem para a corda", ship.id, name(id));
        }
        // Só a parte da corda que está no ar conta: a sobra que fica no chão ninguém usa (desce até o pé tocar
        // o chão; sobe agarrando a corda onde ela já está na altura da mão de quem está em pé).
        double len = footS(level, rope);
        // Desce o próximo quando quem está na frente já se afastou do topo.
        boolean topFree = o.climbing.stream().noneMatch(c -> (c.down && (c.step == Step.TO_EDGE || c.step == Step.TO_ROPE || c.s < 3)) || (!c.down && c.step == Step.ON_ROPE && c.s < 3) || c.step == Step.JUMP);
        if (!o.down.isEmpty() && topFree) {
            UUID id = o.down.poll();
            LivingWorld.LOG.info("Living World: nave {}: {} começa a descer pela corda", ship.id, name(id));
            o.climbing.add(new Climber(id, true));
        }
        // Chamados de volta: cada um larga o que fazia e vai direto para a corda, pega e sobe (sem fila no pé dela;
        // na corda sobem um atrás do outro, com espaço entre eles).
        while (!o.up.isEmpty()) {
            UUID id = o.up.poll();
            ShipShoreLife.forget(id, body(id));
            if (o.climbing.stream().noneMatch(c -> c.id.equals(id))) o.climbing.add(new Climber(id, false));
        }
        for (var it = o.climbing.iterator(); it.hasNext(); ) {
            Climber c = it.next();
            CivilianBody b = body(c.id);
            if (b == null) { LivingWorld.LOG.info("Living World: nave {}: {} sumiu da corda", ship.id, name(c.id)); it.remove(); o.ashore.remove(c.id); continue; }
            if (tickClimber(level, ship, o, c, b, rope, len)) {
                if (!c.down && ship.fallen.remove(c.id)) AeroShips.dirty(); // quem tinha caído voltou a bordo
                LivingWorld.LOG.info("Living World: nave {}: {} terminou de {}", ship.id, name(c.id), c.down ? "descer" : "subir");
                it.remove();
                // Começou a descer antes da chamada de volta e só chegou ao chão depois: antes ficava fora da lista de
                // quem sobe e a nave partia sem ele. Agora sobe também (ou fica, se é passageiro que chegou).
                if (c.down && o.recall && o.ashore.contains(c.id)) {
                    if (o.stay.contains(c.id)) {
                        o.ashore.remove(c.id);
                        ship.crew.remove(c.id);
                        UUID gone = c.id;
                        LweServer.get().flatMap(LweServer::embodiment).ifPresent(e -> e.unpin(gone));
                        AeroShips.dirty();
                    } else if (!o.up.contains(c.id)) {
                        o.up.add(c.id);
                        say(ship, name(c.id) + " chegou embaixo depois da chamada; sobe de volta");
                    }
                }
            }
        }
        shoreLeave(level, ship, o, rope.get(rope.size() - 1), now);
        // A nave anda um pouco ancorada (vento, queimador): se a corda começa a esticar e o manivelista ainda está a
        // bordo e livre, ele solta mais até voltar a ter folga.
        Optional<Vec3> w = AeroShips.worldPos(level, ship, ship.winch);
        if (w.isPresent() && o.post != null && o.cranker != null && !o.ashore.contains(o.cranker)
                && o.climbing.stream().noneMatch(c -> c.id.equals(o.cranker))) {
            double need = w.get().distanceTo(Vec3.atCenterOf(o.post));
            double slack = slackFor(w.get().y - o.post.getY());
            double have = length(rope);
            if (have < need + slack * 0.5) o.paying = true;
            else if (have >= need + slack) o.paying = false;
            if (o.paying) { crank(level, ship, o, false); o.status = name(o.cranker) + " soltando mais corda (estava esticando)"; }
        } else o.paying = false;
        if (!o.climbing.isEmpty()) {
            Climber c = o.climbing.get(0);
            o.status = name(c.id) + (c.down ? " descendo pela corda" : (c.step == Step.WALK_TO_ROPE ? " voltando para a corda" : c.step == Step.JUMP ? " pulando para o convés" : " subindo pela corda"));
        } else if (o.recall && o.up.isEmpty()) {
            o.phase = Phase.UNTYING;
            o.status = name(o.rider) + " soltando a corda";
        } else if (o.down.isEmpty()) {
            o.status = o.recall ? "chamando a tripulação de volta" : "nave ancorada";
        }
    }

    /**
     * Em terra: cada um passeia perto da corda (a nave não sai sem eles); quando chamados, esperam a vez no pé
     * da corda.
     */
    private static void shoreLeave(ServerLevel level, AeroShip ship, Op o, Vec3 foot, long now) {
        for (UUID id : o.ashore) {
            boolean busy = false;
            for (Climber c : o.climbing) busy |= c.id.equals(id);
            if (busy) continue;
            CivilianBody b = body(id);
            if (b == null) continue;
            if (o.recall) {
                // Quem amarrou a corda vai até o poste para soltar; os outros já estão subindo.
                ShipShoreLife.forget(id, b);
                if (o.post != null) b.setDutyWalk(Vec3.atBottomCenterOf(o.post.below()).add(-0.9, 0, 0), Vec3.atCenterOf(o.post));
                continue;
            }
            // Reabastecendo: em vez de passear, trabalha (minério, árvore, pedra) — ver ShipShoreWork.
            if (ShipShoreWork.ashoreWork(level, ship, id, b, now)) {
                o.stroll.put(id, now);
                continue;
            }
            // Numa vila: vai fazer alguma coisa por ela (levar a carga, visitar, conversar).
            if (ShipShoreLife.tick(level, ship, id, b, foot, now)) continue;
            if (now >= o.stroll.getOrDefault(id, 0L)) {
                double x = foot.x + (level.random.nextDouble() * 2 - 1) * 9, z = foot.z + (level.random.nextDouble() * 2 - 1) * 9;
                Vec3 to = new Vec3(x, groundY(level, new Vec3(x, 0, z)), z);
                b.setDutyWalk(to, null);
                o.stroll.put(id, now + 80 + level.random.nextInt(160));
            }
        }
    }

    /** Para fora do barco, no plano: da beirada da portinhola para o ponto {@code p} da corda. */
    private static Vec3 outward(ServerLevel level, AeroShip ship, Vec3 p) {
        Vec3 edge = ShipCrew.at(level, ship, board(ship));
        if (edge == null) return Vec3.ZERO;
        Vec3 o = new Vec3(p.x - edge.x, 0, p.z - edge.z);
        return o.lengthSqr() < 1e-4 ? Vec3.ZERO : o.normalize();
    }

    /** Agarra a corda no ponto {@code p}: o corpo fica encostado nela, por fora, virado para ela. */
    private static void grip(ServerLevel level, AeroShip ship, CivilianBody b, Vec3 p, Vec3 feet) {
        b.setClimb(feet.add(outward(level, ship, p).scale(GRIP)));
        b.setOnRope(p);
    }

    /** A beirada da portinhola (no plot): onde se passa do convés para a corda. */
    private static BlockPos board(AeroShip ship) {
        return ship.board != null ? ship.board : ship.crankPost != null ? ship.crankPost : ship.post;
    }

    /** Anda (com física, pelo convés) até a beirada da portinhola. Verdadeiro quando chegou. */
    private static boolean atEdge(ServerLevel level, AeroShip ship, CivilianBody b, Vec3 look) {
        Vec3 edge = ShipCrew.at(level, ship, board(ship));
        if (edge == null) return false;
        if (!ShipLife.station(level, ship, b, board(ship), look)) return false; // ainda andando até a portinhola
        b.setDuty(edge, look);
        if (b.catching()) return b.clinging() && b.distanceToPostSqr() < 0.1; // escorregou: sobe de volta antes; segurando na beirada já serve
        b.setClimb(null);
        return b.distanceToPostSqr() < 0.1 && Math.abs(b.getY() - edge.y) < 0.7;
    }

    /** Altura dos pés de quem está no convés, no lugar de quem gira a manivela. */
    private static double deckY(ServerLevel level, AeroShip ship) {
        Vec3 at = ShipCrew.at(level, ship, board(ship));
        return at == null ? Double.NaN : at.y;
    }

    /** Ponto da corda (distância a partir do carretel) em que a mão de quem está na corda deixa os pés no convés. */
    private static double boardS(List<Vec3> rope, double deckY) {
        if (Double.isNaN(deckY)) return 0.6;
        double len = length(rope);
        for (double s = 0; s < len; s += 0.1) if (pointAt(rope, s).y + HANG.y <= deckY + 0.05) return Math.max(0.6, s);
        return 0.6;
    }

    /** Um passo de quem sobe ou desce. Devolve verdadeiro quando terminou. */
    private static boolean tickClimber(ServerLevel level, AeroShip ship, Op o, Climber c, CivilianBody b, List<Vec3> rope, double len) {
        Vec3 top = rope.get(0);
        // Ia descer mas já está no chão, fora da nave (escorregou da beirada com a nave baixa): conta como em terra.
        double dy = deckY(level, ship);
        if (c.down && c.step != Step.ON_ROPE && !b.catching() && b.onGround() && !Double.isNaN(dy) && b.getY() < dy - 1.5
                && b.getY() < groundY(level, b.position()) + 0.6) {
            LivingWorld.LOG.info("Living World: nave {}: {} já estava no chão, conta como em terra", ship.id, name(c.id));
            b.setClimb(null);
            b.setDuty(b.position(), null);
            o.ashore.add(c.id);
            return true;
        }
        switch (c.step) {
            case TO_EDGE -> { // anda pelo convés até a beirada da portinhola
                b.keepAboard();
                if (atEdge(level, ship, b, top)) c.step = Step.TO_ROPE;
            }
            case TO_ROPE -> { // da beirada, um passo para a corda, na altura do convés
                double s0 = boardS(rope, deckY(level, ship));
                Vec3 grab = pointAt(rope, s0);
                Vec3 start = grab.add(HANG).add(outward(level, ship, grab).scale(GRIP));
                b.setDuty(b.position(), top);
                grip(level, ship, b, grab, grab.add(HANG));
                if (b.position().distanceToSqr(start) < 0.04) { c.step = Step.ON_ROPE; c.s = s0; }
            }
            case ON_ROPE -> {
                // Subindo atrás de outro: espera ele abrir uns 2 blocos (e o pulo para o convés é um de cada vez).
                double board = boardS(rope, deckY(level, ship));
                boolean wait = !c.down && o.climbing.stream().anyMatch(x -> x != c && !x.down
                        && (x.step == Step.ON_ROPE && x.s < c.s && c.s - x.s < 2.0 || x.step == Step.JUMP && c.s < board + 2.0));
                if (!wait) c.s += c.down ? SLIDE : -CLIMB;
                Vec3 p = pointAt(rope, Math.max(0, Math.min(len, c.s)));
                grip(level, ship, b, p, p.add(HANG));
                if (c.down && c.s >= len) {
                    // Pé no chão: larga a corda e vai para a terra.
                    b.setClimb(null);
                    b.setDuty(b.position(), null);
                    o.ashore.add(c.id);
                    return true;
                }
                if (!c.down && c.s <= boardS(rope, deckY(level, ship))) { c.step = Step.JUMP; c.walkStuck = 0; }
            }
            case JUMP -> { // o pulo do topo da corda para o convés
                Vec3 deck = c.hop != null ? c.hop : ShipCrew.at(level, ship, board(ship)); // pula para a beirada da portinhola
                if (deck == null) return false;
                if (c.apex == null) {
                    c.apex = b.position().add(deck).scale(0.5).add(0, 0.8, 0);
                    b.setOnRope(null); // larga a corda e pula para dentro
                }
                // Preso no pulo (o casco no caminho, a nave andando): antes ficava pulando para sempre e a nave
                // esperava parada (teste no pack, 4 minutos). Depois de 3 s pula direto para a beirada; depois de 6 s
                // já está nela.
                c.walkStuck++;
                if (!c.pastApex) {
                    b.setClimb(c.apex);
                    if (b.position().distanceToSqr(c.apex) < 0.04 || c.walkStuck > 60) c.pastApex = true;
                    return false;
                }
                b.setClimb(deck);
                if (c.walkStuck > 120) {
                    b.teleportTo(deck.x, deck.y, deck.z);
                    LivingWorld.LOG.info("Living World: nave {}: {} enroscou no pulo para o convés; sobe direto", ship.id, name(c.id));
                }
                if (b.position().distanceToSqr(deck) < 0.05 || c.walkStuck > 120) {
                    b.setClimb(null);
                    c.step = Step.LAND;
                    c.walkStuck = 0;
                }
            }
            case LAND -> { // só conta como a bordo de pé no convés (não enroscado do lado de fora da borda)
                if (ShipLife.onDeck(level, ship, b)) {
                    o.ashore.remove(c.id);
                    return true;
                }
                if (++c.walkStuck > 30) {
                    Vec3 in = ShipLife.insideNear(level, ship, board(ship));
                    if (in == null) { o.ashore.remove(c.id); return true; }
                    LivingWorld.LOG.info("Living World: nave {}: {} ficou enroscado na borda; sobe de novo para o convés", ship.id, name(c.id));
                    c.apex = null;
                    c.pastApex = true;
                    c.step = Step.JUMP;
                    c.walkStuck = 0;
                    c.hop = in;
                    b.setClimb(in);
                }
            }
            case WALK_TO_ROPE -> { // em terra: vai até onde a corda está na altura da mão
                b.setOnRope(null);
                Vec3 grab = pointAt(rope, len);
                Vec3 feet = grab.add(HANG).add(outward(level, ship, grab).scale(GRIP));
                Vec3 foot = new Vec3(feet.x, groundY(level, feet), feet.z);
                b.setDutyWalk(foot, grab);
                // O pé da corda às vezes cai num bloco que não dá para pisar (o poste, uma cerca): quem já está a menos
                // de 2 blocos e parou de chegar mais perto estica o braço e pega a corda dali mesmo.
                double d = b.distanceToPostSqr();
                if (d < c.walkBest - 0.05) { c.walkBest = d; c.walkStuck = 0; } else c.walkStuck++;
                boolean bottomClear = o.climbing.stream().noneMatch(x -> x != c && x.step == Step.ON_ROPE && (x.down || x.s > len - 2.2));
                if (bottomClear && (d < 0.5 || d < 4.5 && c.walkStuck > 60 && Math.abs(b.getY() - foot.y) < 1.5)) {
                    c.step = Step.ON_ROPE;
                    c.s = len;
                    o.ashore.remove(c.id);
                }
            }
        }
        return false;
    }

    private static void untying(ServerLevel level, AeroShip ship, Op o) {
        CivilianBody r = body(o.rider);
        if (r == null || o.post == null) { abort(level, ship, o, "quem ia soltar a corda sumiu"); return; }
        crankerStandBy(level, ship, o);
        Vec3 post = Vec3.atCenterOf(o.post);
        // Fica de pé num lado livre do poste e solta ao alcance do braço (o lado fixo podia ser terra ou pedra).
        Vec3 stand = besidePost(level, o.post.below(), r.position());
        r.setDutyWalk(stand, post);
        double hx = r.getX() - post.x, hz = r.getZ() - post.z;
        boolean reach = hx * hx + hz * hz < 1.7 * 1.7 && Math.abs(r.getY() - (o.post.getY() - 1)) < 1.5;
        if (!reach && r.distanceToPostSqr() > 0.4) return;
        r.swing(InteractionHand.MAIN_HAND);
        BlockPos hook = FreeRope.release(level, o.post, post.add(0, 1.2, 0));
        if (hook == null) { abort(level, ship, o, "não consegui soltar a corda do poste"); return; }
        ship.hook = hook;
        ship.moorPost = null;
        AeroShips.dirty();
        level.destroyBlock(o.post, false);
        level.destroyBlock(o.post.below(), false);
        o.post = null;
        o.ashore.remove(o.rider);
        o.phase = Phase.RAISING;
        o.timer = 0;
        o.apex = null;
        o.status = name(o.cranker) + " enrolando a corda";
        say(ship, name(o.rider) + " soltou a corda; " + name(o.cranker) + " enrola");
    }

    private static void raising(ServerLevel level, AeroShip ship, Op o) {
        CivilianBody r = body(o.rider);
        Optional<Vec3> hook = FreeRope.hookPos(level, ship.hook);
        Optional<Vec3> winch = AeroShips.worldPos(level, ship, ship.winch);
        if (hook.isEmpty() || winch.isEmpty()) { abort(level, ship, o, "o gancho sumiu"); return; }
        Vec3 h = hook.get();
        if (r != null) {
            if (o.timer == 0) {
                // Primeiro sobe no gancho; só então a manivela começa.
                Vec3 stand = h.add(ON_HOOK).add(outward(level, ship, h).scale(GRIP));
                r.setDuty(r.position(), winch.get());
                grip(level, ship, r, h.add(0, 1.4, 0), h.add(ON_HOOK));
                if (r.position().distanceToSqr(stand) > 0.09) { crankerStandBy(level, ship, o); return; }
                o.timer = 1;
            }
            if (o.apex == null) grip(level, ship, r, h.add(0, 1.4, 0), h.add(ON_HOOK));
        }
        double dy = deckY(level, ship);
        // Em cima de verdade: o gancho junto do carretel E a corda curta (gancho lá em cima com 40 blocos de corda
        // ainda soltos fazia uma barriga enorme pendurada embaixo da nave, que enroscava em tudo).
        double ropeLen = length(ropePoints(level, ship));
        boolean up = (winch.get().y - h.y < 3.2 || (!ship.ropeParts.isEmpty() && !Double.isNaN(dy) && h.y + ON_HOOK.y >= dy - 0.1))
                && ropeLen < winch.get().distanceTo(h) + 3;
        if (!up) {
            if (snagged(level, ship, o, r, h)) return;
            crank(level, ship, o, true);
            return;
        }
        // Lá em cima: o do gancho pula para o convés e acabou.
        crankerStandBy(level, ship, o);
        if (r != null) {
            Vec3 deck = ShipCrew.at(level, ship, board(ship)); // do gancho para a beirada da portinhola
            if (deck != null) {
                if (o.apex == null) {
                    o.apex = r.position().add(deck).scale(0.5).add(0, 0.8, 0);
                    r.setOnRope(null);
                }
                if (o.timer == 1) { // pulo: primeiro o ponto alto, por cima da borda
                    r.setClimb(o.apex);
                    if (r.position().distanceToSqr(o.apex) < 0.04) o.timer = 2;
                    return;
                }
                if (o.timer == 2) { // desce na beirada da portinhola
                    r.setClimb(deck);
                    if (r.position().distanceToSqr(deck) > 0.05) return;
                    r.setClimb(null);
                    o.timer = 3;
                    o.stall = 0;
                    return;
                }
                if (o.timer == 4) { // ficou preso na borda: outro pulo, para dentro do convés
                    if (o.lastHop == null) { o.timer = 3; return; }
                    r.setClimb(o.lastHop);
                    if (r.position().distanceToSqr(o.lastHop) > 0.05 && ++o.stall < 200) return;
                    r.setClimb(null);
                    o.timer = 3;
                    o.stall = 0;
                    return;
                }
                // A nave só parte quando ele está de pé no convés de verdade (não enroscado do lado de fora).
                if (!ShipLife.onDeck(level, ship, r)) {
                    if (++o.stall < 30) return;
                    o.lastHop = ShipLife.insideNear(level, ship, board(ship));
                    o.stall = 0;
                    o.timer = 4;
                    if (o.hops++ < 6) say(ship, name(o.rider) + " ficou enroscado na borda; sobe de novo para o convés");
                    else { o.timer = 3; return; }
                    return;
                }
            } else r.setClimb(null);
        }
        o.lastHop = null;
        o.hops = 0;
        o.apex = null;
        o.snags = 0;
        say(ship, "corda recolhida, todos a bordo");
        restoreCruise(ship, o);
        o.phase = Phase.STOWED;
        o.status = "corda recolhida";
        o.ashore.clear();
        o.climbing.clear();
    }

    // ------------------------------------------------------------------ peças

    private static void crank(ServerLevel level, AeroShip ship, Op o, boolean back) {
        CivilianBody k = body(o.cranker);
        if (k == null || ship.crank == null) return;
        Vec3 at = ShipCrew.at(level, ship, ship.crankPost), handle = ShipCrew.center(level, ship, ship.crank);
        if (at == null) return;
        if (!crankerHome(level, ship, o, k, at)) return;
        if (!ShipLife.station(level, ship, k, ship.crankPost, handle)) return; // ainda andando até a manivela
        k.setDuty(at, handle);
        k.keepAboard();
        if (k.catching() && !k.clinging()) return; // escorregou da manivela: primeiro volta para o posto
        if (!k.catching()) k.setClimb(null); // segurando na amurada, gira assim mesmo
        if (k.distanceToPostSqr() > 0.6) return;
        if (level.getBlockEntity(ship.crank) instanceof HandCrankBlockEntity hc) {
            hc.turn(back);
            // Só faz o gesto se a manivela gira mesmo (travada ou sem força, fica parado).
            if (Math.abs(hc.getSpeed()) > 0.01f) k.busyHands(CivilianBody.HANDS_CRANK, 3);
        }
    }

    /**
     * Corda pendurada sem ninguém nela (ficou assim depois de uma descida desistida, de um reinício...): voando
     * assim ela enrosca em árvore e casa e prende a nave inteira. Alguém vai até a manivela e recolhe tudo, e a nave
     * espera (a missão segura enquanto a corda não está recolhida).
     */
    @Nullable
    private static Op reelHanging(ServerLevel level, AeroShip ship, @Nullable Op o) {
        if (ship.winch == null || ship.hook == null || ship.crank == null || ship.crankPost == null) return o;
        if (!FreeRope.isHook(level, ship.hook)) return o;
        double len = length(ropePoints(level, ship));
        Optional<Vec3> h = FreeRope.hookPos(level, ship.hook), w = AeroShips.worldPos(level, ship, ship.winch);
        if (h.isEmpty() || w.isEmpty() || len < w.get().distanceTo(h.get()) + 4 && w.get().y - h.get().y < 4.5) return o;
        UUID k = null;
        for (int i = 1; i < ship.crew.size() && k == null; i++) {
            UUID id = ship.crew.get(i);
            if (!ship.fallen.contains(id) && body(id) != null) k = id;
        }
        if (k == null) return o;
        Op n = o == null ? new Op() : o;
        n.cranker = k;
        n.rider = null;
        n.down.clear();
        n.up.clear();
        n.ashore.clear();
        n.climbing.clear();
        n.recall = false;
        n.apex = null;
        n.timer = 1;
        n.phase = Phase.RAISING;
        n.status = name(k) + " recolhendo a corda que ficou pendurada";
        OPS.put(ship.id, n);
        say(ship, String.format(java.util.Locale.ROOT, "a corda ficou pendurada (%.0f blocos); %s vai até a manivela recolher", len, name(k)));
        return n;
    }

    /**
     * Quem gira a manivela ficou fora do convés (enroscado do lado de fora do casco, longe do mapa de andar): sem
     * isso ele ficava parado "sem caminho" e o gancho parava no meio do ar. Depois de 2 s assim, pula de volta para um
     * lugar do convés perto da manivela, como quem sobe pela corda. Devolve falso enquanto está pulando.
     */
    private static boolean crankerHome(ServerLevel level, AeroShip ship, Op o, CivilianBody k, Vec3 at) {
        if (o.crankHop != null) {
            k.setClimb(o.crankHop);
            if (k.position().distanceToSqr(o.crankHop) > 0.05 && ++o.crankOff < 100) return false;
            k.setClimb(null);
            o.crankHop = null;
            o.crankOff = 0;
            return true;
        }
        double dx = k.getX() - at.x, dz = k.getZ() - at.z;
        if (dx * dx + dz * dz < 2.25 || ShipLife.onDeck(level, ship, k)) { o.crankOff = 0; return true; }
        if (++o.crankOff < 40) return true;
        Vec3 in = ShipLife.insideNear(level, ship, ship.crankPost);
        o.crankOff = 0;
        if (in == null) return true;
        o.crankHop = in;
        LivingWorld.LOG.info("Living World: nave {}: {} estava fora do convés ({} blocos da manivela); pula de volta", ship.id, name(o.cranker),
                String.format(java.util.Locale.ROOT, "%.1f", Math.sqrt(dx * dx + dz * dz)));
        return false;
    }

    /**
     * Gancho enroscado embaixo (árvore, telhado) enquanto a corda é recolhida: a manivela puxava a nave para baixo, ela
     * inclinava 60° e a tripulação escorregava do convés (teste no pack, 2026-12-16). Nave inclinada mais de 12° ou
     * gancho que não sobe em 15 s com a manivela girando: dá folga 2 s para a nave endireitar e tenta de novo; na
     * terceira vez corta a corda (o do gancho pula para o convés) e põe carretel e gancho novos na portinhola.
     * Devolve verdadeiro enquanto cuida disso (sem girar a manivela para recolher).
     */
    private static boolean snagged(ServerLevel level, AeroShip ship, Op o, @Nullable CivilianBody r, Vec3 h) {
        long now = level.getGameTime();
        if (now < o.slackUntil) { crank(level, ship, o, false); return true; }
        var body = AeroShips.body(level, ship).orElse(null);
        if (body == null) return false;
        org.joml.Vector3d upv = body.logicalPose().orientation().transform(new org.joml.Vector3d(0, 1, 0));
        double tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, upv.y))));
        if (Double.isNaN(o.bestHookY) || h.y > o.bestHookY + 0.3) { o.bestHookY = h.y; o.stuckT = 0; }
        else o.stuckT++;
        boolean turning = level.getBlockEntity(ship.crank) instanceof HandCrankBlockEntity hc && Math.abs(hc.getSpeed()) > 0.01f;
        if (tilt <= 12 && !(turning && o.stuckT > 300)) return false;
        o.stuckT = 0;
        o.bestHookY = Double.NaN;
        if (++o.snags < 3) {
            o.slackUntil = now + 40;
            say(ship, String.format(java.util.Locale.ROOT, "o gancho enroscou embaixo (nave inclinada %.0f°); dando folga", tilt));
            return true;
        }
        // Corta a corda: quem está no gancho pula para o convés; carretel, manivela e gancho novos.
        if (r != null) {
            Vec3 in = ShipLife.insideNear(level, ship, board(ship));
            r.setOnRope(null);
            r.setClimb(null);
            if (in != null) r.teleportTo(in.x, in.y, in.z);
        }
        o.snags = 0;
        o.phase = Phase.STOWED;
        o.status = "corda cortada (gancho enroscado)";
        restoreCruise(ship, o);
        String why = remove(level, ship) + "; " + install(level, ship);
        say(ship, "o gancho enroscou de vez: corda cortada e trocada (" + why + ")");
        return true;
    }

    /** Para diagnóstico: onde está quem gira a manivela e se ela gira. */
    private static String crankerInfo(ServerLevel level, AeroShip ship, Op o) {
        CivilianBody k = body(o.cranker);
        if (k == null) return "sem ninguém na manivela";
        Vec3 at = ship.crankPost == null ? null : ShipCrew.at(level, ship, ship.crankPost);
        String where = at == null ? "posto da manivela fora do mapa" : String.format(java.util.Locale.ROOT, "%s a %.1f blocos da manivela (%.1f de altura)",
                name(o.cranker), Math.sqrt(Math.pow(k.getX() - at.x, 2) + Math.pow(k.getZ() - at.z, 2)), k.getY() - at.y);
        String spin = level.getBlockEntity(ship.crank) instanceof HandCrankBlockEntity hc ? String.format(java.util.Locale.ROOT, ", manivela a %.1f", hc.getSpeed()) : ", sem manivela";
        double len = length(ropePoints(level, ship));
        return where + spin + String.format(java.util.Locale.ROOT, ", corda com %.1f blocos", len);
    }

    private static void crankerStandBy(ServerLevel level, AeroShip ship, Op o) {
        CivilianBody k = body(o.cranker);
        if (k == null || ship.crankPost == null) return;
        Vec3 at = ShipCrew.at(level, ship, ship.crankPost);
        if (at != null && !crankerHome(level, ship, o, k, at)) return;
        if (at != null && ShipLife.station(level, ship, k, ship.crankPost, ShipCrew.center(level, ship, ship.crank)))
            k.setDuty(at, ShipCrew.center(level, ship, ship.crank));
        if (at != null) k.keepAboard(); // na manivela, na beirada do convés: escorregou, se agarra e volta
    }

    private static void abort(ServerLevel level, AeroShip ship, Op o, String why) {
        LivingWorld.LOG.warn("Living World: nave {}: corda: {}", ship.id, why);
        for (UUID id : new ArrayList<>(List.of(o.rider == null ? UUID.randomUUID() : o.rider))) {
            CivilianBody b = body(id);
            if (b != null) b.setClimb(null);
        }
        o.status = "parou: " + why;
        o.phase = o.ashore.isEmpty() ? Phase.STOWED : Phase.MOORED;
        if (o.phase == Phase.STOWED) {
            // Ninguém mais desce por esta corda. Antes a fila de descida ficava cheia: a missão achava que ainda havia
            // gente descendo e esperava para sempre no ponto, à deriva (o "transporte travado" do teste no pack).
            o.down.clear();
            o.climbing.removeIf(c -> c.down);
            restoreCruise(ship, o);
        }
    }

    /** Um lugar de pé ao lado do poste (base em {@code base}), o mais perto de {@code from}. */
    private static Vec3 besidePost(ServerLevel level, BlockPos base, Vec3 from) {
        Vec3 best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos f = base.offset(dx, dy, dz);
                if (!level.getBlockState(f).getCollisionShape(level, f).isEmpty() || !level.getBlockState(f.above()).getCollisionShape(level, f.above()).isEmpty()) continue;
                if (level.getBlockState(f.below()).getCollisionShape(level, f.below()).isEmpty()) continue;
                Vec3 v = Vec3.atBottomCenterOf(f);
                double d = v.distanceToSqr(from) + (dx != 0 && dz != 0 ? 0.5 : 0);
                if (d < bd) { bd = d; best = v; }
                break;
            }
        }
        return best != null ? best : Vec3.atBottomCenterOf(base).add(-0.9, 0, 0);
    }

    /** Onde fincar o poste: chão firme, livre, perto de onde o gancho tocou. */
    private static BlockPos postSpot(ServerLevel level, Vec3 hook) {
        BlockPos base = BlockPos.containing(hook.x, groundY(level, hook), hook.z);
        for (BlockPos p : BlockPos.withinManhattan(base.east(), 2, 1, 2)) {
            if (level.getBlockState(p).canBeReplaced() && level.getBlockState(p.above()).isAir()
                    && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) return p.immutable();
        }
        return base.east();
    }

    private static double groundY(ServerLevel level, Vec3 at) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z));
    }

    /** Os pontos da corda (no mundo), do carretel até a outra ponta. */
    private static List<Vec3> ropePoints(ServerLevel level, AeroShip ship) {
        RopeStrandHolderBehavior w = FreeRope.behavior(level, ship.winch);
        ServerRopeStrand s = w == null ? null : w.getOwnedStrand();
        List<Vec3> out = new ArrayList<>();
        if (s == null) return out;
        for (Vector3d p : s.getPoints()) out.add(new Vec3(p.x, p.y, p.z));
        return out;
    }

    /**
     * Até onde a corda serve (distância a partir do carretel): o primeiro ponto em que, agarrado nele, os pés
     * de quem está na corda tocam o chão. Dali para baixo é sobra deitada no chão.
     */
    private static double footS(ServerLevel level, List<Vec3> rope) {
        double len = length(rope);
        for (double s = 0; s < len; s += 0.1) {
            Vec3 p = pointAt(rope, s);
            if (p.y + HANG.y <= groundY(level, p) + 0.02) return s;
        }
        return len;
    }

    private static double length(List<Vec3> pts) {
        double l = 0;
        for (int i = 1; i < pts.size(); i++) l += pts.get(i).distanceTo(pts.get(i - 1));
        return l;
    }

    private static Vec3 pointAt(List<Vec3> pts, double s) {
        for (int i = 1; i < pts.size(); i++) {
            double seg = pts.get(i).distanceTo(pts.get(i - 1));
            if (s <= seg) return pts.get(i - 1).lerp(pts.get(i), seg < 1e-6 ? 0 : s / seg);
            s -= seg;
        }
        return pts.get(pts.size() - 1);
    }

    @Nullable
    private static CivilianBody body(@Nullable UUID id) {
        if (id == null) return null;
        return LweServer.get().flatMap(LweServer::embodiment).flatMap(e -> e.body(id))
                .filter(b -> b instanceof CivilianBody && b.isAlive()).map(b -> (CivilianBody) b).orElse(null);
    }

    private static String name(@Nullable UUID id) {
        CivilianBody b = body(id);
        return b == null ? "?" : b.getName().getString();
    }

    private static void say(AeroShip ship, String what) {
        LivingWorld.LOG.info("Living World: nave {}: {}", ship.id, what);
    }
}
