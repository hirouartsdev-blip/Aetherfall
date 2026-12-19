package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingSite;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Põe no mundo, bloco por bloco, o que a obra já fez no papel ({@link Building#done()}).
 *
 * <p>Regras:
 * <ul>
 *   <li>Só trabalha quando todos os chunks do lote já estão carregados; nunca carrega nada.</li>
 *   <li>No máximo {@code building.blocksPerSecond} blocos por segundo no servidor inteiro.</li>
 *   <li>Só troca blocos "naturais" (ar, mato, terra, areia, pedra, cascalho, neve). Nunca destrói o que
 *       um jogador construiu: se aparece um bloco assim no caminho, a obra para e diz o motivo.</li>
 *   <li>O lote é conferido antes do primeiro bloco: com árvore (tronco, folha ou galho do Dynamic
 *       Trees), água, lava, obra de jogador ou terreno inclinado demais, a obra muda de lote.</li>
 *   <li>Baús e barris vão vazios (o conteúdo de saque das estruturas vanilla não é copiado).</li>
 *   <li>Com um jogador dentro da área da obra, ela espera ele sair (ninguém fica preso em parede).</li>
 * </ul>
 */
public final class BuildPlacer {
    /** Diferença máxima de altura do terreno dentro do lote. */
    static final int MAX_SLOPE = 4;
    private static final TagKey<Block> DT_BRANCHES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "branches"));
    private static final TagKey<Block> DT_LEAVES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "leaves"));
    private static final TagKey<Block> DT_ROOTY_SOIL =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "rooty_soil"));

    private final MinecraftServer server;
    private final WorldSim sim;
    private int cursor;
    /** Obras com o terreno já preparado (não precisa ir para o save: o plano é refeito a partir do mundo). */
    private final java.util.Set<java.util.UUID> terrainReady = new java.util.HashSet<>();
    /** Bloco da obra com alguém em pé no lugar: desde quando (tick) está ocupado. */
    private static final java.util.Map<java.util.UUID, Long> occupiedSince = new java.util.HashMap<>();
    /** Blocos que ficaram para depois (alguém não saía do lugar): postos assim que o lugar fica livre. */
    private static final java.util.Map<java.util.UUID, java.util.List<Deferred>> deferred = new java.util.HashMap<>();
    record Deferred(BlockPos at, BlockState state) {}
    /** Quanto tempo a obra espera alguém sair do lugar de um bloco antes de deixá-lo para depois (30 s). */
    static final long WAIT_OCCUPIED = 20 * 30;

    public BuildPlacer(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:build", 10, 7, this::pass);
    }

    private boolean pass(long tick, Budget budget) {
        if (!LweConfig.BUILDING_ENABLED.get()) return true;
        if (tick % 20 == 0) retryDeferred();
        int quota = Math.max(1, LweConfig.BLOCKS_PER_SECOND.get() / 2); // duas passadas por segundo
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        for (int n = 0; n < all.size() && quota > 0; n++) {
            if (!budget.hasTime()) return false;
            Settlement s = all.get((cursor + n) % all.size());
            for (Building b : List.copyOf(s.buildings())) { // a obra sem lote bom pode ser desfeita no meio
                if (quota <= 0 || !budget.hasTime()) break;
                if (b.toPlace() <= 0) continue;
                quota -= work(s, b, quota, budget);
            }
        }
        if (!all.isEmpty()) cursor = (cursor + 1) % all.size();
        return true;
    }

    /** Avança uma obra; devolve quantos blocos colocou. */
    int work(Settlement s, Building b, int quota, Budget budget) {
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        if (level == null) return 0;
        Optional<Blueprint> bp = LweServer.get().flatMap(x -> x.blueprintBlocks(b.plan()));
        if (bp.isEmpty()) return 0;
        if (!loaded(level, b.x(), b.z(), b.sizeX(), b.sizeZ())) return 0;
        boolean dug = dugout(b);
        if (!b.sited()) {
            Site site = dug ? evaluateDugout(level, bp.get(), b.x(), b.z(), b.rotation()) : evaluate(level, bp.get(), b.x(), b.z(), b.rotation(), true);
            if (!site.ok()) {
                boolean moved = sim.relocate(s, b, (ox, oz, w, d, r) -> loaded(level, ox, oz, w, d)
                        && (dug ? evaluateDugout(level, bp.get(), ox, oz, r) : evaluate(level, bp.get(), ox, oz, r, true)).ok(), site.why(),
                        level.getGameTime());
                boolean gone = !s.buildings().contains(b);
                LivingWorld.LOG.info("Living World: obra {} em {} — lote ruim ({}), {}", b.plan(), s.name(), site.why(),
                        moved ? "mudou para " + b.x() + ", " + b.z() : gone ? "desfeita: material de volta ao estoque, a vila escolhe outra" : "parada");
                if (gone) LweServer.get().ifPresent(LweServer::markDirty);
                return 0;
            }
            b.site(site.y());
            terrainReady.remove(b.id());
            LweServer.get().ifPresent(LweServer::markDirty);
        }
        if (playerInside(level, b, bp.get().size())) return 0;
        // Com um jogador olhando, quem põe os blocos são os construtores da aldeia, no canteiro; sem nenhum
        // construtor com corpo por perto, a obra anda devagar (alguém fora de vista trabalhando).
        boolean watched = watched(level, b);
        List<dev.aetherfall.lwe.entity.CivilianBody> crew = watched ? crew(level, s, b) : List.of();
        if (DEBUG && watched && level.getGameTime() - lastDebug >= 100 && (lastDebug = level.getGameTime()) > 0)
            LivingWorld.LOG.info("Living World [obra]: {} {} · equipe {} · terreno pronto {} · {}/{} no mundo · perto {}", s.name(), b.plan(),
                    crew.size(), terrainReady.contains(b.id()), b.placed(), b.steps(),
                    crew.stream().map(c -> c.getName().getString() + (c.handWork() != null ? "(cavando)" : "") + "@" + c.blockPosition().toShortString()).toList());
        // Com jogador olhando e nenhum construtor por perto (comendo, dormindo, em outra tarefa), nada muda no lote:
        // nenhum bloco aparece ou some sozinho. A obra continua quando eles voltam.
        if (watched && crew.isEmpty()) return 0;
        if (watched) quota = Math.min(quota, 2 * crew.size());
        // Primeiro o terreno: aplainar, encher o vão embaixo do piso e fazer a rampa em volta.
        // A toca na encosta não mexe no terreno em volta: primeiro cava o vão de dentro, bloco a bloco.
        if (dug && !terrainReady.contains(b.id()) && watched) {
            // A toca, com jogador olhando: cada construtor cava um bloco do vão com a ferramenta, como o jogador.
            List<Terrain.Change> todo = carvePlan(level, bp.get(), b, 64);
            if (todo.isEmpty()) terrainReady.add(b.id());
            else {
                int done = terrainByCrew(level, s, b, crew, todo);
                if (done > 0 || !stalled(level, b)) return done;
                return Terrain.apply(level, todo.subList(0, 1));
            }
        }
        if (dug && !terrainReady.contains(b.id())) {
            int done = carve(level, bp.get(), b, watched ? quota : Math.max(4, quota / 2));
            if (done > 0) {
                for (var body : crew) body.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                return done;
            }
            terrainReady.add(b.id());
        }
        // Árvore no lote com jogador olhando: um construtor vai até o pé da árvore e corta com machado (como o
        // jogador); quando o pé sai, a árvore cai e vai para o estoque.
        if (!dug && !terrainReady.contains(b.id()) && watched && !crew.isEmpty()) {
            BlockPos base = treeBase(level, b);
            if (base != null) {
                var cutter = crew.stream().filter(c -> c.handWork() != null && c.handWork().pos().equals(base)).findFirst()
                        .orElse(crew.stream().filter(c -> c.handWork() == null)
                                .min(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(Vec3.atCenterOf(base)))).orElse(null));
                if (cutter != null) {
                    sendTo(level, b, cutter, base);
                    if (cutter.handWork() == null && inReach(cutter, base))
                        cutter.startHandWork(dev.aetherfall.lwe.entity.HandWork.of(base, dev.aetherfall.lwe.entity.HandWork.axe(s), w -> {
                            fell(level, s, b, Integer.MAX_VALUE, base);
                            level.playSound(null, base, net.minecraft.sounds.SoundEvents.WOOD_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.8f);
                            lastWork.put(b.id(), level.getGameTime());
                        }));
                }
                if (!stalled(level, b)) return 0;
                return fell(level, s, b, 8, base); // ninguém chega ao pé da árvore há 1 min
            }
        }
        // Árvore no lote: os aldeões derrubam antes de mexer no terreno; o tronco vai para o estoque.
        if (!dug && !terrainReady.contains(b.id())) {
            int felled = fell(level, s, b, watched ? quota : Math.max(4, quota / 2));
            if (felled > 0) {
                for (var body : crew) body.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                return felled;
            }
        }
        if (!dug && !terrainReady.contains(b.id()) && watched && !crew.isEmpty()) {
            // Com jogador olhando: cada construtor anda até um bloco do chão, cava com pá ou picareta (rachando,
            // como o jogador) ou põe a terra com o bloco na mão. Nada muda sozinho de longe.
            List<Terrain.Change> todo = Terrain.plan(level, bp.get(), b, 64);
            if (todo.isEmpty()) terrainReady.add(b.id());
            else {
                int done = terrainByCrew(level, s, b, crew, todo);
                if (done > 0 || !stalled(level, b)) return done;
                return Terrain.apply(level, todo.subList(0, 1)); // ninguém alcança há 1 min: anda um bloco
            }
        }
        if (!dug && !terrainReady.contains(b.id())) {
            int done = Terrain.apply(level, Terrain.plan(level, bp.get(), b, watched ? quota : Math.max(4, quota / 2)));
            if (done > 0) {
                for (var body : crew) body.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                return done;
            }
            terrainReady.add(b.id());
        }
        int placedNow;
        if (watched && !crew.isEmpty()) {
            placedNow = placeByCrew(level, b, bp.get(), crew, budget);
            // Ninguém alcançou o próximo bloco há 1 min (caminho fechado...): a obra anda um bloco para não travar.
            if (placedNow == 0 && stalled(level, b)) placedNow = place(level, b, bp.get(), 1, budget);
        } else if (watched) placedNow = 0; // com jogador olhando, bloco só aparece pela mão de um construtor
        else placedNow = place(level, b, bp.get(), quota, budget);
        if (placedNow > 0) lastWork.put(b.id(), level.getGameTime());
        if (placedNow > 0) LweServer.get().ifPresent(LweServer::markDirty);
        return placedNow;
    }

    /** Põe até {@code quota} blocos que a obra já fez no papel. O lote precisa estar definido ({@link Building#sited()}). */
    static int place(ServerLevel level, Building b, Blueprint bp, int quota, Budget budget) {
        Placement pl = new Placement(bp.size(), b);
        WoodPalettes woods = LweServer.get().map(LweServer::woodPalettes).orElse(null);
        int placedNow = 0;
        List<Blueprint.Block> blocks = bp.blocks();
        while (placedNow < quota && b.toPlace() > 0 && budget.hasTime()) {
            Step st = placeOne(level, b, blocks.get(b.placed()), pl, woods);
            if (st == Step.OCCUPIED && !waitOrDefer(level, b, blocks.get(b.placed()), pl, woods)) return placedNow;
            if (st == Step.BLOCKED) return placedNow;
            if (st == Step.PLACED) occupiedSince.remove(b.id());
            placedNow++;
        }
        return placedNow;
    }

    enum Step { PLACED, SKIPPED, BLOCKED, OCCUPIED }

    /** O bloco já com a rotação e a madeira da obra. */
    static BlockState wanted(Blueprint.Block blk, Placement pl, Building b, WoodPalettes woods) {
        BlockState want = blk.state().rotate(pl.rotation);
        // Plantação nova nasce como broto (a planta traz pés já crescidos, de uma vila pronta).
        if (want.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop) want = crop.getStateForAge(0);
        return woods != null ? woods.swap(want, b.wood()) : want;
    }

    /** Põe o próximo bloco da obra. SKIPPED: já estava certo (ou é ar sobre ar). */
    static Step placeOne(ServerLevel level, Building b, Blueprint.Block blk, Placement pl, WoodPalettes woods) {
        BlockPos at = pl.world(blk.pos());
        BlockState want = wanted(blk, pl, b, woods);
        BlockState here = level.getBlockState(at);
        if (here.is(want.getBlock())) {
            b.markPlaced(1);
            return Step.SKIPPED;
        }
        // Água solta (bloco de água puro) dentro do lote só pode ter vindo da própria obra (o lote foi escolhido
        // sem água): o lago do pescador escorre enquanto as paredes não sobem. Pode ser trocada.
        if (!natural(here) && !here.is(Blocks.WATER)) {
            b.block("bloco " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(here.getBlock())
                    + " em " + at.toShortString() + " no caminho (não é natural; a obra não destrói construções)");
            return Step.BLOCKED;
        }
        // Ninguém fica preso dentro de bloco: com alguém em pé ali, espera ele sair.
        if (!want.getCollisionShape(level, at).isEmpty()
                && !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(at)).isEmpty()) return Step.OCCUPIED;
        level.setBlock(at, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        b.markPlaced(1);
        return want.isAir() ? Step.SKIPPED : Step.PLACED;
    }

    // ------------------------------------------------------------------ canteiro (com jogador por perto)

    /** Um jogador a até tanto do lote vê a obra: os blocos só aparecem pela mão de um construtor. */
    static final int WATCH = 48;
    /** Quão longe do bloco o construtor pode estar (ele fica fora do lote, na beira). */
    static final boolean DEBUG = Boolean.getBoolean("livingworld.debugBuild");
    private static long lastDebug;

    /** Alcance do braço, como o do jogador (medido do olho até o meio do bloco). */
    static final double REACH = 4.5;
    /** Até onde a equipe procura um lugar para ficar em pé perto do bloco. */
    static final int STAND_SEARCH = 3;
    /** Onde cada construtor (pela Persona) deve ficar agora, e quando foi pedido. */
    static final java.util.Map<java.util.UUID, Vec3> workSpot = new java.util.concurrent.ConcurrentHashMap<>();
    static final java.util.Map<java.util.UUID, Long> workSpotAt = new java.util.concurrent.ConcurrentHashMap<>();
    /** Último tick em que a obra andou com a equipe olhada. */
    static final java.util.Map<java.util.UUID, Long> lastWork = new java.util.concurrent.ConcurrentHashMap<>();

    static boolean stalled(ServerLevel level, Building b) {
        long now = level.getGameTime();
        long last = lastWork.computeIfAbsent(b.id(), k -> now);
        if (now - last < 1200) return false;
        lastWork.put(b.id(), now);
        return true;
    }

    static boolean inReach(dev.aetherfall.lwe.entity.CivilianBody body, BlockPos at) {
        return body.getEyePosition().distanceToSqr(Vec3.atCenterOf(at)) <= REACH * REACH;
    }

    /** Manda o construtor para perto de {@code at} (um lugar onde ele fica em pé e alcança o bloco). */
    static void sendTo(ServerLevel level, Building b, dev.aetherfall.lwe.entity.CivilianBody body, BlockPos at) {
        var id = body.persona().map(dev.aetherfall.lwe.sim.persona.Persona::id).orElse(null);
        if (id == null) return;
        Vec3 spot = standNear(level, b, at, body);
        workSpot.put(id, spot);
        workSpotAt.put(id, level.getGameTime());
        if (inReach(body, at)) { stuck.remove(id); return; }
        // Sem avançar até o lugar há 15 s (caminho que o navegador não acha: degrau, cerca, terreno cavado), esse
        // lugar fica marcado como ruim por 2 min e ele procura outro em volta do bloco (sem teleporte).
        double d = body.position().distanceToSqr(spot);
        long now = level.getGameTime();
        long[] st = stuck.get(id);
        if (st == null || d < st[0] / 100.0 - 1.0) stuck.put(id, new long[]{(long) (d * 100), now});
        else if (now - st[1] > 300) {
            badSpots.put(BlockPos.containing(spot), now + 2400);
            stuck.remove(id);
            spot = standNear(level, b, at, body);
            workSpot.put(id, spot);
            body.getNavigation().moveTo(spot.x, spot.y, spot.z, 0.8);
            return;
        }
        if (body.getNavigation().isDone() || body.tickCount % 20 == 0)
            body.getNavigation().moveTo(spot.x, spot.y, spot.z, 0.8);
    }

    private static final java.util.Map<BlockPos, Long> badSpots = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<java.util.UUID, long[]> stuck = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Um lugar para ficar em pé (chão firme, dois blocos de ar) de onde o braço alcança {@code at}. Prefere fora do
     * lote e perto de onde o construtor já está; não fica em cima do próprio bloco.
     */
    static Vec3 standNear(ServerLevel level, Building b, BlockPos at, dev.aetherfall.lwe.entity.CivilianBody body) {
        Vec3 best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -STAND_SEARCH; dx <= STAND_SEARCH; dx++) for (int dz = -STAND_SEARCH; dz <= STAND_SEARCH; dz++) {
            if (dx == 0 && dz == 0) continue;
            for (int dy = 1; dy >= -5; dy--) {
                int x = at.getX() + dx, y = at.getY() + dy, z = at.getZ() + dz;
                if (!level.isLoaded(m.set(x, y, z))) continue;
                if (!level.getBlockState(m.set(x, y - 1, z)).isFaceSturdy(level, m, net.minecraft.core.Direction.UP)) continue;
                if (!level.getBlockState(m.set(x, y, z)).getCollisionShape(level, m).isEmpty()) continue;
                if (!level.getBlockState(m.set(x, y + 1, z)).getCollisionShape(level, m).isEmpty()) continue;
                Long bad = badSpots.get(m.set(x, y, z));
                if (bad != null) {
                    if (bad > level.getGameTime()) break;
                    badSpots.remove(m.immutable());
                }
                Vec3 feet = new Vec3(x + 0.5, y, z + 0.5);
                if (feet.add(0, 1.6, 0).distanceToSqr(Vec3.atCenterOf(at)) > (REACH - 0.3) * (REACH - 0.3)) continue;
                boolean inside = x >= b.x() && x < b.x() + b.sizeX() && z >= b.z() && z < b.z() + b.sizeZ();
                double score = (inside ? 4 : 0) + feet.distanceTo(body.position()) * 0.3 + Math.abs(dy) * 0.5;
                if (score < bestScore) { bestScore = score; best = feet; }
                break; // um chão por coluna
            }
        }
        return best != null ? best : outside(b, at);
    }

    /** O preparo do chão feito pelos construtores, um bloco por vez cada um. */
    static int terrainByCrew(ServerLevel level, Settlement s, Building b, List<dev.aetherfall.lwe.entity.CivilianBody> crew,
                             List<Terrain.Change> todo) {
        java.util.Set<BlockPos> taken = new java.util.HashSet<>();
        for (var body : crew) if (body.handWork() != null) taken.add(body.handWork().pos());
        int done = 0;
        for (var body : crew) {
            if (body.handWork() != null) { // já cavando
                sendTo(level, b, body, body.handWork().pos());
                continue;
            }
            Terrain.Change pick = null;
            double bd = Double.MAX_VALUE;
            for (Terrain.Change ch : todo) {
                if (taken.contains(ch.pos())) continue;
                double d = ch.pos().distToCenterSqr(body.position());
                if (d < bd) { bd = d; pick = ch; }
            }
            if (pick == null) break;
            taken.add(pick.pos());
            sendTo(level, b, body, pick.pos());
            if (!inReach(body, pick.pos())) continue;
            BlockState here = level.getBlockState(pick.pos());
            final Terrain.Change ch = pick;
            if (pick.state().isAir() && !here.isAir() && here.getDestroySpeed(level, pick.pos()) >= 0) {
                // Cavar: pá na terra, picareta na pedra; o bloco racha até sair.
                body.startHandWork(dev.aetherfall.lwe.entity.HandWork.of(pick.pos(),
                        dev.aetherfall.lwe.entity.HandWork.toolFor(here, s), w -> {
                            level.setBlock(ch.pos(), ch.state(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                            var snd = here.getSoundType(level, ch.pos(), w);
                            level.playSound(null, ch.pos(), snd.getBreakSound(), net.minecraft.sounds.SoundSource.BLOCKS, snd.getVolume(), snd.getPitch());
                            lastWork.put(b.id(), level.getGameTime());
                        }));
                continue;
            }
            // Encher o vão ou trocar o chão: com o bloco na mão, olhando para o lugar.
            level.setBlock(pick.pos(), pick.state(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            body.getLookControl().setLookAt(Vec3.atCenterOf(pick.pos()));
            body.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            body.triggerAnim("action", "attack");
            var item = pick.state().getBlock().asItem();
            if (item != net.minecraft.world.item.Items.AIR) body.holdForWork(new net.minecraft.world.item.ItemStack(item));
            if (!pick.state().isAir()) {
                var snd = pick.state().getSoundType(level, pick.pos(), body);
                level.playSound(null, pick.pos(), snd.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS, (snd.getVolume() + 1f) / 2f, snd.getPitch() * 0.8f);
            }
            done++;
        }
        if (done > 0) lastWork.put(b.id(), level.getGameTime());
        return done;
    }

    static boolean watched(ServerLevel level, Building b) {
        double cx = b.x() + b.sizeX() / 2.0, cz = b.z() + b.sizeZ() / 2.0;
        for (Player p : level.players()) {
            if (p.isSpectator()) continue;
            double dx = p.getX() - cx, dz = p.getZ() - cz;
            if (dx * dx + dz * dz <= (double) WATCH * WATCH) return true;
        }
        return false;
    }

    /** Construtores da aldeia com corpo, trabalhando, perto do lote. */
    static List<dev.aetherfall.lwe.entity.CivilianBody> crew(ServerLevel level, Settlement s, Building b) {
        AABB box = new AABB(b.x() - 24, (b.sited() ? b.y() : level.getMinBuildHeight()) - 16, b.z() - 24,
                b.x() + b.sizeX() + 24, (b.sited() ? b.y() + 32 : level.getMaxBuildHeight()), b.z() + b.sizeZ() + 24);
        return level.getEntitiesOfClass(dev.aetherfall.lwe.entity.CivilianBody.class, box, e -> e.isAlive()
                && e.persona().filter(p -> s.residents().contains(p.id())).isPresent()
                && e.persona().flatMap(p -> e.sim().flatMap(sim -> sim.workNow(p, level.getGameTime())))
                        .filter(k -> k == dev.aetherfall.lwe.sim.life.WorkKind.BUILD).isPresent()
                && e.activity().filter(a -> a == dev.aetherfall.lwe.sim.life.Activity.WORK).isPresent());
    }

    /**
     * Cada construtor perto o bastante do próximo bloco põe um: olha para ele, mexe o braço, segura o
     * bloco na mão e o bloco aparece com o som de colocar. Ar (limpar o interior) não gasta a vez de ninguém.
     */
    static int placeByCrew(ServerLevel level, Building b, Blueprint bp, List<dev.aetherfall.lwe.entity.CivilianBody> crew, Budget budget) {
        Placement pl = new Placement(bp.size(), b);
        WoodPalettes woods = LweServer.get().map(LweServer::woodPalettes).orElse(null);
        List<Blueprint.Block> blocks = bp.blocks();
        int placed = 0, free = 0;
        // Cada construtor vai para perto de um dos próximos blocos (não todos para o mesmo), como jogadores
        // trabalhando juntos; quem chega perto o bastante põe com o bloco na mão.
        List<dev.aetherfall.lwe.entity.CivilianBody> order = new java.util.ArrayList<>(crew);
        order.sort(java.util.Comparator.comparing(e -> e.getUUID()));
        for (int i = 0; i < order.size(); i++) {
            int idx = nextSolid(level, b, bp, pl, woods, b.placed(), i * 3);
            if (idx >= 0) sendTo(level, b, order.get(i), pl.world(blocks.get(idx).pos()));
        }
        for (var body : crew) {
            while (b.toPlace() > 0 && budget.hasTime()) {
                Blueprint.Block blk = blocks.get(b.placed());
                BlockPos at = pl.world(blk.pos());
                BlockState want = wanted(blk, pl, b, woods);
                boolean cheap = want.isAir() || level.getBlockState(at).is(want.getBlock());
                if (!cheap && !inReach(body, at)) break;
                Step st = placeOne(level, b, blk, pl, woods);
                if (st == Step.OCCUPIED) {
                    if (waitOrDefer(level, b, blk, pl, woods)) continue;
                    return placed;
                }
                if (st == Step.BLOCKED) return placed;
                occupiedSince.remove(b.id());
                if (st == Step.SKIPPED) {
                    if (++free > 32) break;
                    continue;
                }
                placed++;
                body.getLookControl().setLookAt(Vec3.atCenterOf(at));
                body.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                body.triggerAnim("action", "attack");
                var item = want.getBlock().asItem();
                if (item != net.minecraft.world.item.Items.AIR) body.holdForWork(new net.minecraft.world.item.ItemStack(item));
                var sound = want.getSoundType(level, at, body);
                level.playSound(null, at, sound.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS,
                        (sound.getVolume() + 1f) / 2f, sound.getPitch() * 0.8f);
                break; // um bloco por construtor a cada passada
            }
        }
        return placed;
    }

    /** O índice do {@code skip}-ésimo bloco de verdade (não ar, ainda não no lugar) a partir de {@code from}; -1 se não há. */
    static int nextSolid(ServerLevel level, Building b, Blueprint bp, Placement pl, WoodPalettes woods, int from, int skip) {
        List<Blueprint.Block> blocks = bp.blocks();
        int seen = 0, last = -1;
        for (int i = from; i < blocks.size() && i < from + 200; i++) {
            Blueprint.Block blk = blocks.get(i);
            BlockState want = wanted(blk, pl, b, woods);
            if (want.isAir() || level.getBlockState(pl.world(blk.pos())).is(want.getBlock())) continue;
            last = i;
            if (seen++ >= skip) return i;
        }
        return last;
    }

    /**
     * Alguém está em pé no lugar do próximo bloco. Morador da vila: sai do lote andando (os outros continuam).
     * Se o lugar não fica livre em {@link #WAIT_OCCUPIED}, o bloco fica para depois e a obra segue: antes, um
     * aldeão parado no lugar de um bloco prendia a equipe inteira (bug A13). Devolve true se o bloco foi adiado.
     */
    static boolean waitOrDefer(ServerLevel level, Building b, Blueprint.Block blk, Placement pl, WoodPalettes woods) {
        BlockPos at = pl.world(blk.pos());
        for (var e : level.getEntitiesOfClass(dev.aetherfall.lwe.entity.CivilianBody.class, new AABB(at))) {
            Vec3 out = outside(b, at);
            e.getNavigation().moveTo(out.x, out.y, out.z, 0.8);
        }
        long now = level.getGameTime();
        long since = occupiedSince.computeIfAbsent(b.id(), k -> now);
        if (now - since < WAIT_OCCUPIED) return false;
        occupiedSince.remove(b.id());
        deferred.computeIfAbsent(b.id(), k -> new java.util.ArrayList<>()).add(new Deferred(at.immutable(), wanted(blk, pl, b, woods)));
        b.markPlaced(1);
        LivingWorld.LOG.info("Living World: obra {}: bloco em {} ocupado há 30 s, fica para depois", b.plan(), at.toShortString());
        return true;
    }

    /** Põe os blocos adiados cujo lugar já está livre. */
    private void retryDeferred() {
        var it = deferred.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            ServerLevel level = null;
            for (Settlement s : sim.communities().settlements())
                for (Building b : s.buildings())
                    if (b.id().equals(en.getKey())) level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
            if (level == null) level = server.overworld();
            final ServerLevel lv = level;
            en.getValue().removeIf(d -> {
                if (!lv.isLoaded(d.at())) return false;
                if (!lv.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(d.at())).isEmpty()) return false;
                BlockState here = lv.getBlockState(d.at());
                if (!here.is(d.state().getBlock()) && (natural(here) || here.isAir())) lv.setBlock(d.at(), d.state(), Block.UPDATE_ALL);
                return true;
            });
            if (en.getValue().isEmpty()) it.remove();
        }
    }

    /** Um ponto fora do lote, do lado mais perto de {@code at}. */
    static Vec3 outside(Building b, BlockPos at) {
        int x0 = b.x() - 2, x1 = b.x() + b.sizeX() + 1, z0 = b.z() - 2, z1 = b.z() + b.sizeZ() + 1;
        int dW = at.getX() - x0, dE = x1 - at.getX(), dN = at.getZ() - z0, dS = z1 - at.getZ();
        int m = Math.min(Math.min(dW, dE), Math.min(dN, dS));
        double x = at.getX() + 0.5, z = at.getZ() + 0.5;
        if (m == dW) x = x0 + 0.5; else if (m == dE) x = x1 + 0.5; else if (m == dN) z = z0 + 0.5; else z = z1 + 0.5;
        return new Vec3(x, b.sited() ? b.y() : at.getY(), z);
    }

    /**
     * Para onde o construtor vai: a beira do lote mais perto do próximo bloco, do lado de fora (ninguém
     * fica emparedado dentro da casa subindo). Vazio: nada a pôr com jogador olhando.
     */
    public static java.util.Optional<Vec3> crewSpot(ServerLevel level, Settlement s) {
        return crewSpot(level, s, null);
    }

    /**
     * Como {@link #crewSpot(ServerLevel, Settlement)}, mas cada construtor tem o seu lugar na beira, espalhados
     * até 4 blocos para os lados (antes todos iam para o mesmo ponto e se enroscavam, bug A14).
     */
    public static java.util.Optional<Vec3> crewSpot(ServerLevel level, Settlement s, @javax.annotation.Nullable java.util.UUID who) {
        if (who != null) {
            Vec3 mine = workSpot.get(who);
            Long at = workSpotAt.get(who);
            if (mine != null && at != null && level.getGameTime() - at < 200) return java.util.Optional.of(mine);
        }
        int slot = who == null ? 0 : Math.floorMod(who.hashCode(), 5) - 2;
        for (Building b : s.buildings()) {
            if (!b.sited() || b.toPlace() <= 0) continue;
            var bp = LweServer.get().flatMap(x -> x.blueprintBlocks(b.plan())).orElse(null);
            if (bp == null) return java.util.Optional.empty();
            Placement pl = new Placement(bp.size(), b);
            BlockPos at = pl.world(bp.blocks().get(b.placed()).pos());
            int x0 = b.x() - 1, x1 = b.x() + b.sizeX(), z0 = b.z() - 1, z1 = b.z() + b.sizeZ();
            int dW = at.getX() - x0, dE = x1 - at.getX(), dN = at.getZ() - z0, dS = z1 - at.getZ();
            int m = Math.min(Math.min(dW, dE), Math.min(dN, dS));
            double x = at.getX() + 0.5, z = at.getZ() + 0.5;
            if (m == dW || m == dE) {
                x = m == dW ? x0 + 0.5 : x1 + 0.5;
                z = Math.max(z0 + 0.5, Math.min(z1 + 0.5, z + slot));
            } else {
                z = m == dN ? z0 + 0.5 : z1 + 0.5;
                x = Math.max(x0 + 0.5, Math.min(x1 + 0.5, x + slot));
            }
            return java.util.Optional.of(new Vec3(x, b.y(), z));
        }
        return java.util.Optional.empty();
    }

    /**
     * Onde a Persona dorme: uma das camas já colocadas nas construções da vila (cada um fica com a sua; se há
     * mais gente que cama, dividem). Só conta cama que está de fato no mundo. Vazio: a vila ainda não tem cama
     * pronta (dormem perto da fogueira, no meio da vila).
     */
    public static java.util.Optional<Vec3> bedFor(ServerLevel level, Settlement s, java.util.UUID persona) {
        List<BlockPos> beds = new java.util.ArrayList<>();
        for (Building b : s.buildings()) {
            if (!b.sited() || b.placed() <= 0) continue;
            LweServer.get().flatMap(x -> x.blueprintBlocks(b.plan())).ifPresent(bp -> beds.addAll(beds(level, b, bp)));
        }
        if (beds.isEmpty()) return java.util.Optional.empty();
        int i = Math.floorMod(persona.hashCode(), beds.size());
        return java.util.Optional.of(Vec3.atBottomCenterOf(beds.get(i)));
    }

    /** Camas (a cabeceira) desta construção que já estão no mundo. */
    static List<BlockPos> beds(ServerLevel level, Building b, Blueprint bp) {
        List<BlockPos> out = new java.util.ArrayList<>();
        Placement pl = new Placement(bp.size(), b);
        int n = Math.min(b.placed(), bp.blocks().size());
        for (int i = 0; i < n; i++) {
            var blk = bp.blocks().get(i);
            if (!(blk.state().getBlock() instanceof net.minecraft.world.level.block.BedBlock)
                    || blk.state().getValue(net.minecraft.world.level.block.BedBlock.PART) != net.minecraft.world.level.block.state.properties.BedPart.HEAD) continue;
            BlockPos at = pl.world(blk.pos());
            if (level.isLoaded(at) && level.getBlockState(at).getBlock() instanceof net.minecraft.world.level.block.BedBlock) out.add(at);
        }
        return out;
    }

    // ------------------------------------------------------------------ posição e rotação

    /** Converte a posição da estrutura para o mundo, com a rotação e o canto do lote. */
    static final class Placement {
        final Rotation rotation;
        final int baseX, baseY, baseZ, minX, minZ;

        Placement(Vec3i size, Building b) {
            this(size, b.x(), b.y(), b.z(), b.rotation());
        }

        Placement(Vec3i size, int x, int y, int z, int rot) {
            rotation = Rotation.values()[rot & 3];
            BlockPos a = StructureTemplate.transform(BlockPos.ZERO, Mirror.NONE, rotation, BlockPos.ZERO);
            BlockPos c = StructureTemplate.transform(new BlockPos(size.getX() - 1, 0, size.getZ() - 1), Mirror.NONE, rotation, BlockPos.ZERO);
            minX = Math.min(a.getX(), c.getX());
            minZ = Math.min(a.getZ(), c.getZ());
            baseX = x;
            baseY = y;
            baseZ = z;
        }

        BlockPos world(BlockPos local) {
            BlockPos r = StructureTemplate.transform(local, Mirror.NONE, rotation, BlockPos.ZERO);
            return new BlockPos(baseX + r.getX() - minX, baseY + r.getY(), baseZ + r.getZ() - minZ);
        }
    }

    // ------------------------------------------------------------------ terreno

    record Site(boolean ok, int y, String why) {
        static Site bad(String why) { return new Site(false, Building.UNSITED, why); }
    }

    /**
     * Confere o lote: altura do piso (a camada de baixo da estrutura fica no nível do chão, como nas
     * vilas do jogo), inclinação, e se tudo o que a estrutura ocupa é natural, sem árvores nem água.
     */
    static Site evaluate(ServerLevel level, Blueprint bp, int ox, int oz, int rot) {
        return evaluate(level, bp, ox, oz, rot, false);
    }

    /** Blocos de árvore demais no lote (mata fechada, árvore gigante): procura outro lugar em vez de derrubar. */
    static final int MAX_FELL = 400;

    /**
     * Como {@link #evaluate(ServerLevel, Blueprint, int, int, int)}; com {@code fell}, árvore no lote não recusa o
     * lote (até {@link #MAX_FELL} blocos): a obra derruba antes ({@link #fell}). Pedido do dono, 2026-12-17: vila em
     * morro com mata ficava dias sem casa porque todo lote tinha árvore.
     */
    static Site evaluate(ServerLevel level, Blueprint bp, int ox, int oz, int rot, boolean fell) {
        int trees = 0;
        Vec3i size = bp.size();
        boolean turned = (rot & 1) == 1;
        int w = turned ? size.getZ() : size.getX(), d = turned ? size.getX() : size.getZ();
        int[] heights = new int[w * d];
        int i = 0;
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) {
            LevelChunk c = level.getChunkSource().getChunkNow((ox + dx) >> 4, (oz + dz) >> 4);
            if (c == null) return Site.bad("chunk não carregado");
            heights[i++] = surface(c, ox + dx, oz + dz);
        }
        int[] sorted = heights.clone();
        Arrays.sort(sorted);
        if (sorted[sorted.length - 1] - sorted[0] > MAX_SLOPE) return Site.bad("terreno inclinado demais");
        int ground = sorted[sorted.length / 2]; // primeiro bloco livre acima do chão (mediana)
        int y0 = ground - 1;
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) {
            LevelChunk c = level.getChunkSource().getChunkNow((ox + dx) >> 4, (oz + dz) >> 4);
            if (!grounded(c, ox + dx, oz + dz, y0)) return Site.bad("buraco ou caverna embaixo do lote");
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= w; dx++) for (int dz = -1; dz <= d; dz++) {
            boolean margin = dx < 0 || dz < 0 || dx == w || dz == d;
            LevelChunk c = level.getChunkSource().getChunkNow((ox + dx) >> 4, (oz + dz) >> 4);
            if (c == null) return Site.bad("chunk não carregado");
            for (int y = y0 - 1; y < y0 + size.getY() + (margin ? 0 : 3); y++) {
                BlockState st = c.getBlockState(p.set(ox + dx, y, oz + dz));
                if (tree(st) && st.is(BlockTags.LOGS) && !naturalCanopyNear(level, p)) {
                    // Tronco sem copa: pilar de construção, não árvore. Na beira não atrapalha; dentro, o lote é de outro.
                    if (margin) continue;
                    return Site.bad("construção no lote (" + name(st) + " em " + p.toShortString() + ")");
                }
                if (tree(st)) {
                    if (!fell) return Site.bad("árvore no lote (" + name(st) + ")");
                    if (++trees > MAX_FELL) return Site.bad("mata fechada demais no lote");
                    continue;
                }
                if (margin) continue;
                if (!st.getFluidState().isEmpty()) return Site.bad("água ou lava no lote");
                // embaixo do piso a obra não troca nada (só completa vão com terra) e acima do telhado só
                // se olha copa de árvore: nesses dois lugares basta não ser árvore nem água
                if (y >= y0 && y < y0 + size.getY() && !natural(st)) return Site.bad("construção no lote (" + name(st) + " em " + p.toShortString() + ")");
            }
        }
        return new Site(true, y0, "");
    }

    /** Até onde, acima do piso, a derrubada procura copa e galho. */
    static final int FELL_HEIGHT = 32;

    /**
     * Derruba até {@code limit} blocos de árvore no lote (e na volta de 1 bloco), de cima para baixo: tronco e galho
     * viram madeira no estoque da vila (galho do Dynamic Trees vale o tronco dele), folha some, terra de raiz vira
     * terra. As folhas de fora do lote, sem galho, caem sozinhas como no jogo.
     */
    int fell(ServerLevel level, Settlement s, Building b, int limit) {
        return fell(level, s, b, limit, null);
    }

    /** Como {@link #fell(ServerLevel, Settlement, Building, int)}; com {@code around}, só a árvore em volta desse tronco. */
    int fell(ServerLevel level, Settlement s, Building b, int limit, @javax.annotation.Nullable BlockPos around) {
        int n = 0;
        java.util.Map<dev.aetherfall.lwe.sim.id.Key, Integer> wood = new java.util.LinkedHashMap<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = b.y() + FELL_HEIGHT; y >= b.y() - 1 && n < limit; y--) {
            for (int x = b.x() - 1; x <= b.x() + b.sizeX() && n < limit; x++) {
                for (int z = b.z() - 1; z <= b.z() + b.sizeZ() && n < limit; z++) {
                    if (around != null && (Math.abs(x - around.getX()) > 3 || Math.abs(z - around.getZ()) > 3)) continue;
                    BlockState st = level.getBlockState(p.set(x, y, z));
                    if (!tree(st)) continue;
                    // Pilar de casa não é árvore (bug A8: a obra nova derrubava os troncos da casa vizinha que a própria
                    // vila tinha construído). Só corta tronco fora de qualquer construção e com copa natural perto.
                    if (insideAnyBuilding(b, x, y, z) || (st.is(BlockTags.LOGS) && !naturalCanopyNear(level, p))) continue;
                    ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock());
                    Optional<ResourceLocation> log = st.is(BlockTags.LOGS) ? Optional.of(id)
                            : dev.aetherfall.lwe.compat.DynamicTreesCompat.logOf(id);
                    log.filter(net.minecraft.core.registries.BuiltInRegistries.ITEM::containsKey)
                            .ifPresent(l -> wood.merge(dev.aetherfall.lwe.sim.id.Key.of(l.getNamespace(), l.getPath()), 1, Integer::sum));
                    boolean root = st.is(DT_ROOTY_SOIL) || id.getPath().contains("rooty");
                    level.setBlock(p, root ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    n++;
                }
            }
        }
        long now = level.getGameTime();
        wood.forEach((k, c) -> sim.stockIn(s, k, c, dev.aetherfall.lwe.sim.economy.StockReason.GATHERED, now));
        if (n > 0 && !wood.isEmpty()) LweServer.get().ifPresent(LweServer::markDirty);
        return n;
    }

    /** O pé (tronco mais baixo) de uma árvore de verdade no lote ou na beira; null se não há. */
    @javax.annotation.Nullable
    BlockPos treeBase(ServerLevel level, Building b) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = b.y() - 1; y <= b.y() + FELL_HEIGHT; y++)
            for (int x = b.x() - 1; x <= b.x() + b.sizeX(); x++)
                for (int z = b.z() - 1; z <= b.z() + b.sizeZ(); z++) {
                    BlockState st = level.getBlockState(p.set(x, y, z));
                    if (!tree(st) || !(st.is(BlockTags.LOGS) || st.getDestroySpeed(level, p) >= 0)) continue;
                    if (insideAnyBuilding(b, x, y, z) || (st.is(BlockTags.LOGS) && !naturalCanopyNear(level, p))) continue;
                    if (!st.is(BlockTags.LOGS) && !st.is(BlockTags.LEAVES) && !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath().contains("branch")) continue;
                    if (st.is(BlockTags.LEAVES)) continue;
                    return p.immutable();
                }
        return null;
    }

    /** O bloco está dentro do lote de outra construção (de qualquer povoado). */
    private boolean insideAnyBuilding(Building self, int x, int y, int z) {
        for (Settlement other : sim.communities().settlements())
            for (Building o : other.buildings()) {
                if (o == self || !o.sited()) continue;
                if (x >= o.x() && x < o.x() + o.sizeX() && z >= o.z() && z < o.z() + o.sizeZ() && y >= o.y() - 1 && y <= o.y() + 32) return true;
            }
        return false;
    }

    /** Folhas naturais (que sumiriam sozinhas) a até 4 blocos: o tronco é de árvore, não de construção. */
    static boolean naturalCanopyNear(ServerLevel level, BlockPos log) {
        for (BlockPos q : BlockPos.betweenClosed(log.offset(-4, -1, -4), log.offset(4, 6, 4))) {
            if (!level.isLoaded(q)) continue;
            BlockState st = level.getBlockState(q);
            if (st.is(BlockTags.LEAVES) && !(st.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
                    && st.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))) return true;
        }
        return false;
    }

    /** A construção é uma toca cavada na encosta (definição com {@code "site": "hillside"}). */
    private boolean dugout(Building b) {
        return sim.blueprints().plan(b.plan()).map(p -> p.def().site() == BuildingSite.HILLSIDE).orElse(false);
    }

    /** Quanto descer, a partir do topo da coluna da porta, procurando o chão de uma toca (entrada de caverna embaixo de saliência). */
    static final int DUG_SEARCH = 20;

    /**
     * Confere um lote de toca: a porta (meio da frente, local z = 0) dá para fora, com chão firme e dois
     * blocos livres na frente; o lote fica dentro da encosta (bastante rocha no volume e por cima do teto);
     * o piso tem apoio; nada de árvore, água ou coisa de jogador. Tenta do topo da coluna da porta para
     * baixo, para achar também a boca de uma caverna embaixo de uma saliência.
     */
    static Site evaluateDugout(ServerLevel level, Blueprint bp, int ox, int oz, int rot) {
        Vec3i size = bp.size();
        boolean turned = (rot & 1) == 1;
        int w = turned ? size.getZ() : size.getX(), d = turned ? size.getX() : size.getZ();
        if (!loaded(level, ox - 1, oz - 1, w + 2, d + 2)) return Site.bad("chunk não carregado");
        int doorX = size.getX() / 2, h = size.getY();
        BlockPos out0 = new Placement(size, ox, 0, oz, rot).world(new BlockPos(doorX, 0, -1));
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, out0.getX(), out0.getZ());
        String why = "sem encosta de pedra aqui";
        for (int y0 = top - 1; y0 >= top - 1 - DUG_SEARCH && y0 > level.getMinBuildHeight() + 1; y0--) {
            Placement pl = new Placement(size, ox, y0, oz, rot);
            BlockPos out = pl.world(new BlockPos(doorX, 0, -1));
            if (!firm(level.getBlockState(out)) || !passable(level.getBlockState(out.above()))
                    || !passable(level.getBlockState(out.above(2)))) continue;
            int cols = 0, floored = 0, roofed = 0, rock = 0, volume = 0;
            String bad = null;
            for (int lx = 0; lx < size.getX() && bad == null; lx++) for (int lz = 0; lz < size.getZ() && bad == null; lz++) {
                cols++;
                if (firm(level.getBlockState(pl.world(new BlockPos(lx, 0, lz))))) floored++;
                for (int ly = 1; ly < h; ly++) {
                    BlockState st = level.getBlockState(pl.world(new BlockPos(lx, ly, lz)));
                    if (tree(st)) { bad = "árvore no lote (" + name(st) + ")"; break; }
                    if (!st.getFluidState().isEmpty()) { bad = "água ou lava no lote"; break; }
                    if (!natural(st)) { bad = "construção no lote (" + name(st) + ")"; break; }
                    volume++;
                    if (firm(st)) rock++;
                }
                if (bad == null && (firm(level.getBlockState(pl.world(new BlockPos(lx, h, lz))))
                        || firm(level.getBlockState(pl.world(new BlockPos(lx, h + 1, lz)))))) roofed++;
            }
            if (bad != null) { why = bad; continue; }
            if (floored * 10 < cols * 7) { why = "piso sem apoio"; continue; }
            if (roofed * 10 < cols * 6) { why = "pouca rocha por cima (não é encosta)"; continue; }
            if (rock * 2 < volume) { why = "pouca rocha para cavar"; continue; }
            return new Site(true, y0, "");
        }
        return Site.bad(why);
    }

    /** Cava (vira ar) até {@code limit} blocos naturais do vão de dentro da toca, de cima para baixo. */
    /** O que falta cavar na toca, como mudanças de terreno (virar ar). */
    static List<Terrain.Change> carvePlan(ServerLevel level, Blueprint bp, Building b, int limit) {
        Placement pl = new Placement(bp.size(), b);
        List<Terrain.Change> out = new ArrayList<>();
        for (BlockPos local : bp.clear()) {
            if (out.size() >= limit) break;
            BlockPos at = pl.world(local);
            BlockState st = level.getBlockState(at);
            if (st.isAir() || !st.getFluidState().isEmpty() || tree(st) || !natural(st)) continue;
            out.add(new Terrain.Change(at, Blocks.AIR.defaultBlockState()));
        }
        return out;
    }

    static int carve(ServerLevel level, Blueprint bp, Building b, int limit) {
        Placement pl = new Placement(bp.size(), b);
        int n = 0;
        for (BlockPos local : bp.clear()) {
            if (n >= limit) break;
            BlockPos at = pl.world(local);
            BlockState st = level.getBlockState(at);
            if (st.isAir() || !st.getFluidState().isEmpty() || tree(st) || !natural(st)) continue;
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            n++;
        }
        return n;
    }

    /** Bloco natural firme: chão ou rocha (não ar, mato, água nem árvore). */
    private static boolean firm(BlockState st) {
        return !st.isAir() && st.getFluidState().isEmpty() && !st.canBeReplaced() && !tree(st) && natural(st)
                && st.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** Dá para passar: ar, mato baixo, neve fina. */
    private static boolean passable(BlockState st) {
        return st.getFluidState().isEmpty() && (st.isAir() || st.canBeReplaced());
    }

    /**
     * Primeiro bloco livre acima do chão de verdade: parte do mapa de altura do jogo e desce por ar,
     * mato, neve fina e barreiras (o mapa de altura para em qualquer bloco que impeça passagem).
     */
    static int surface(LevelChunk c, int x, int z) {
        int top = c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top - 1, z);
        int floor = Math.max(c.getMinBuildHeight(), top - 64);
        while (p.getY() > floor) {
            BlockState st = c.getBlockState(p);
            if (!(st.isAir() || st.is(Blocks.BARRIER) || (st.canBeReplaced() && st.getFluidState().isEmpty()))) break;
            p.move(0, -1, 0);
        }
        return p.getY() + 1;
    }

    /** Há chão firme a até {@link Terrain#MAX_FILL} blocos embaixo do piso nesta coluna. */
    static boolean grounded(LevelChunk c, int x, int z, int y0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = y0; y >= y0 - Terrain.MAX_FILL; y--) if (!Terrain.open(c.getBlockState(p.set(x, y, z)))) return true;
        return false;
    }

    /** Prepara todo o terreno de uma vez (testes e comando de administrador); no jogo é aos poucos, em {@link #work}. */
    static void prepare(ServerLevel level, Blueprint bp, Building b) {
        for (int pass = 0; pass < 8; pass++) {
            if (Terrain.apply(level, Terrain.plan(level, bp, b, Integer.MAX_VALUE)) == 0) return;
        }
    }

    static String name(BlockState st) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString();
    }

    /** Ar, mato, terra, areia, pedra, cascalho, argila, neve: o que a obra pode trocar sem apagar trabalho de ninguém. */
    public static boolean natural(BlockState st) {
        if (st.isAir()) return true;
        if (!st.getFluidState().isEmpty()) return false;
        if (tree(st)) return false;
        // Plantação e caule de abóbora/melancia são de alguém: nunca contam como natural.
        if (st.getBlock() instanceof net.minecraft.world.level.block.CropBlock
                || st.getBlock() instanceof net.minecraft.world.level.block.StemBlock
                || st.getBlock() instanceof net.minecraft.world.level.block.AttachedStemBlock) return false;
        if (st.canBeReplaced()) return true; // grama baixa, flores, neve fina
        if (undergrowth(st)) return true; // moita rasteira do Dynamic Trees: a obra limpa como mato
        // Plantas do mato, inclusive as de outros mods (lavanda do Biomes O' Plenty, flores altas, cogumelos).
        if (st.getBlock() instanceof net.minecraft.world.level.block.BushBlock
                || st.getBlock() instanceof net.minecraft.world.level.block.VineBlock) return true;
        if (st.is(BlockTags.FLOWERS) || st.is(BlockTags.REPLACEABLE_BY_TREES) || st.is(BlockTags.ICE)
                || st.is(Blocks.POWDER_SNOW) || st.is(Blocks.MUD)) return true;
        return st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.BASE_STONE_OVERWORLD)
                || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY) || st.is(Blocks.SNOW_BLOCK) || st.is(BlockTags.TERRACOTTA)
                || st.is(BlockTags.SMALL_FLOWERS) || st.is(Blocks.SWEET_BERRY_BUSH) || st.is(Blocks.SUGAR_CANE)
                || st.is(BlockTags.CORAL_PLANTS) || st.is(Blocks.MOSS_BLOCK) || st.is(Blocks.MOSS_CARPET)
                // Abóbora e melancia soltas nascem sozinhas; pedras e minérios de mods (ochrum do Create etc.) são terreno.
                || st.is(Blocks.PUMPKIN) || st.is(Blocks.MELON)
                || st.is(net.neoforged.neoforge.common.Tags.Blocks.STONES) || st.is(net.neoforged.neoforge.common.Tags.Blocks.ORES);
    }

    /** Tronco, folha, ou partes de árvore do Dynamic Trees: a obra nunca derruba árvore. */
    public static boolean tree(BlockState st) {
        if (undergrowth(st)) return false;
        if (st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES) || st.is(DT_BRANCHES) || st.is(DT_LEAVES) || st.is(DT_ROOTY_SOIL))
            return true;
        // Cogumelo gigante e as peças do Dynamic Trees sem tag (casca do tronco grosso, chapéu e talo de cogumelo).
        if (st.getBlock() instanceof net.minecraft.world.level.block.HugeMushroomBlock || st.is(Blocks.MUSHROOM_STEM)) return true;
        String ns = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace();
        return DT_NAMESPACES.contains(ns);
    }

    /** O Dynamic Trees e os addons dele no Aetherfall (raízes, galhos e cascas sem tag ficam nesses nomes). */
    private static final java.util.Set<String> DT_NAMESPACES = java.util.Set.of("dynamictrees", "dynamictreesplus", "dense_dynamictrees",
            "dtbop", "dtterralith", "dtquark", "dtru", "dtnatures_spirit");

    /** Moita rasteira (folhas de arbusto do Dynamic Trees, sem tronco): é mato, não árvore. */
    static boolean undergrowth(BlockState st) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath().contains("undergrowth");
    }

    static boolean loaded(ServerLevel level, int ox, int oz, int w, int d) {
        for (int cx = (ox - 1) >> 4; cx <= (ox + w) >> 4; cx++)
            for (int cz = (oz - 1) >> 4; cz <= (oz + d) >> 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        return true;
    }

    private static boolean playerInside(ServerLevel level, Building b, Vec3i size) {
        AABB box = new AABB(b.x(), b.y(), b.z(), b.x() + b.sizeX(), b.y() + size.getY() + 1, b.z() + b.sizeZ());
        return !level.getEntitiesOfClass(Player.class, box, p -> !p.isSpectator()).isEmpty();
    }
}
