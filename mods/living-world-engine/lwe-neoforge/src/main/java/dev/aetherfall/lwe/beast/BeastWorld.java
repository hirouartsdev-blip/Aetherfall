package dev.aetherfall.lwe.beast;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.compat.IceAndFireCompat;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.threat.BeastEvents;
import dev.aetherfall.lwe.sim.threat.ThreatBook;
import dev.aetherfall.lwe.sim.threat.ThreatService;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * As feras grandes no mundo de verdade (perto dos jogadores) e a ligação com a simulação em números
 * ({@link ThreatService}).
 *
 * <ul>
 *   <li><b>Alarme:</b> fera acordada a até {@link BeastConfig#ALARM_RANGE} blocos da vila: o sino toca, a vila entra
 *       em alerta (quem não luta corre para dentro de casa, os guardas defendem, os magos lançam).</li>
 *   <li><b>Covis:</b> as estruturas de fera do Ice and Fire (ninho, caverna, templo...) entram no registro quando o
 *       chunk delas carrega; feras vistas perto de jogadores também.</li>
 *   <li><b>Estrago:</b> o fogo, o gelo, o raio e os golpes das feras numa construção da vila deixam uma marca; a vila
 *       repõe os blocos depois ({@code build.Rebuilder}). Explosões (creeper, canhão) também.</li>
 *   <li><b>Fim do ataque:</b> quando a fera vai embora ou morre, o ataque entra no registro (crônica e boatos), com
 *       os mortos e as construções atingidas. Quem matou a fera perto da vila ganha fama com os moradores que viram.</li>
 * </ul>
 */
public final class BeastWorld {
    private static volatile BeastWorld instance;

    private final MinecraftServer server;
    private final WorldSim sim;
    private final BeastSavedData saved;
    private final ThreatService threats;
    private final Map<UUID, Encounter> encounters = new HashMap<>();
    private final ConcurrentLinkedQueue<Runnable> pending = new ConcurrentLinkedQueue<>();
    private final dev.aetherfall.lwe.build.Rebuilder rebuilder;
    private final dev.aetherfall.lwe.magic.CityWard cityWard;

    /** Uma fera atacando uma vila agora (não vai para o save: se o servidor cair no meio, o ataque só não é contado). */
    static final class Encounter {
        final String family;
        Optional<Key> type;
        final Set<UUID> beasts = new HashSet<>();
        final Set<UUID> residents;
        final long start;
        long lastSeen;
        Vec3 at;
        boolean slain;
        int bells;
        final Set<UUID> hitBuildings = new HashSet<>();

        Encounter(String family, Optional<Key> type, Set<UUID> residents, long now, Vec3 at) {
            this.family = family; this.type = type; this.residents = residents; this.start = now; this.lastSeen = now; this.at = at;
        }
    }

    /** O ataque acaba depois de tanto tempo sem a fera por perto. */
    static final long QUIET_TICKS = 20 * 120;

    private BeastWorld(MinecraftServer server, WorldSim sim, BeastSavedData saved) {
        this.server = server;
        this.sim = sim;
        this.saved = saved;
        this.threats = new ThreatService(sim, saved.book());
        threats.setConfig(BeastConfig.threatConfig());
        var scheduler = LweServer.get().map(LweServer::scheduler).orElseThrow();
        scheduler.register("livingworld:beasts", 1000, 29, (now, budget) -> {
            threats.setConfig(BeastConfig.threatConfig());
            boolean done = threats.slice(now, budget);
            saved.setDirty();
            return done;
        });
        scheduler.register("livingworld:beast-watch", 20, 31, this::watch);
        this.cityWard = new dev.aetherfall.lwe.magic.CityWard(server, sim, scheduler); // barreira arcana (opcional)
        this.rebuilder = new dev.aetherfall.lwe.build.Rebuilder(server, sim, threats, scheduler,
                s -> !BeastConfig.rebuild() || encounters.containsKey(s.id()));
        sim.bus().subscribe(BeastEvents.Raided.class, e -> announce(e.raid()));
        sim.bus().subscribe(BeastEvents.ExpeditionReturned.class, e -> announce(e.expedition()));
        sim.bus().subscribe(BeastEvents.DragonHatched.class, e -> announceText("§6🐉§r O ovo de dragão de "
                + sim.communities().settlement(e.settlement()).map(Settlement::name).orElse("?") + " chocou: a facção tem um dragão"));
        sim.bus().subscribe(BeastEvents.LairFound.class, e -> threats.book().lair(e.lair()).ifPresent(l ->
                LivingWorld.LOG.info("Living World: 🐉 covil de {} registrado em {}, {}", Beasts.label(l.type, l.family),
                        Math.round(l.where.x()), Math.round(l.where.z()))));
        sim.bus().subscribe(BeastEvents.Rebuilt.class, e -> LivingWorld.LOG.info("Living World: 🔨 {} terminou de consertar o que a fera estragou",
                sim.communities().settlement(e.settlement()).map(Settlement::name).orElse("?")));
    }

    public static Optional<BeastWorld> get() { return Optional.ofNullable(instance); }
    public ThreatService threats() { return threats; }
    public dev.aetherfall.lwe.build.Rebuilder rebuilder() { return rebuilder; }
    public dev.aetherfall.lwe.magic.CityWard cityWard() { return cityWard; }
    public WorldSim sim() { return sim; }

    // ------------------------------------------------------------------ ligação com o mod

    /** Chamado uma vez pelo construtor do mod. */
    public static void init(IEventBus bus) {
        bus.addListener((ServerStartedEvent e) -> start(e.getServer()));
        bus.addListener((ServerStoppedEvent e) -> instance = null);
        bus.addListener(BeastWorld::onDeath);
        bus.addListener(BeastWorld::onChunkLoad);
        bus.addListener(BeastWorld::onExplosion);
        bus.addListener((RegisterCommandsEvent e) -> registerCommands(e.getDispatcher()));
    }

    private static boolean hooked;

    static void start(MinecraftServer server) {
        BeastConfig.applyManaRule();
        var sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        if (!hooked) { // uma vez só: o Ice and Fire não tem como desligar o ouvinte
            hooked = true;
            IceAndFireCompat.listen((beast, x, y, z) -> get().ifPresent(w -> {
                // Sopro que atravessa uma nave voadora queima a nave (DragonShips).
                if (dev.aetherfall.lwe.compat.AeronauticsCompat.present() && beast instanceof LivingEntity le
                        && beast.level() instanceof ServerLevel sl && Beasts.isDragon(le))
                    DragonShips.breath(sl, le, new Vec3(x, y, z));
                w.damaged(beast.level(), BlockPos.containing(x, y, z));
            }));
        }
        BeastSavedData saved = server.overworld().getDataStorage().computeIfAbsent(BeastSavedData.factory(), BeastSavedData.NAME);
        instance = new BeastWorld(server, sim, saved);
        LivingWorld.LOG.info("Living World: feras — {} covis conhecidos, {} ataques no registro, {} consertos{}",
                saved.book().lairs().size(), saved.book().raids().size(), saved.book().repairs().size(),
                IceAndFireCompat.loaded() ? "" : " (Ice and Fire não instalado: só o que já estava no save)");
    }

    public void markDirty() { saved.setDirty(); }

    // ------------------------------------------------------------------ alarme e ataques físicos

    private boolean watch(long now, Budget budget) {
        Runnable r;
        while ((r = pending.poll()) != null) r.run();
        if (!BeastConfig.enabled()) return true;
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (bodies == null) return true;
        // Dragão contra nave voadora: a cada 10 segundos, algum dragão por perto pode mergulhar contra uma nave.
        if (now % 200 == 100 && IceAndFireCompat.loaded() && dev.aetherfall.lwe.compat.AeronauticsCompat.present())
            DragonShips.hunt(server, now);
        // Feras perto dos jogadores entram no registro (onde caçam), a cada 10 segundos.
        if (now % 200 == 0) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.isSpectator()) continue;
                ServerLevel level = p.serverLevel();
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(128, 96, 128), Beasts::active)) {
                    threats.sighted(Beasts.family(e).orElseThrow(), typeKey(e.getType()), loc(level, e.position()), Beasts.power(e), now);
                }
            }
        }
        for (Settlement s : sim.communities().settlements()) {
            if (!budget.hasTime()) return false;
            if (s.abandoned() || !threats.watched(s)) {
                Encounter gone = encounters.remove(s.id());
                if (gone != null) finish(s, gone, now);
                continue;
            }
            ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
            if (level == null) continue;
            look(level, s, now);
            if (IceAndFireCompat.loaded()) threats.book().dragonOf(s.id()).ifPresent(d -> FactionDragons.tick(level, s, d, now));
        }
        return true;
    }

    /**
     * O sino só toca para fera que alguém da vila vê de verdade: dentro da vila, ou à vista (sem parede nem morro no
     * meio) de um morador com corpo a até 48 blocos. Sem moradores com corpo (ninguém olhando), vale a distância.
     */
    private boolean seenByVillage(Settlement s, LivingEntity e, double distSqrToCenter) {
        double inside = s.radius() + 8;
        if (distSqrToCenter < inside * inside) return true;
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (bodies == null) return true;
        boolean anyBody = false;
        for (UUID id : s.residents()) {
            LivingEntity watcher = bodies.body(id).orElse(null);
            if (watcher == null || !watcher.isAlive()) continue;
            anyBody = true;
            if (watcher.distanceToSqr(e) < 48 * 48 && watcher.hasLineOfSight(e)) return true;
        }
        return !anyBody;
    }

    void look(ServerLevel level, Settlement s, long now) {
        double r = s.radius() + BeastConfig.alarmRange();
        Vec3 c = new Vec3(s.center().x(), s.center().y(), s.center().z());
        AABB box = new AABB(c.x - r, c.y - 64, c.z - r, c.x + r, c.y + 128, c.z + r);
        LivingEntity seen = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, Beasts::active)) {
            double d = e.position().distanceToSqr(c);
            if (d < best && seenByVillage(s, e, d)) { best = d; seen = e; }
        }
        Encounter enc = encounters.get(s.id());
        if (seen == null) {
            if (enc != null && now - enc.lastSeen > QUIET_TICKS) {
                encounters.remove(s.id());
                finish(s, enc, now);
            }
            return;
        }
        String family = Beasts.family(seen).orElseThrow();
        Optional<Key> type = Optional.of(typeKey(seen.getType()));
        if (enc == null) {
            Set<UUID> alive = new HashSet<>(s.residents());
            enc = new Encounter(family, type, alive, now, seen.position());
            encounters.put(s.id(), enc);
            LivingWorld.LOG.info("Living World: 🔔 {} avistado a {} blocos de {} — sino tocando, moradores para dentro",
                    Beasts.label(type, family), Math.round(Math.sqrt(best)), s.name());
            for (ServerPlayer p : level.players()) {
                if (p.position().distanceToSqr(c) < (r + 32) * (r + 32))
                    p.displayClientMessage(Component.literal("§6🔔 O sino de " + s.name() + " está tocando: " + Beasts.label(type, family) + "!"), true);
            }
        }
        enc.lastSeen = now;
        enc.at = seen.position();
        enc.beasts.add(seen.getUUID());
        // Sino: três badaladas no começo e depois uma a cada 10 segundos enquanto a fera estiver por perto.
        if (enc.bells < 3 || (now - enc.start) % 200 < 20) {
            level.playSound(null, BlockPos.containing(c.x, c.y + 2, c.z), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3f, 0.9f + 0.05f * enc.bells);
            enc.bells++;
        }
        // Alerta da vila (o mesmo do vigia da torre): quem não luta corre para casa; os guardas olham para ela.
        dev.aetherfall.lwe.build.Lookout.raise(s, seen.position(), now);
        // Guardas e magos livres vão para cima da fera quando ela está agressiva e ao alcance (no chão ou voando baixo).
        // Dragão calmo passando: ninguém atira (seria dar motivo para ele atacar a vila).
        final LivingEntity beast = seen;
        if (Beasts.hostile(seen)) for (UUID id : s.residentList()) {
            LweServer.get().flatMap(LweServer::embodiment).flatMap(b -> b.body(id)).ifPresent(b -> {
                if (b instanceof CivilianBody cb && cb.isFighter() && cb.getTarget() == null && !cb.onDuty()
                        && cb.distanceToSqr(beast) < 40 * 40 && beast.getY() < cb.getY() + 12) cb.setTarget(beast);
            });
        }
    }

    /** O ataque acabou: registra (crônica e boatos) com os mortos e as construções atingidas. */
    void finish(Settlement s, Encounter enc, long now) {
        int dead = 0;
        for (UUID id : enc.residents) if (sim.personas().get(id).map(p -> !p.alive()).orElse(true)) dead++;
        boolean repelled = enc.slain || dead == 0;
        threats.physicalRaid(s, enc.family, enc.type, new Location(s.center().dimension(), enc.at.x, enc.at.y, enc.at.z),
                repelled, enc.slain, dead, enc.hitBuildings.size(), now);
        saved.setDirty();
    }

    private void announceText(String text) {
        dev.aetherfall.lwe.core.LweChat.ops(server, text);
    }

    private void announce(ThreatBook.Expedition e) {
        String what = e.fought() ? (e.won() ? "venceu o dragão do ninho" : "foi derrotada pelo dragão do ninho") : "achou o ninho vazio";
        announceText("§6🐉§r A expedição de " + e.settlementName() + " (" + e.party() + " lutadores) " + what
                + (e.dead() > 0 ? " · " + e.dead() + " mortos" : "") + (e.gold() > 0 ? " · " + e.gold() + " barras de ouro" : "")
                + (e.egg() ? " · §etrouxe um ovo de dragão!§r" : ""));
    }

    private void announce(ThreatBook.Raid r) {
        String what = Beasts.label(r.type(), r.family());
        StringBuilder sb = new StringBuilder("§6🐉§r ");
        sb.append(r.physical() ? "Ataque de " : "Notícia: ").append(what).append(r.physical() ? " em " : " atacou ").append(r.settlementName());
        sb.append(r.slain() ? " — a fera foi morta" : r.physical() ? " — a fera foi embora" : r.repelled() ? " — rechaçado" : "");
        List<String> parts = new ArrayList<>();
        if (r.dead() > 0) parts.add(r.dead() + (r.dead() == 1 ? " morto" : " mortos"));
        if (r.burned() > 0) parts.add(r.burned() + (r.burned() == 1 ? " construção atingida" : " construções atingidas"));
        if (r.livestock() > 0) parts.add(r.livestock() + " animais levados");
        if (r.foodLost() > 0) parts.add(r.foodLost() + " de comida perdida");
        if (!parts.isEmpty()) sb.append(" · ").append(String.join(", ", parts));
        dev.aetherfall.lwe.core.LweChat.ops(server, sb.toString());
    }

    // ------------------------------------------------------------------ morte de fera

    static void onDeath(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide) return;
        var family = Beasts.family(e.getEntity());
        if (family.isEmpty()) return;
        get().ifPresent(w -> w.slain(e.getEntity(), family.get(), e.getSource().getEntity()));
    }

    void slain(LivingEntity beast, String family, Entity killer) {
        // O dragão de uma facção morreu: ela perde o dragão.
        for (var d : threats.book().dragons()) {
            if (!d.dead && d.entity.filter(beast.getUUID()::equals).isPresent()) {
                d.dead = true;
                saved.setDirty();
                String name = sim.communities().settlement(d.settlement).map(Settlement::name).orElse("?");
                announceText("§6🐉§r O dragão de " + name + " morreu" + (killer != null ? " (" + killer.getName().getString() + ")" : ""));
                return;
            }
        }
        if (beast instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()) return; // dragão de alguém
        ServerLevel level = (ServerLevel) beast.level();
        long now = level.getGameTime();
        Location where = loc(level, beast.position());
        Settlement near = nearestSettlement(where, BeastConfig.alarmRange());
        threats.slain(family, where, Optional.ofNullable(near).map(Settlement::id), now);
        if (near == null) { saved.setDirty(); return; }
        Encounter enc = encounters.get(near.id());
        if (enc != null) enc.slain = true;
        String what = Beasts.label(Optional.of(typeKey(beast.getType())), family);
        // Quem matou ganha fama: os moradores que viram contam aos outros (boato), e o lutador da vila ganha experiência.
        if (killer instanceof ServerPlayer player) {
            Rumor fact = new Rumor(UUID.randomUUID(), Deed.HELPED_COMMUNITY, Subject.player(player.getUUID()), Subject.settlement(near.id()),
                    near.faction(), Optional.of(near.id()), now, Optional.of(where), family.equals("dragon") ? 2f : 1.2f);
            List<Persona> witnesses = witnesses(level, near, beast.position());
            sim.witness(fact, witnesses, now);
            player.displayClientMessage(Component.literal("§6" + near.name() + " não vai esquecer: você matou o " + what + "."), false);
            LivingWorld.LOG.info("Living World: 🐉 {} matou {} perto de {} ({} moradores viram)", player.getGameProfile().getName(), what,
                    near.name(), witnesses.size());
        } else if (killer instanceof CivilianBody cb) {
            cb.persona().ifPresent(p -> p.addVeterancy(family.equals("dragon") ? 25 : 8));
            LivingWorld.LOG.info("Living World: 🐉 {} de {} matou {}", cb.persona().map(Persona::name).orElse("?"), near.name(), what);
        }
        saved.setDirty();
    }

    private List<Persona> witnesses(ServerLevel level, Settlement s, Vec3 at) {
        List<Persona> out = new ArrayList<>();
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, new AABB(at, at).inflate(64))) {
            b.persona().filter(p -> s.residents().contains(p.id())).ifPresent(out::add);
        }
        return out;
    }

    // ------------------------------------------------------------------ estrago e covis

    /** Uma fera (ou explosão) estragou o bloco em {@code pos}: se for de uma construção da vila, marca para conserto. */
    public void damaged(net.minecraft.world.level.Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        Location where = loc(sl, Vec3.atCenterOf(pos));
        for (Settlement s : sim.communities().settlements()) {
            if (s.center().horizontalDistance(where) > s.radius() + 48) continue;
            for (Building b : s.buildings()) {
                if (!b.sited() || b.placed() <= 0) continue;
                if (pos.getX() < b.x() - 2 || pos.getX() > b.x() + b.sizeX() + 1 || pos.getZ() < b.z() - 2 || pos.getZ() > b.z() + b.sizeZ() + 1
                        || pos.getY() < b.y() - 3 || pos.getY() > b.y() + 48) continue;
                boolean known = threats.book().scars().stream().anyMatch(x -> x.building().equals(b.id()));
                if (!known) {
                    threats.book().addScar(new ThreatBook.Scar(s.id(), b.id(), pos.asLong(), now));
                    saved.setDirty();
                }
                Encounter enc = encounters.get(s.id());
                if (enc != null) enc.hitBuildings.add(b.id());
            }
        }
    }

    static void onExplosion(ExplosionEvent.Detonate e) {
        if (e.getLevel().isClientSide || e.getAffectedBlocks().isEmpty()) return;
        get().ifPresent(w -> {
            Set<Long> seen = new HashSet<>();
            for (BlockPos p : e.getAffectedBlocks()) {
                if (!e.getLevel().getBlockState(p).isAir() && seen.add(BlockPos.asLong(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2)))
                    w.damaged(e.getLevel(), p.immutable());
            }
        });
    }

    static void onChunkLoad(ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getChunk() instanceof LevelChunk chunk)) return;
        if (!IceAndFireCompat.loaded()) return;
        var starts = chunk.getAllStarts();
        if (starts.isEmpty()) return;
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var entry : starts.entrySet()) {
            var id = reg.getKey(entry.getKey());
            var family = Beasts.lairFamily(id);
            if (family.isEmpty() || !entry.getValue().isValid()) continue;
            BlockPos c = entry.getValue().getBoundingBox().getCenter();
            Key structure = Key.of(id.getNamespace(), id.getPath());
            Location where = loc(level, Vec3.atCenterOf(c));
            // O carregamento do chunk pode vir de outra thread: o registro é feito no próximo passo do servidor.
            get().ifPresent(w -> w.pending.add(() -> {
                if (w.threats.structureFound(family.get(), structure, where, level.getGameTime()).isPresent()) w.saved.setDirty();
            }));
        }
    }

    // ------------------------------------------------------------------ apoio

    static Location loc(ServerLevel level, Vec3 p) {
        return DimensionKeys.location(level, p);
    }

    static Key typeKey(net.minecraft.world.entity.EntityType<?> type) {
        return DimensionKeys.key(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type));
    }

    Settlement nearestSettlement(Location where, double margin) {
        Settlement best = null;
        double bd = Double.MAX_VALUE;
        for (Settlement s : sim.communities().settlements()) {
            if (s.abandoned()) continue;
            double d = s.center().horizontalDistance(where);
            if (d <= s.radius() + margin && d < bd) { bd = d; best = s; }
        }
        return best;
    }

    /** Ataque em andamento nesta vila (para o teste e o comando). */
    public Optional<String> encounterOf(Settlement s) {
        return Optional.ofNullable(encounters.get(s.id())).map(e -> e.family);
    }

    // ------------------------------------------------------------------ comandos

    static void registerCommands(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2))
                .then(Commands.literal("beasts").executes(BeastWorld::list)
                        .then(Commands.literal("raid").then(Commands.argument("village", StringArgumentType.greedyString())
                                .executes(BeastWorld::forceRaid)))
                        .then(Commands.literal("expedition").then(Commands.argument("village", StringArgumentType.greedyString())
                                .executes(BeastWorld::forceExpedition)))
                        .then(Commands.literal("egg").then(Commands.argument("village", StringArgumentType.greedyString())
                                .executes(BeastWorld::giveEgg)))
                        .then(Commands.literal("lair").then(Commands.argument("family", StringArgumentType.word())
                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                        dev.aetherfall.lwe.sim.threat.BeastKind.ALL.stream().map(dev.aetherfall.lwe.sim.threat.BeastKind::family), b))
                                .executes(BeastWorld::addLair)))));
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        var w = get().orElse(null);
        if (w == null) { c.getSource().sendFailure(Component.literal("Módulo das feras desligado (simulação parada)")); return 0; }
        var book = w.threats.book();
        StringBuilder sb = new StringBuilder("§6Feras§r — Ice and Fire " + (IceAndFireCompat.loaded() ? "instalado" : "§cnão instalado§r") + "\n");
        sb.append("Covis (").append(book.lairs().size()).append("):\n");
        for (var l : book.lairs()) {
            sb.append(String.format(java.util.Locale.ROOT, " %s %s em %d, %d · força %.1f · %d ataques%s%n", l.cleared ? "§8✝" : "§c●",
                    Beasts.label(l.type, l.family), Math.round(l.where.x()), Math.round(l.where.z()), l.power, l.raids,
                    l.structure.map(st -> " · " + st.path()).orElse("") + "§r"));
        }
        sb.append("Últimos ataques:\n");
        var raids = book.raids();
        for (int i = Math.max(0, raids.size() - 8); i < raids.size(); i++) {
            var r = raids.get(i);
            sb.append(String.format(" dia %d · %s em %s · %s · %d mortos · %d construções%s%n", r.tick() / 24000,
                    Beasts.label(r.type(), r.family()), r.settlementName(), r.slain() ? "fera morta" : r.repelled() ? "rechaçado" : "a fera venceu",
                    r.dead(), r.burned(), r.physical() ? " (com corpos)" : ""));
        }
        sb.append("Consertos: ").append(book.repairs().size()).append(" em números, ").append(book.scars().size()).append(" construções marcadas no mundo");
        c.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int forceRaid(CommandContext<CommandSourceStack> c) {
        var w = get().orElse(null);
        if (w == null) return 0;
        String name = StringArgumentType.getString(c, "village");
        Settlement s = w.sim.communities().settlements().stream().filter(x -> x.name().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (s == null) { c.getSource().sendFailure(Component.literal("Vila não encontrada: " + name)); return 0; }
        var lairs = w.threats.threatsTo(s);
        if (lairs.isEmpty()) { c.getSource().sendFailure(Component.literal("Nenhum covil com fera viva alcança " + s.name())); return 0; }
        long now = c.getSource().getLevel().getGameTime();
        var r = w.threats.raid(s, lairs.get(0), now, new java.util.SplittableRandom(now));
        w.saved.setDirty();
        LweServer.get().ifPresent(LweServer::markDirty);
        c.getSource().sendSuccess(() -> Component.literal("Ataque em números feito: " + r.dead() + " mortos, " + r.burned() + " construções"), true);
        return 1;
    }

    private static Settlement village(BeastWorld w, CommandContext<CommandSourceStack> c) {
        String name = StringArgumentType.getString(c, "village");
        Settlement s = w.sim.communities().settlements().stream().filter(x -> x.name().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (s == null) c.getSource().sendFailure(Component.literal("Vila não encontrada: " + name));
        return s;
    }

    /** Força uma expedição ao ninho de dragão conhecido mais perto (teste do administrador). */
    private static int forceExpedition(CommandContext<CommandSourceStack> c) {
        var w = get().orElse(null);
        if (w == null) return 0;
        Settlement s = village(w, c);
        if (s == null) return 0;
        var hoard = w.threats.book().lairs().stream().filter(l -> l.family.equals("dragon") && l.structure.isPresent())
                .min(java.util.Comparator.comparingDouble(l -> l.where.horizontalDistance(s.center()))).orElse(null);
        if (hoard == null) { c.getSource().sendFailure(Component.literal("Nenhum ninho de dragão conhecido")); return 0; }
        java.util.List<dev.aetherfall.lwe.sim.persona.Persona> fighters = new java.util.ArrayList<>();
        for (var p : w.sim.war().defenders(s)) if (w.sim.war().isFighter(p)) fighters.add(p);
        if (fighters.isEmpty()) { c.getSource().sendFailure(Component.literal(s.name() + " não tem lutadores")); return 0; }
        long now = c.getSource().getLevel().getGameTime();
        var e = w.threats.expedition(s, hoard, fighters, now, new java.util.SplittableRandom(now));
        w.saved.setDirty();
        LweServer.get().ifPresent(LweServer::markDirty);
        c.getSource().sendSuccess(() -> Component.literal("Expedição: " + (e.won() ? "vitória" : "derrota") + ", " + e.dead() + " mortos, "
                + e.gold() + " ouro" + (e.egg() ? ", ovo!" : "")), true);
        return 1;
    }

    /** Dá um ovo de dragão de fogo já chocado à vila (teste do administrador; no jogo normal só vem de expedição). */
    private static int giveEgg(CommandContext<CommandSourceStack> c) {
        var w = get().orElse(null);
        if (w == null) return 0;
        Settlement s = village(w, c);
        if (s == null) return 0;
        if (w.threats.book().dragonOf(s.id()).isPresent()) { c.getSource().sendFailure(Component.literal(s.name() + " já tem dragão")); return 0; }
        long now = c.getSource().getLevel().getGameTime();
        w.threats.giveDragon(s, "fire", "red", now, now);
        w.saved.setDirty();
        c.getSource().sendSuccess(() -> Component.literal(s.name() + " ganhou um dragão de fogo (comando de teste)"), true);
        return 1;
    }

    private static int addLair(CommandContext<CommandSourceStack> c) {
        var w = get().orElse(null);
        if (w == null) return 0;
        String fam = StringArgumentType.getString(c, "family");
        if (dev.aetherfall.lwe.sim.threat.BeastKind.of(fam).isEmpty()) { c.getSource().sendFailure(Component.literal("Família desconhecida: " + fam)); return 0; }
        Vec3 p = c.getSource().getPosition();
        var l = w.threats.sighted(fam, Key.of("iceandfire", fam.equals("dragon") ? "fire_dragon" : fam), loc(c.getSource().getLevel(), p), 1f,
                c.getSource().getLevel().getGameTime());
        w.saved.setDirty();
        c.getSource().sendSuccess(() -> Component.literal("Covil de " + Beasts.label(l.type, l.family) + " registrado aqui"), true);
        return 1;
    }
}
