package dev.aetherfall.lwe.combat.raid;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.combat.RaidRules;
import dev.aetherfall.lwe.sim.combat.RaidRules.Mode;
import dev.aetherfall.lwe.sim.guard.GearTier;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.tags.FluidTags;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Incursão numa estrutura perigosa perto da vila (pedido do dono, 2026-12-16). Quem decide ir é a vila (outra parte do
 * mod, com {@link #request}); aqui fica a ida:
 * <ul>
 *   <li><b>Tapar</b> ({@link Mode#SEAL}): o pelotão vai até cada entrada e a fecha bloco a bloco (pedregulho do estoque),
 *   no tempo de um jogador, ficando do lado de fora.</li>
 *   <li><b>Limpar</b> ({@link Mode#CLEAR}): o pelotão entra, luta com o que aparecer, quebra cada spawner no tempo de um
 *   jogador (com as rachaduras aparecendo) e põe uma tocha do estoque do lado.</li>
 * </ul>
 * Longe dos jogadores tudo é em números ({@link RaidRules}), e os blocos só mudam quando o lugar carrega sem ninguém
 * olhando. Nunca força carregamento de chunk.
 */
public final class DungeonRaid {
    /** Uma estrutura perigosa: caixa, spawners e entradas (o chão no meio de cada abertura, onde se pisa). */
    public record Target(String id, UUID settlement, ResourceKey<Level> dimension, BoundingBox bounds, List<BlockPos> spawners,
                         List<BlockPos> entrances) {
        public Target {
            spawners = List.copyOf(spawners);
            entrances = List.copyOf(entrances);
        }
    }

    /** UNREACHABLE: não achou caminho até nada lá dentro (andar fundo demais, sem escada que o jogo enxergue). */
    public enum Result { SEALED, CLEARED, LOOTED, FAILED_NO_MATERIAL, RETREATED, UNREACHABLE }

    /**
     * Resultado de uma incursão (para a vila atualizar o registro dela). {@code loot}: o que voltou para a vila (já
     * depositado: o comum no estoque, o especial na tesouraria).
     */
    public record Outcome(UUID settlement, String targetId, Result result, List<net.minecraft.world.item.ItemStack> loot) {
        public Outcome(UUID settlement, String targetId, Result result) {
            this(settlement, targetId, result, List.of());
        }
    }

    enum Phase { MARCH, WORK, RETURN }

    static final class Raid {
        final Target t;
        final Mode mode;
        final List<UUID> squad = new ArrayList<>();
        Phase phase = Phase.MARCH;
        int step;            // entrada ou spawner atual
        int progress;        // ticks quebrando o spawner atual
        long started, lastBlock;
        /** Quantos foram e desde quando tenta chegar no baú/spawner atual. */
        int startCount;
        long stepSince;
        int lastStep = -1;
        @Nullable BlockPos lastChest;
        @Nullable List<BlockPos> sealQueue;
        /** Aventura: baús que faltam abrir, o baú aberto agora e a mochila do grupo. */
        @Nullable List<BlockPos> chests;
        int openTicks;
        /** Quantas coisas (baú, spawner, entrada) o grupo alcançou de verdade. */
        int reached;
        final List<net.minecraft.world.item.ItemStack> bag = new ArrayList<>();
        /** O mapa da masmorra e o trecho que o grupo segue agora (pontos), o ponto atual e para onde vai. */
        @Nullable DungeonRoute route;
        /** O mapa quebrando grades: só para o que o mapa normal não alcança. */
        @Nullable DungeonRoute routeBars;
        /** O mapa usado no trecho de agora (um dos dois). */
        @Nullable DungeonRoute using;
        /** De onde o grupo partiu (o começo do mapa). */
        BlockPos start = BlockPos.ZERO;
        @Nullable List<BlockPos> path;
        /** O mesmo trecho com todos os passos (quem nada segue bloco a bloco). */
        List<BlockPos> full = List.of();
        /** Desde quando está no ponto atual (para ver se empacou). */
        long wpSince;
        @Nullable List<BlockPos> wpPath;
        int wp;
        @Nullable BlockPos pathFor;
        /** Saindo da masmorra (pelo mesmo caminho) antes de terminar de vez. */
        boolean leaving;
        long leaveSince;
        Result leaveResult = Result.RETREATED;
        /** Masmorra achada só pelos spawners: onde o caminho entra no subsolo (a boca da escada) e o que tapar ali. */
        @Nullable List<Plug> plugs;

        Raid(Target t, Mode mode, long now) {
            this.t = t;
            this.mode = mode;
            this.started = now;
        }
    }

    /** Boca de masmorra achada pelo mapa: onde ficar (do lado de fora) e os blocos que fecham a passagem. */
    record Plug(BlockPos center, BlockPos stand, List<BlockPos> blocks) {}

    static final Key COBBLE = Key.of("minecraft", "cobblestone"), TORCH = Key.of("minecraft", "torch");
    static final int PERIOD = 2, TIMEOUT = 12000, LEAVE_TIMEOUT = 3600, LOOK = 48;
    private static final Map<String, Raid> RAIDS = new ConcurrentHashMap<>();
    private static final List<Consumer<Outcome>> LISTENERS = new CopyOnWriteArrayList<>();
    /** Mudanças em números esperando o lugar carregar (tapar ou limpar sem ninguém ver). */
    private static final Map<String, Raid> PENDING = new ConcurrentHashMap<>();

    private DungeonRaid() {}

    public static void addResultListener(Consumer<Outcome> l) {
        LISTENERS.add(l);
    }

    public static void removeResultListener(Consumer<Outcome> l) {
        LISTENERS.remove(l);
    }

    static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    /** Força da vila para uma incursão: soma de cada lutador vivo (patente e material da armadura). */
    public static double strength(UUID settlement) {
        WorldSim sim = sim();
        Settlement s = sim.communities().settlement(settlement).orElse(null);
        if (s == null) return 0;
        double total = 0;
        for (UUID id : s.residents()) {
            Persona p = sim.personas().get(id).orElse(null);
            if (p == null || !p.alive()) continue;
            var prof = sim.professionOf(p).orElse(null);
            if (prof == null || !prof.armed()) continue;
            boolean elite = prof.combat() > 1f;
            total += RaidRules.soldier(GearTier.rank(p.veterancy(), elite).ordinal(),
                    GearTier.of(p.veterancy(), elite, s.tier().ordinal()).ordinal());
        }
        return total;
    }

    /** Uma linha sobre a masmorra: spawners e baús alcançáveis a pé, e por onde se entra. */
    public static String describe(ServerLevel level, Target t) {
        DungeonRoute route = DungeonRoute.buildBreaking(level, t.bounds());
        int sp = 0, ch = 0;
        BlockPos deepest = null;
        for (BlockPos p : t.spawners()) {
            BlockPos cell = route.nearestCell(p);
            if (cell != null) {
                sp++;
                if (deepest == null || cell.getY() < deepest.getY()) deepest = cell;
            }
        }
        List<BlockPos> chests = Treasure.containers(level, t.bounds(), null);
        for (BlockPos p : chests) if (route.nearestCell(p) != null) ch++;
        String door = "";
        if (deepest != null) {
            List<BlockPos> up = route.rawUp(deepest);
            if (up != null) door = " · entrada " + up.get(up.size() - 1).toShortString();
        }
        String inside = "";
        if (sp == 0 && !t.spawners().isEmpty()) {
            // De dentro para fora: até onde se sobe a pé, e o que tem em volta do ponto mais alto (diagnóstico).
            List<BlockPos> seeds = new ArrayList<>();
            for (BlockPos p : t.spawners()) {
                BlockPos s = standNear(level, p);
                if (s != null) seeds.add(s);
            }
            DungeonRoute in = DungeonRoute.build(level, t.bounds(), seeds);
            BlockPos h = in.highest();
            if (h != null) {
                StringBuilder sb = new StringBuilder(" · de dentro: " + in.size() + " lugares, mais alto " + h.toShortString() + " [");
                for (Direction d : Direction.Plane.HORIZONTAL)
                    for (int dy = 0; dy <= 2; dy++)
                        sb.append(d.getName().charAt(0)).append(dy).append('=')
                                .append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(h.relative(d).above(dy)).getBlock()).getPath()).append(' ');
                sb.append("up=").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(h.above(2)).getBlock()).getPath()).append(']');
                java.util.Map<String, Integer> edge = new java.util.HashMap<>();
                int[] hist = new int[40];
                for (long k : in.cells()) {
                    BlockPos c0 = BlockPos.of(k);
                    hist[Math.floorMod((c0.getY() + 64) / 10, 40)]++;
                    for (Direction d : Direction.Plane.HORIZONTAL)
                        for (int dy = 0; dy <= 1; dy++) {
                            BlockPos q = c0.relative(d).above(dy);
                            BlockState st = level.getBlockState(q);
                            if (!DungeonRoute.passable(level, q) && !st.isCollisionShapeFullBlock(level, q))
                                edge.merge(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath(), 1, Integer::sum);
                        }
                }
                sb.append(" bordas ").append(edge.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8).toList());
                int shown = 0;
                java.util.function.Function<BlockPos, String> nm = q -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(q).getBlock()).getPath();
                for (long k : in.cells()) {
                    BlockPos c0 = BlockPos.of(k);
                    if (shown >= 6) break;
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        BlockPos n = c0.relative(d);
                        if (!level.getBlockState(n).is(net.minecraft.tags.BlockTags.STAIRS) || in.cells().contains(n.above().asLong())) continue;
                        sb.append(" | ").append(c0.toShortString()).append(d.getName().charAt(0)).append(" n=").append(level.getBlockState(n))
                                .append(" n+1=").append(nm.apply(n.above())).append(" n+2=").append(nm.apply(n.above(2)))
                                .append(" c+2=").append(nm.apply(c0.above(2)));
                        shown++;
                        break;
                    }
                }
                sb.append(" alturas ");
                for (int i = 0; i < 40; i++) if (hist[i] > 0) sb.append(i * 10 - 64).append(':').append(hist[i]).append(' ');
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (BlockPos p : t.spawners()) { lo = Math.min(lo, p.getY()); hi = Math.max(hi, p.getY()); }
                sb.append(" spawners y ").append(lo).append("..").append(hi).append(" caixa ").append(t.bounds());
                inside = sb.toString();
            }
        }
        return t.id() + ": spawners " + sp + "/" + t.spawners().size() + " · baús " + ch + "/" + chests.size()
                + " · mapa " + route.size() + " lugares" + door + inside;
    }

    private static DungeonRoute probeRoute;
    private static String probeFor;

    /** Diagnóstico de um lugar para o mapa da masmorra. */
    public static String probe(ServerLevel level, BlockPos p) {
        BlockState below = level.getBlockState(p.below());
        String inMap = "";
        var near = DungeonFinder.near(level, new UUID(0, 0), p, 64);
        if (!near.isEmpty()) {
            if (probeRoute == null || !near.get(0).id().equals(probeFor)) {
                probeRoute = DungeonRoute.build(level, near.get(0).bounds());
                probeFor = near.get(0).id();
            }
            inMap = " mapa=" + probeRoute.cells().contains(p.asLong());
        }
        return p.toShortString() + inMap + ": pé=" + DungeonRoute.stand(level, p) + " chão=" + DungeonRoute.floor(level, p.below(), below)
                + " teto=" + DungeonRoute.ceiling(level, p) + " parede=" + DungeonRoute.wall(level, p) + " baixo=" + below
                + " aqui=" + level.getBlockState(p) + " cima=" + level.getBlockState(p.above()) + " cima2=" + level.getBlockState(p.above(2));
    }

    /** O corpo já está numa incursão. */
    static boolean inRaid(UUID body) {
        for (Raid r : RAIDS.values()) if (r.squad.contains(body)) return true;
        return false;
    }

    /** A incursão está em andamento. */
    public static boolean active(String targetId) {
        return RAIDS.containsKey(targetId);
    }

    /**
     * Manda o pelotão. Perto de jogador: os corpos vão de verdade. Longe: resolve em números. Devolve falso se não há
     * gente bastante para ir.
     */
    public static boolean request(ServerLevel level, Target t, Mode mode) {
        return request(level, t, mode, false);
    }

    /** {@code withBodies}: vai com os corpos mesmo sem jogador perto (testes e encenação). */
    public static boolean request(ServerLevel level, Target t, Mode mode, boolean withBodies) {
        if (RAIDS.containsKey(t.id()) || !t.dimension().equals(level.dimension())) return false;
        // Uma incursão por vila de cada vez (o mesmo soldado não vai a duas masmorras).
        if (RAIDS.values().stream().anyMatch(o -> o.t.settlement().equals(t.settlement()))) return false;
        long now = level.getGameTime();
        BlockPos first = t.entrances().isEmpty() ? t.bounds().getCenter() : t.entrances().get(0);
        boolean watched = level.hasChunkAt(first) && level.getNearestPlayer(first.getX(), first.getY(), first.getZ(), 96, e -> true) != null; // qualquer jogador (espectador também vê)
        Raid r = new Raid(t, mode, now);
        if (!watched && !withBodies) return resolveInNumbers(level, r);
        List<CivilianBody> squad = level.getEntitiesOfClass(CivilianBody.class, new AABB(first).inflate(LOOK * 2, 64, LOOK * 2),
                        b -> b.isAlive() && b.isFighter() && !b.isLookout() && !b.retreating() && !inRaid(b.getUUID())
                                && b.persona().flatMap(Persona::home).map(t.settlement()::equals).orElse(false)).stream()
                .sorted(Comparator.comparingDouble(b -> b.distanceToSqr(Vec3.atCenterOf(first))))
                .limit(RaidRules.MAX_SQUAD).toList();
        if (squad.size() < RaidRules.MIN_SQUAD) {
            LivingWorld.LOG.info("Living World: incursão em {} não saiu: {} lutador(es) da vila perto", t.id(), squad.size());
            return false;
        }
        for (CivilianBody b : squad) r.squad.add(b.getUUID());
        r.startCount = squad.size();
        if (mode == Mode.ADVENTURE) giveBackpack(level, squad.get(0));
        RAIDS.put(t.id(), r);
        LivingWorld.LOG.info("Living World: incursão {} em {} com {} soldados", mode == Mode.SEAL ? "para tapar" : "para limpar",
                t.id(), squad.size());
        return true;
    }

    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % PERIOD != 0) return;
        for (Raid r : List.copyOf(RAIDS.values())) if (r.t.dimension().equals(level.dimension())) step(level, r, now);
        if (now % 100 == 0) for (Raid r : List.copyOf(PENDING.values())) applyPending(level, r);
    }

    // ------------------------------------------------------------------ com corpo

    static void step(ServerLevel level, Raid r, long now) {
        List<CivilianBody> squad = new ArrayList<>();
        for (UUID id : r.squad)
            if (level.getEntity(id) instanceof CivilianBody b && b.isAlive()) squad.add(b);
        if (squad.isEmpty() || (r.leaving && now - r.leaveSince > LEAVE_TIMEOUT)) {
            done(level, r, squad, r.leaving ? r.leaveResult : Result.RETREATED);
            return;
        }
        if (!r.leaving && now - r.started > TIMEOUT) {
            finish(level, r, squad, Result.RETREATED);
            return;
        }
        // A coisa ficou feia (muito ferido ou perdeu metade): volta para casa com o que já pegou.
        float hp = 0;
        for (CivilianBody b : squad) hp += b.getHealth() / b.getMaxHealth();
        if (!r.leaving && RaidRules.retreat(hp / squad.size(), squad.size(), r.startCount)) {
            LivingWorld.LOG.info("Living World: a coisa ficou feia em {}: o grupo volta com o que pegou", r.t.id());
            for (CivilianBody b : squad) b.dropTarget();
            finish(level, r, squad, Result.RETREATED);
            return;
        }
        for (CivilianBody b : squad) dry(b, true);
        // Monstro perto: larga o posto e luta (a IA de luta de sempre); sem monstro, volta ao trabalho.
        boolean fighting = false;
        for (CivilianBody b : squad) {
            LivingEntity threat = nearestThreat(level, b, 10);
            if (threat != null) {
                if (b.onDuty()) b.setDuty(null, null);
                if (b.getTarget() == null) b.engage(threat);
                fighting = true;
            }
        }
        if (now % 200 == 0) {
            CivilianBody b0 = squad.get(0);
            LivingWorld.LOG.info("Living World: incursão {}: {} em {} (vida {}%), trecho {}/{}, luta={}, {} spawners e {} baús feitos",
                    r.t.id(), b0.getName().getString(), b0.blockPosition().toShortString(), Math.round(hp * 100 / squad.size()),
                    r.wp, r.path == null ? 0 : r.path.size(), fighting, r.mode == Mode.SEAL ? 0 : r.step, r.reached);
        }
        if (r.leaving) {
            leave(level, r, squad, now, fighting);
            return;
        }
        switch (r.mode) {
            case SEAL -> seal(level, r, squad, now, fighting);
            case CLEAR, ADVENTURE -> clear(level, r, squad, now, fighting);
        }
    }

    static void seal(ServerLevel level, Raid r, List<CivilianBody> squad, long now, boolean fighting) {
        // Sem entrada conhecida (achada pelos spawners): o mapa mostra por onde se desce.
        if (r.plugs == null && r.t.id().startsWith(DungeonFinder.CLUSTER)) {
            r.start = squad.get(0).blockPosition();
            r.route = DungeonRoute.fromHere(level, r.t.bounds(), r.start, false);
            r.plugs = plugs(level, r);
        }
        int count = r.plugs != null ? r.plugs.size() : r.t.entrances().size();
        if (r.step >= count) {
            finish(level, r, squad, Result.SEALED);
            return;
        }
        BlockPos e;
        Vec3 stand;
        if (r.plugs != null) {
            Plug pl = r.plugs.get(r.step);
            e = pl.center();
            stand = Vec3.atBottomCenterOf(pl.stand());
            if (fighting) return;
            Walk w = walk(level, r, squad, pl.stand(), now); // pelo mapa até a boca
            if (w == Walk.NO_WAY) {
                r.step++;
                r.sealQueue = null;
                return;
            }
            if (w == Walk.WALKING) return;
        } else {
            e = r.t.entrances().get(r.step);
            // Ficam do lado de fora, a 2 blocos da abertura, lado a lado.
            stand = Vec3.atBottomCenterOf(e.relative(outward(r.t, e), 2));
        }
        post(squad, stand, Vec3.atCenterOf(e), fighting);
        if (fighting) return;
        CivilianBody worker = squad.stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(stand))).orElseThrow();
        if (worker.distanceToSqr(stand) > 3.5 * 3.5) return; // ainda chegando
        if (r.sealQueue == null) r.sealQueue = r.plugs != null ? new ArrayList<>(r.plugs.get(r.step).blocks()) : sealBlocks(level, r.t, e);
        if (now - r.lastBlock < RaidRules.SEAL_BLOCK_TICKS) return;
        // Pula o que já foi tapado (ou que alguém tapou).
        while (!r.sealQueue.isEmpty() && !level.getBlockState(r.sealQueue.get(0)).canBeReplaced()) r.sealQueue.remove(0);
        if (r.sealQueue.isEmpty()) {
            r.step++;
            r.sealQueue = null;
            return;
        }
        BlockPos p = r.sealQueue.get(0);
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(p)).isEmpty()) return; // tem alguém no lugar
        Settlement home = sim().communities().settlement(r.t.settlement()).orElse(null);
        BlockState block = home == null ? null : takeSealBlock(home);
        if (block == null) {
            finish(level, r, squad, Result.FAILED_NO_MATERIAL);
            return;
        }
        r.sealQueue.remove(0);
        r.lastBlock = now;
        r.reached++;
        level.setBlockAndUpdate(p, block);
        worker.getLookControl().setLookAt(Vec3.atCenterOf(p));
        worker.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, p, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1f, 0.9f);
    }

    static void clear(ServerLevel level, Raid r, List<CivilianBody> squad, long now, boolean fighting) {
        // Aventureiros vão atrás do tesouro: os baús, do mais perto ao mais fundo (numa masmorra grande do Dungeon
        // Crawl são quase cem spawners; quebrando todos antes, o tempo acabava sem abrir um baú). Quem limpa é o CLEAR.
        if (r.mode == Mode.ADVENTURE) {
            loot(level, r, squad, now, fighting);
            return;
        }
        while (r.step < r.t.spawners().size() && !level.getBlockState(r.t.spawners().get(r.step)).is(Blocks.SPAWNER)) {
            r.step++;
            r.progress = 0;
        }
        if (r.step >= r.t.spawners().size()) {
            if (r.mode == Mode.ADVENTURE) loot(level, r, squad, now, fighting);
            else finish(level, r, squad, Result.CLEARED);
            return;
        }
        BlockPos sp = r.t.spawners().get(r.step);
        if (r.lastStep != r.step) {
            r.lastStep = r.step;
            r.stepSince = now;
        }
        if (now - r.stepSince > RaidRules.REACH_TIMEOUT && r.progress == 0) { // não acha caminho: pula este
            r.step++;
            return;
        }
        BlockPos stand = standNear(level, sp);
        if (stand == null) stand = sp.above();
        if (fighting) return;
        Walk w = walk(level, r, squad, stand, now);
        if (w == Walk.NO_WAY) { // nenhum caminho até ele no mapa: pula este
            r.step++;
            return;
        }
        if (w == Walk.WALKING) return;
        post(squad, Vec3.atBottomCenterOf(stand), Vec3.atCenterOf(sp), false);
        CivilianBody worker = squad.stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(Vec3.atCenterOf(sp)))).orElseThrow();
        if (worker.distanceToSqr(Vec3.atCenterOf(sp)) > 3.2 * 3.2) return; // ainda chegando
        r.progress += PERIOD;
        worker.getLookControl().setLookAt(Vec3.atCenterOf(sp));
        if (r.progress % 6 == 0) {
            worker.swing(InteractionHand.MAIN_HAND);
            level.playSound(null, sp, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1f, 0.8f);
        }
        level.destroyBlockProgress(worker.getId(), sp, Math.min(9, r.progress * 10 / RaidRules.SPAWNER_BREAK_TICKS));
        if (r.progress < RaidRules.SPAWNER_BREAK_TICKS) return;
        level.destroyBlockProgress(worker.getId(), sp, -1);
        level.destroyBlock(sp, false, worker);
        r.reached++;
        torch(level, r.t.settlement(), stand);
        LivingWorld.LOG.info("Living World: {} quebrou um spawner em {}", worker.getName().getString(), sp.toShortString());
        r.step++;
        r.progress = 0;
    }

    /** Tira do estoque um bloco para tapar: pedregulho primeiro, depois qualquer tábua (combinado com o chat das vilas). */
    @Nullable
    static BlockState takeSealBlock(Settlement home) {
        if (home.stockpile().remove(COBBLE, 1) == 1) return Blocks.COBBLESTONE.defaultBlockState();
        Key plank = home.stockpile().first(DungeonRaid::isPlank);
        if (plank == null || home.stockpile().remove(plank, 1) < 1) return null;
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(plank.toString()));
        return ((net.minecraft.world.item.BlockItem) item).getBlock().defaultBlockState();
    }

    static boolean isPlank(Key k) {
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(k.toString()));
        return item instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock().defaultBlockState().is(net.minecraft.tags.BlockTags.PLANKS);
    }

    /** Tocha do estoque no chão onde o soldado ficou (se tiver tocha e o lugar servir). */
    static void torch(ServerLevel level, UUID settlement, BlockPos at) {
        Settlement home = sim().communities().settlement(settlement).orElse(null);
        if (home == null || !level.getBlockState(at).canBeReplaced() || !Blocks.TORCH.defaultBlockState().canSurvive(level, at)) return;
        if (home.stockpile().remove(TORCH, 1) < 1) return;
        level.setBlockAndUpdate(at, Blocks.TORCH.defaultBlockState());
        level.playSound(null, at, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1f, 1f);
    }

    /** Põe o pelotão no posto (andando pelo caminho), lado a lado; em luta, não mexe. */
    static void post(List<CivilianBody> squad, Vec3 at, Vec3 look, boolean fighting) {
        if (fighting) return;
        for (int i = 0; i < squad.size(); i++) {
            CivilianBody b = squad.get(i);
            double off = (i - (squad.size() - 1) / 2.0) * 1.2;
            Vec3 side = new Vec3(look.z - at.z, 0, at.x - look.x);
            side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
            b.setDutyWalk(at.add(side.scale(off)), look);
        }
    }

    /**
     * Quem carrega o saque ganha uma mochila (Sophisticated Backpacks, se instalado) e fica com ela: vira o aventureiro
     * de mochila da vila.
     */
    static void giveBackpack(ServerLevel level, CivilianBody carrier) {
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sophisticatedbackpacks", "backpack");
        if (!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) return;
        UUID persona = carrier.personaId().orElse(null);
        if (persona == null) return;
        var gear = dev.aetherfall.lwe.combat.loot.LootSavedData.get(level.getServer()).gearFor(persona);
        if (gear.backpack.isEmpty()) gear.backpack = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id));
        carrier.setBackpack(gear.backpack);
    }

    // ------------------------------------------------------------------ aventura: os baús

    static void loot(ServerLevel level, Raid r, List<CivilianBody> squad, long now, boolean fighting) {
        if (r.chests == null) {
            ensureRoute(level, r, squad);
            r.chests = new ArrayList<>(Treasure.containers(level, r.t.bounds(), r.t.entrances().isEmpty() ? null : r.t.entrances().get(0)));
            // Com o mapa: só os baús que dá para alcançar, do mais perto da entrada para o mais fundo.
            if (r.route != null) {
                DungeonRoute route = r.route;
                if (r.routeBars == null) r.routeBars = DungeonRoute.fromHere(level, r.t.bounds(), r.start, true);
                DungeonRoute wide = r.routeBars;
                r.chests.removeIf(c -> route.nearestCell(c) == null && wide.nearestCell(c) == null);
                r.chests.sort(Comparator.comparingLong(c -> route.nearestCell(c) != null ? route.steps(route.nearestCell(c))
                        : 100_000 + wide.steps(wide.nearestCell(c))));
            }
            LivingWorld.LOG.info("Living World: {} baús para abrir em {}", r.chests.size(), r.t.id());
        }
        if (r.chests.isEmpty()) {
            finish(level, r, squad, Result.LOOTED);
            return;
        }
        BlockPos c = r.chests.get(0);
        if (!c.equals(r.lastChest)) {
            r.lastChest = c;
            r.stepSince = now;
        }
        if (now - r.stepSince > RaidRules.REACH_TIMEOUT && r.openTicks == 0) { // não acha caminho: pula este baú
            r.chests.remove(0);
            return;
        }
        if (!Treasure.isContainer(level, c)) {
            r.chests.remove(0);
            r.openTicks = 0;
            return;
        }
        BlockPos stand = standNear(level, c);
        if (stand == null) {
            r.chests.remove(0); // não dá para chegar
            return;
        }
        if (fighting) return;
        Walk w = walk(level, r, squad, stand, now);
        if (w == Walk.NO_WAY) {
            r.chests.remove(0);
            return;
        }
        if (w == Walk.WALKING) return;
        post(squad, Vec3.atBottomCenterOf(stand), Vec3.atCenterOf(c), false);
        CivilianBody worker = squad.stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(Vec3.atCenterOf(c)))).orElseThrow();
        if (worker.distanceToSqr(Vec3.atCenterOf(c)) > 2.8 * 2.8) return; // ainda chegando
        worker.getLookControl().setLookAt(Vec3.atCenterOf(c));
        if (r.openTicks == 0) Treasure.lid(level, c, true);
        r.openTicks += PERIOD;
        if (r.openTicks < 20) return; // olhando o que tem dentro, como um jogador
        // Pega tudo; cada um do grupo olha se serve para ele (melhor armadura, arma, acessório).
        List<net.minecraft.world.item.ItemStack> found = Treasure.take(level, c, worker);
        for (net.minecraft.world.item.ItemStack st : found) {
            List<net.minecraft.world.item.ItemStack> left = List.of(st);
            for (CivilianBody b : squad) {
                if (left.isEmpty()) break;
                List<net.minecraft.world.item.ItemStack> next = new ArrayList<>();
                for (var x : left) next.addAll(dev.aetherfall.lwe.combat.loot.Adventurer.offer(b, x));
                left = next;
            }
            r.bag.addAll(left);
        }
        Treasure.lid(level, c, false);
        r.reached++;
        LivingWorld.LOG.info("Living World: {} abriu um baú em {} ({} itens)", worker.getName().getString(), c.toShortString(), found.size());
        r.chests.remove(0);
        r.openTicks = 0;
    }

    /** Acabou o trabalho (ou ficou feio): se alguém está lá embaixo, primeiro sobem pelo caminho; depois termina. */
    static void finish(ServerLevel level, Raid r, List<CivilianBody> squad, Result result) {
        // "Deu certo" sem ter alcançado nada (tudo pulado por falta de caminho): não é sucesso.
        if ((result == Result.LOOTED || result == Result.CLEARED || result == Result.SEALED) && r.reached == 0
                && !(r.t.spawners().isEmpty() && r.mode != Mode.SEAL && r.chests != null && r.chests.isEmpty() && r.lastChest == null))
            result = Result.UNREACHABLE;
        if (!r.leaving && r.route != null && squad.stream().anyMatch(b -> underground(level, b))) {
            r.leaving = true;
            r.leaveSince = level.getGameTime();
            r.leaveResult = result;
            r.pathFor = null;
            r.path = null;
            LivingWorld.LOG.info("Living World: o grupo sobe de volta pela masmorra {} ({})", r.t.id(), result);
            return;
        }
        done(level, r, squad, result);
    }

    /** Está mais de 4 blocos abaixo do chão de fora. */
    static boolean underground(ServerLevel level, CivilianBody b) {
        return b.getBlockY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getBlockX(), b.getBlockZ()) - 4;
    }

    /** Subindo pelo mapa até a superfície (lutando no caminho, se aparecer monstro). */
    static void leave(ServerLevel level, Raid r, List<CivilianBody> squad, long now, boolean fighting) {
        if (squad.stream().noneMatch(b -> underground(level, b))) {
            done(level, r, squad, r.leaveResult);
            return;
        }
        if (fighting) return;
        if (r.path == null) {
            CivilianBody last = squad.stream().min(Comparator.comparingInt(CivilianBody::getBlockY)).orElseThrow();
            DungeonRoute map = r.route.nearestCell(last.blockPosition()) != null || r.routeBars == null ? r.route : r.routeBars;
            BlockPos cell = map.nearestCell(last.blockPosition());
            r.path = cell == null ? null : map.up(cell);
            r.full = DungeonRoute.lastFull;
            r.wp = 0;
            if (r.path == null) {
                done(level, r, squad, r.leaveResult); // perdido no mapa: segue com a rotina
                return;
            }
        }
        if (follow(r, squad, now)) done(level, r, squad, r.leaveResult);
    }

    enum Walk { THERE, WALKING, NO_WAY }

    /** O mapa da masmorra a partir de onde o grupo está (uma vez por incursão). */
    static void ensureRoute(ServerLevel level, Raid r, List<CivilianBody> squad) {
        if (r.route != null) return;
        long t0 = System.nanoTime();
        r.start = squad.get(0).blockPosition();
        r.route = DungeonRoute.fromHere(level, r.t.bounds(), r.start, false);
        LivingWorld.LOG.info("Living World: mapa da masmorra {}: {} lugares em {} ms", r.t.id(), r.route.size(),
                (System.nanoTime() - t0) / 1_000_000);
    }

    /** Leva o grupo pelo mapa até perto de {@code stand}: THERE quando já está no último trecho. */
    static Walk walk(ServerLevel level, Raid r, List<CivilianBody> squad, BlockPos stand, long now) {
        ensureRoute(level, r, squad);
        if (!stand.equals(r.pathFor)) {
            r.pathFor = stand;
            r.wp = 0;
            DungeonRoute map = r.route;
            BlockPos to = map.nearestCell(stand);
            if (to == null) { // sem quebrar nada não chega: tenta o mapa que quebra grades
                if (r.routeBars == null) r.routeBars = DungeonRoute.fromHere(level, r.t.bounds(), r.start, true);
                map = r.routeBars;
                to = map.nearestCell(stand);
            }
            if (to == null) {
                r.path = null;
                return Walk.NO_WAY;
            }
            r.using = map;
            CivilianBody lead = squad.stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(Vec3.atCenterOf(stand)))).orElseThrow();
            BlockPos from = map.nearestCell(lead.blockPosition());
            r.path = from == null ? map.down(to) : map.between(from, to);
            r.full = DungeonRoute.lastFull;
            if (r.path == null) return Walk.NO_WAY;
            LivingWorld.LOG.info("Living World: caminho até {}: {} pontos, começa {}", stand.toShortString(), r.path.size(),
                    r.path.subList(0, Math.min(4, r.path.size())).stream().map(BlockPos::toShortString).toList());
            r.stepSince = now;
        }
        if (r.path == null) return Walk.NO_WAY;
        int before = r.wp;
        boolean there = follow(r, squad, now);
        if (r.wp != before) r.stepSince = now; // andou: não conta como preso
        return there ? Walk.THERE : Walk.WALKING;
    }

    /** Segue os pontos do trecho; todos vão para o ponto atual. Verdadeiro quando chegou no último. */
    static boolean follow(Raid r, List<CivilianBody> squad, long now) {
        List<BlockPos> path = r.path;
        if (r.wpPath != path) {
            r.wpPath = path;
            r.wpSince = now;
        }
        while (r.wp < path.size() - 1) {
            Vec3 at = Vec3.atBottomCenterOf(path.get(r.wp));
            // Chegou de verdade: perto no plano e na mesma altura. (Com 2,2 blocos de folga o guarda "chegava" na porta
            // estando do lado de fora da parede, e ia direto ao baú dando a volta na sala sem achar a entrada.)
            boolean reached = squad.stream().anyMatch(b -> {
                double dx = b.getX() - at.x, dz = b.getZ() - at.z;
                return dx * dx + dz * dz < 1.4 * 1.4 && Math.abs(b.getY() - at.y) < 1.1;
            });
            if (!reached) break;
            r.wp++;
            r.wpSince = now;
        }
        if (r.wp >= path.size() - 1) return true;
        Vec3 at = Vec3.atBottomCenterOf(path.get(r.wp));
        breakBars(squad, at, now);
        Vec3 look = Vec3.atCenterOf(path.get(r.wp + 1));
        for (CivilianBody b : squad) {
            dry(b, true);
            // Nadando, o caminho do jogo se perde (ele não planeja nado): vai reto para o ponto, boiando, e na beirada
            // dá o impulso para sair (ver dry). Em terra, caminho de verdade.
            // Nadando, ou preso há 5 s no mesmo ponto (degrau de meia altura que o caminho do jogo não entende):
            // segue o mapa bloco a bloco.
            boolean wet = swimming(b);
            Vec3 swim = wet || now - r.wpSince > 100 ? swimTarget(r.full, b) : null;
            if (swim != null && wet) {
                // Nadando como o jogador: fica no posto (a rotina da vila não assume) e dá a braçada para o próximo
                // passo; na beirada, pula para fora.
                b.setDuty(swim, look);
                stroke(b, swim);
            } else if (swim != null) b.setDuty(swim, look);
            else b.setDutyWalk(at, look);
        }
        return false;
    }

    /** Quem vai na frente quebra a grade de ferro que fecha o caminho (uma a cada meio segundo, com o som da picareta). */
    static void breakBars(List<CivilianBody> squad, Vec3 toward, long now) {
        CivilianBody lead = squad.stream().min(Comparator.comparingDouble(b -> b.position().distanceToSqr(toward))).orElse(null);
        if (lead == null || now % 10 != 0) return;
        ServerLevel level = (ServerLevel) lead.level();
        Vec3 dir = toward.subtract(lead.position());
        dir = new Vec3(dir.x, 0, dir.z);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        for (double step = 0.6; step <= 1.6; step += 0.5)
            for (int dy = 0; dy <= 1; dy++)
                for (int side = -1; side <= 1; side++) {
                    Vec3 q = lead.position().add(dir.scale(step)).add(-dir.z * side * 0.6, dy + 0.2, dir.x * side * 0.6);
                    BlockPos p = BlockPos.containing(q);
                    if (!DungeonRoute.isBars(level.getBlockState(p))) continue;
                    lead.getLookControl().setLookAt(Vec3.atCenterOf(p));
                    lead.swing(InteractionHand.MAIN_HAND);
                    level.destroyBlock(p, false, lead);
                    LivingWorld.LOG.info("Living World: {} quebrou uma grade em {}", lead.getName().getString(), p.toShortString());
                    return;
                }
    }

    /**
     * Na incursão o grupo nada: o caminho pode cruzar água e quem está nela boia (o NPC sozinho afundava e se afogava
     * no lago na frente da torre da masmorra). Volta ao normal quando a incursão acaba.
     */
    static void dry(CivilianBody b, boolean on) {
        b.getNavigation().setCanFloat(on);
        // Boia como o jogador segurando o pulo: na água, sobe até a cabeça ficar fora.
        if (on && b.isInWater() && b.getFluidHeight(FluidTags.WATER) > b.getFluidJumpThreshold())
            b.setDeltaMovement(b.getDeltaMovement().add(0, 0.08, 0)); // a cada 2 ticks
        // Na água batendo numa beirada (a porta um degrau acima do lago): dá o impulso e sobe, como o jogador.
        if (on && b.isInWater() && b.horizontalCollision && b.getDeltaMovement().y < 0.25)
            b.setDeltaMovement(b.getDeltaMovement().x, 0.42, b.getDeltaMovement().z);
    }

    /**
     * Braçada de quem nada: empurra para o próximo passo do caminho (como o jogador apertando para frente na água) e,
     * com a beirada perto e mais alta, pula para fora. Move o corpo pela física do jogo, então as pernas balançam (antes
     * ele era posto em cima da beirada de uma vez e parecia deslizar).
     */
    static void stroke(CivilianBody b, Vec3 target) {
        Vec3 d = new Vec3(target.x - b.getX(), 0, target.z - b.getZ());
        double len = d.length();
        Vec3 v = b.getDeltaMovement();
        if (len > 0.05) {
            d = d.scale(Math.min(0.09, len * 0.5) / len);
            v = new Vec3(v.x * 0.5 + d.x, v.y, v.z * 0.5 + d.z);
            b.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
            b.yBodyRot = b.getYRot();
        }
        double up = target.y - b.getY();
        // Beirada perto e mais alta: impulso de pulo (a água freia, por isso forte) para cair em cima dela.
        if (up > 0.3 && up < 1.7 && len < 1.4 && v.y < 0.3) v = new Vec3(v.x, 0.5, v.z);
        b.setDeltaMovement(v);
    }

    /** Na água ou boiando em cima dela (com os pés na superfície o jogo nem sempre diz "na água"). */
    static boolean swimming(CivilianBody b) {
        if (b.isInWater()) return true;
        if (b.onGround()) return false;
        BlockPos p = b.blockPosition();
        return b.level().getFluidState(p).is(FluidTags.WATER) || b.level().getFluidState(p.below()).is(FluidTags.WATER);
    }

    /** Nadando: o próximo passo do caminho para quem nada (nulo se longe do caminho). */
    @Nullable
    static Vec3 swimTarget(List<BlockPos> full, CivilianBody b) {
        int best = -1;
        double bd = 9.0;
        for (int i = 0; i < full.size(); i++) {
            double d = Vec3.atBottomCenterOf(full.get(i)).distanceToSqr(b.position());
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        if (best < 0) return null;
        // Fora do passo mais perto: primeiro entra nele (alinha na frente da porta, sem ir na diagonal contra a quina).
        Vec3 here = Vec3.atBottomCenterOf(full.get(best));
        double ox = here.x - b.getX(), oz = here.z - b.getZ();
        if (ox * ox + oz * oz > 0.45 * 0.45) return here;
        // No passo: o próximo é mais alto (sair da água, degrau)? vai nele; senão olha dois à frente.
        // Perto de mudar de altura (sair da água, degrau, porta), um passo de cada vez; no plano, dois à frente.
        int next = Math.min(full.size() - 1, best + 1), after = Math.min(full.size() - 1, best + 2);
        if (full.get(next).getY() != full.get(best).getY() || full.get(after).getY() != full.get(best).getY())
            return Vec3.atBottomCenterOf(full.get(next));
        return Vec3.atBottomCenterOf(full.get(after));
    }

    static void done(ServerLevel level, Raid r, List<CivilianBody> squad, Result result) {
        for (CivilianBody b : squad) dry(b, false);
        RAIDS.remove(r.t.id());
        for (CivilianBody b : squad) b.setDuty(null, null); // volta para a rotina (que leva para casa)
        LivingWorld.LOG.info("Living World: incursão em {} terminou: {}", r.t.id(), result);
        List<net.minecraft.world.item.ItemStack> brought = Treasure.deposit(level, r.t.settlement(), r.bag);
        r.bag.clear();
        Outcome o = new Outcome(r.t.settlement(), r.t.id(), result, brought);
        for (Consumer<Outcome> l : LISTENERS) l.accept(o);
    }

    // ------------------------------------------------------------------ em números

    static boolean resolveInNumbers(ServerLevel level, Raid r) {
        WorldSim sim = sim();
        Settlement home = sim.communities().settlement(r.t.settlement()).orElse(null);
        if (home == null) return false;
        double strength = strength(r.t.settlement());
        Result result;
        if (r.mode == Mode.SEAL) {
            int need = r.t.entrances().size() * 9;
            int have = home.stockpile().count(COBBLE);
            for (Key k : home.stockpile().items()) if (isPlank(k)) have += home.stockpile().count(k);
            if (have < need) result = Result.FAILED_NO_MATERIAL; // não gasta nada se não dá para tapar tudo
            else {
                for (int i = 0; i < need; i++) takeSealBlock(home);
                result = Result.SEALED;
                PENDING.put(r.t.id(), r);
            }
        } else {
            var rnd = level.getRandom();
            boolean ok = rnd.nextDouble() < RaidRules.clearChance(strength, r.t.spawners().size());
            List<Persona> fighters = new ArrayList<>();
            for (UUID id : home.residents())
                sim.personas().get(id).filter(p -> p.alive() && sim.professionOf(p).map(d -> d.armed()).orElse(false)).ifPresent(fighters::add);
            int squad = Math.min(RaidRules.MAX_SQUAD, fighters.size());
            int dead = RaidRules.losses(strength, r.t.spawners().size(), squad, rnd.nextDouble());
            for (int i = 0; i < dead && i < fighters.size(); i++) sim.killPersona(fighters.get(i), level.getGameTime());
            result = ok ? (r.mode == Mode.ADVENTURE ? Result.LOOTED : Result.CLEARED) : Result.RETREATED;
            if (ok) PENDING.put(r.t.id(), r);
            // Aventura em números: o saque sai da tabela de baú de masmorra do jogo (um baú por spawner, no mínimo 2).
            if (ok && r.mode == Mode.ADVENTURE) {
                var table = level.getServer().reloadableRegistries().getLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SIMPLE_DUNGEON);
                var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                        .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, r.t.bounds().getCenter().getCenter())
                        .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
                for (int i = 0; i < Math.max(2, r.t.spawners().size()); i++) r.bag.addAll(table.getRandomItems(params));
            }
        }
        List<net.minecraft.world.item.ItemStack> brought = Treasure.deposit(level, r.t.settlement(), r.bag);
        r.bag.clear();
        LivingWorld.LOG.info("Living World: incursão em {} resolvida em números: {}", r.t.id(), result);
        Outcome o = new Outcome(r.t.settlement(), r.t.id(), result, brought);
        for (Consumer<Outcome> l : LISTENERS) l.accept(o);
        return true;
    }

    /** O lugar carregou e ninguém está olhando: põe no mundo o que aconteceu em números. */
    static void applyPending(ServerLevel level, Raid r) {
        if (!r.t.dimension().equals(level.dimension())) return;
        BlockPos c = r.t.bounds().getCenter();
        if (!level.hasChunkAt(c) || level.getNearestPlayer(c.getX(), c.getY(), c.getZ(), 48, e -> true) != null) return;
        PENDING.remove(r.t.id());
        if (r.mode == Mode.SEAL) {
            for (BlockPos e : r.t.entrances()) if (level.hasChunkAt(e)) for (BlockPos p : sealBlocks(level, r.t, e))
                level.setBlockAndUpdate(p, Blocks.COBBLESTONE.defaultBlockState());
        } else {
            for (BlockPos sp : r.t.spawners())
                if (level.hasChunkAt(sp) && level.getBlockState(sp).is(Blocks.SPAWNER)) {
                    level.setBlockAndUpdate(sp, Blocks.AIR.defaultBlockState());
                    BlockPos s = standNear(level, sp);
                    if (s != null) torch(level, r.t.settlement(), s);
                }
        }
    }

    // ------------------------------------------------------------------ geometria

    /** Para onde é "fora" da entrada: o lado mais longe do centro da estrutura. */
    static Direction outward(Target t, BlockPos e) {
        Vec3 c = t.bounds().getCenter().getCenter();
        double dx = e.getX() + 0.5 - c.x, dz = e.getZ() + 0.5 - c.z;
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    /**
     * As bocas da masmorra pelo mapa: para cada spawner, o primeiro passo coberto (abaixo do chão de fora) no caminho
     * que vem da superfície. Tapa a passagem ali (3 de largura, 3 de altura), ficando 3 passos antes, do lado de fora.
     */
    static List<Plug> plugs(ServerLevel level, Raid r) {
        if (r.route == null) r.route = DungeonRoute.build(level, r.t.bounds());
        List<Plug> out = new ArrayList<>();
        for (BlockPos sp : r.t.spawners()) {
            BlockPos cell = r.route.nearestCell(sp);
            List<BlockPos> chain = cell == null ? null : r.route.rawUp(cell);
            if (chain == null) continue;
            java.util.Collections.reverse(chain); // da superfície para baixo
            int i = 0;
            while (i < chain.size() && !covered(level, chain.get(i))) i++;
            if (i >= chain.size()) continue;
            BlockPos c = chain.get(i);
            if (out.stream().anyMatch(o -> o.center().distSqr(c) < 6 * 6)) continue;
            List<BlockPos> blocks = new ArrayList<>();
            for (int y = 0; y < 3; y++)
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos p = c.offset(dx, y, dz);
                        BlockState st = level.getBlockState(p);
                        if (st.canBeReplaced() && st.getFluidState().isEmpty() && (y > 0 || covered(level, p))) blocks.add(p);
                    }
            out.add(new Plug(c, chain.get(Math.max(0, i - 3)), blocks));
        }
        LivingWorld.LOG.info("Living World: {} boca(s) para tapar em {}", out.size(), r.t.id());
        return out;
    }

    /** Tem bloco por cima (está dentro, não no chão aberto). */
    static boolean covered(ServerLevel level, BlockPos p) {
        return p.getY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - 1;
    }

    /** Blocos para tapar a entrada: o vão de até 3 de largura e 3 de altura no plano da abertura. */
    static List<BlockPos> sealBlocks(ServerLevel level, Target t, BlockPos e) {
        Direction out = outward(t, e);
        Direction side = out.getClockWise();
        List<BlockPos> list = new ArrayList<>();
        for (int y = 0; y < 3; y++)
            for (int s = -1; s <= 1; s++) {
                BlockPos p = e.relative(side, s).above(y);
                BlockState st = level.getBlockState(p);
                if (st.canBeReplaced() && st.getFluidState().isEmpty()) list.add(p);
            }
        return list;
    }

    /** Um lugar para ficar em pé ao lado do spawner (até 2 blocos), ou nulo. */
    @Nullable
    static BlockPos standNear(ServerLevel level, BlockPos sp) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(sp.offset(-2, -2, -2), sp.offset(2, 1, 2))) {
            BlockState floor = level.getBlockState(p.below());
            if (!floor.isFaceSturdy(level, p.below(), Direction.UP) || !level.getBlockState(p).canBeReplaced()
                    || !level.getBlockState(p.above()).canBeReplaced()) continue;
            double d = p.distSqr(sp);
            if (d < bestD) {
                bestD = d;
                best = p.immutable();
            }
        }
        return best;
    }

    @Nullable
    static LivingEntity nearestThreat(ServerLevel level, CivilianBody b, double r) {
        LivingEntity best = null;
        double bd = r * r;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(r, 4, r), e -> e.isAlive() && b.isThreat(e))) {
            double d = e.distanceToSqr(b);
            if (d < bd) {
                bd = d;
                best = e;
            }
        }
        return best;
    }
}
