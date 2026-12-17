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

        Raid(Target t, Mode mode, long now) {
            this.t = t;
            this.mode = mode;
            this.started = now;
        }
    }

    static final Key COBBLE = Key.of("minecraft", "cobblestone"), TORCH = Key.of("minecraft", "torch");
    static final int PERIOD = 2, TIMEOUT = 6000, LOOK = 48;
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
        boolean watched = level.hasChunkAt(first) && level.getNearestPlayer(first.getX(), first.getY(), first.getZ(), 96, false) != null;
        Raid r = new Raid(t, mode, now);
        if (!watched && !withBodies) return resolveInNumbers(level, r);
        List<CivilianBody> squad = level.getEntitiesOfClass(CivilianBody.class, new AABB(first).inflate(LOOK * 2, 24, LOOK * 2),
                        b -> b.isAlive() && b.isFighter() && !b.isLookout() && !b.retreating() && !inRaid(b.getUUID())
                                && b.persona().flatMap(Persona::home).map(t.settlement()::equals).orElse(false)).stream()
                .sorted(Comparator.comparingDouble(b -> b.distanceToSqr(Vec3.atCenterOf(first))))
                .limit(RaidRules.MAX_SQUAD).toList();
        if (squad.size() < RaidRules.MIN_SQUAD) return false;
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
        if (squad.isEmpty() || now - r.started > TIMEOUT) {
            finish(level, r, squad, Result.RETREATED);
            return;
        }
        // A coisa ficou feia (muito ferido ou perdeu metade): volta para casa com o que já pegou.
        float hp = 0;
        for (CivilianBody b : squad) hp += b.getHealth() / b.getMaxHealth();
        if (RaidRules.retreat(hp / squad.size(), squad.size(), r.startCount)) {
            LivingWorld.LOG.info("Living World: a coisa ficou feia em {}: o grupo volta com o que pegou", r.t.id());
            for (CivilianBody b : squad) b.dropTarget();
            finish(level, r, squad, Result.RETREATED);
            return;
        }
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
        switch (r.mode) {
            case SEAL -> seal(level, r, squad, now, fighting);
            case CLEAR, ADVENTURE -> clear(level, r, squad, now, fighting);
        }
    }

    static void seal(ServerLevel level, Raid r, List<CivilianBody> squad, long now, boolean fighting) {
        if (r.step >= r.t.entrances().size()) {
            finish(level, r, squad, Result.SEALED);
            return;
        }
        BlockPos e = r.t.entrances().get(r.step);
        Direction out = outward(r.t, e);
        // Ficam do lado de fora, a 2 blocos da abertura, lado a lado.
        Vec3 stand = Vec3.atBottomCenterOf(e.relative(out, 2));
        post(squad, stand, Vec3.atCenterOf(e), fighting);
        if (fighting) return;
        CivilianBody worker = squad.stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(stand))).orElseThrow();
        if (worker.distanceToSqr(stand) > 3.5 * 3.5) return; // ainda chegando
        if (r.sealQueue == null) r.sealQueue = sealBlocks(level, r.t, e);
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
        post(squad, Vec3.atBottomCenterOf(stand), Vec3.atCenterOf(sp), fighting);
        if (fighting) return;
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
        if (r.chests == null) r.chests = Treasure.containers(level, r.t.bounds(), r.t.entrances().isEmpty() ? null : r.t.entrances().get(0));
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
        post(squad, Vec3.atBottomCenterOf(stand), Vec3.atCenterOf(c), fighting);
        if (fighting) return;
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

    static void finish(ServerLevel level, Raid r, List<CivilianBody> squad, Result result) {
        // "Deu certo" sem ter alcançado nada (tudo pulado por falta de caminho): não é sucesso.
        if ((result == Result.LOOTED || result == Result.CLEARED || result == Result.SEALED) && r.reached == 0
                && !(r.t.spawners().isEmpty() && r.mode != Mode.SEAL && r.chests != null && r.chests.isEmpty() && r.lastChest == null))
            result = Result.UNREACHABLE;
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
        if (!level.hasChunkAt(c) || level.getNearestPlayer(c.getX(), c.getY(), c.getZ(), 48, false) != null) return;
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
