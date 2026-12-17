package dev.aetherfall.lwe.goblin;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.goblin.GoblinLines;
import dev.aetherfall.lwe.sim.goblin.GoblinParty;
import dev.aetherfall.lwe.sim.goblin.GoblinTemper;
import dev.aetherfall.lwe.sim.goblin.HomeClues;
import dev.aetherfall.lwe.sim.goblin.PrankService;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.CartographyTableBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LoomBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerSetSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Travessuras dos Goblins no mundo (item 13.3, doc 26): junta as pistas da casa dos jogadores pelos eventos (nunca
 * varre o mundo, nunca lê baú), roda o {@link PrankService} a cada segundo e oferece o gancho do porteiro para o chat
 * do Diálogo. Quem mexe nos corpos é o {@link PartyBody}, chamado pela rotina de cada Goblin.
 */
public final class Goblins {
    private static PrankService service;
    private static GoblinSavedData saved;
    /** Portas achadas por festa (não vai para o save: é achada de novo). */
    private static final Map<UUID, HouseDoor> DOORS = new HashMap<>();
    /** Pistas repetidas: o mesmo bloco, do mesmo tipo, só conta de novo depois de 30 s. */
    private static final Map<String, Long> RECENT = new HashMap<>();
    /** Posição de cada jogador no último minuto (pista "tempo parado"). */
    private static final Map<UUID, net.minecraft.world.phys.Vec3> LAST_POS = new HashMap<>();
    /** Quem ouve o dono da casa chegar na porta guardada (chat do Diálogo). */
    private static final List<BiConsumer<ServerPlayer, UUID>> AT_DOOR = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final Map<UUID, Long> AT_DOOR_LAST = new HashMap<>();
    private static long lastLine = -1000;
    private static boolean heightHooked;

    /** Goblin da festa perto da casa ou dentro da vila: a altura guardada é a do chão de verdade. */
    static boolean exactHeight(UUID persona) {
        PrankService s = service;
        if (s == null || !s.involved(persona)) return false;
        GoblinParty p = s.party().orElse(null);
        var sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (p == null || sim == null) return false;
        Location at = sim.personas().get(persona).map(Persona::location).orElse(null);
        if (at == null) return false;
        if (at.horizontalDistance(p.house()) <= 20) return true;
        return sim.communities().settlement(p.settlement()).filter(h -> at.horizontalDistance(h.center()) <= h.radius() + 8).isPresent();
    }
    private static String lastPhase = "";

    private Goblins() {}

    public static void register(IEventBus bus) {
        bus.addListener((ServerStartedEvent e) -> start(e.getServer()));
        bus.addListener((ServerStoppingEvent e) -> stop());
        bus.addListener((RegisterCommandsEvent e) -> GoblinCommands.register(e.getDispatcher()));
        bus.addListener(Goblins::onRightClickBlock);
        bus.addListener(Goblins::onWakeUp);
        bus.addListener(Goblins::onSetSpawn);
        bus.addListener(Goblins::onDamaged);
        bus.addListener((ServerTickEvent.Post e) -> {
            if (service != null && e.getServer().getTickCount() % 5 == 0) PartyBody.animate(e.getServer());
        });
    }

    // ------------------------------------------------------------------ início e fim

    static void start(MinecraftServer server) {
        var lwe = LweServer.get().orElse(null);
        WorldSim sim = lwe == null ? null : lwe.sim().orElse(null);
        if (sim == null) return;
        saved = GoblinSavedData.get(server);
        service = new PrankService(sim, saved.book());
        service.setConfig(GoblinConfig.service());
        sim.addAwayCheck(service.awayCheck());
        if (!heightHooked) {
            heightHooked = true;
            dev.aetherfall.lwe.embodiment.EmbodimentManager.keepsHeight(Goblins::exactHeight);
        }
        lwe.scheduler().register("livingworld:goblins", 20, 11, (tick, budget) -> {
            pass(server, tick);
            return true;
        });
        LivingWorld.LOG.info("Living World: travessuras dos Goblins ativas (alvo: {}, festa: {})",
                saved.book().target().map(t -> t.name()).orElse("nenhum"), saved.book().party().map(Object::toString).orElse("nenhuma"));
    }

    static void stop() {
        PartyBody.tidyAll();
        service = null;
        saved = null;
        DOORS.clear();
        RECENT.clear();
        LAST_POS.clear();
        AT_DOOR_LAST.clear();
    }

    public static Optional<PrankService> service() { return Optional.ofNullable(service); }

    // ------------------------------------------------------------------ passo de 1 s

    static void pass(MinecraftServer server, long now) {
        if (service == null) return;
        service.setConfig(GoblinConfig.service());
        lingerClues(server, now);
        PrankService.World world = new PrankService.World() {
            @Override public boolean online(UUID p) { return server.getPlayerList().getPlayer(p) != null; }
            @Override public String name(UUID p) {
                ServerPlayer sp = server.getPlayerList().getPlayer(p);
                return sp == null ? "" : sp.getGameProfile().getName();
            }
        };
        var before = service.party().map(GoblinParty::id).orElse(null);
        service.tick(world, now);
        GoblinParty p = service.party().orElse(null);
        if (p == null) {
            if (before != null) { PartyBody.tidyAll(); DOORS.clear(); LivingWorld.LOG.info("Living World: festa Goblin terminou"); }
            return;
        }
        String phase = p.phase().name();
        if (!phase.equals(lastPhase)) {
            LivingWorld.LOG.info("Living World: festa Goblin na casa de {} — {} ({} Goblins){}", playerName(server, p.player()), phase,
                    p.members().size(), p.endReason().isEmpty() ? "" : ", motivo: " + p.endReason());
            lastPhase = phase;
            if (p.phase() == GoblinParty.Phase.LEAVING) PartyBody.tidyAll();
        }
        ServerLevel level = levelOf(server, p.house());
        if (level == null) return;
        // A porta: achada uma vez, quando a casa estiver carregada (algum jogador perto).
        if (!DOORS.containsKey(p.id())) {
            BlockPos anchor = BlockPos.containing(p.house().x(), p.house().y(), p.house().z());
            if (level.hasChunk(anchor.getX() >> 4, anchor.getZ() >> 4)) {
                HouseDoor d = HouseDoor.find(level, anchor);
                if (d != null) {
                    DOORS.put(p.id(), d);
                    p.setDoorstep(DimensionKeys.location(level, net.minecraft.world.phys.Vec3.atBottomCenterOf(d.outside())));
                    LivingWorld.LOG.info("Living World: porta da casa achada em {} (chão de dentro: {} blocos)", d.door().toShortString(), d.floor().size());
                }
            }
        }
        doorWatch(server, level, p, now);
    }

    /** O dono chegou perto da porta guardada: avisa o chat do Diálogo (no máximo a cada 30 s por jogador). */
    private static void doorWatch(MinecraftServer server, ServerLevel level, GoblinParty p, long now) {
        if (p.phase() != GoblinParty.Phase.PARTY || p.doorman().isEmpty()) return;
        HouseDoor d = DOORS.get(p.id());
        ServerPlayer owner = server.getPlayerList().getPlayer(p.player());
        if (d == null || owner == null || owner.level() != level) return;
        if (owner.blockPosition().distSqr(d.outside()) > 9 && owner.blockPosition().distSqr(d.door()) > 9) return;
        Long last = AT_DOOR_LAST.get(owner.getUUID());
        if (last != null && now - last < 600) return;
        AT_DOOR_LAST.put(owner.getUUID(), now);
        UUID doorman = p.doorman().get();
        LivingWorld.LOG.info("Living World: {} chegou na porta guardada pelo porteiro Goblin", owner.getGameProfile().getName());
        if (AT_DOOR.isEmpty()) PartyBody.doormanGlare(level, doorman, owner); // sem o Diálogo: só o gesto (as falas são de lá)
        for (var l : AT_DOOR) {
            try { l.accept(owner, doorman); }
            catch (RuntimeException ex) { LivingWorld.LOG.error("Living World: erro no ouvinte da porta Goblin", ex); }
        }
    }

    // ------------------------------------------------------------------ gancho para o chat do Diálogo

    /** O porteiro da festa na casa deste jogador (se houver festa e porteiro agora). */
    public static Optional<UUID> doorman(UUID player) {
        return service().flatMap(PrankService::party).filter(p -> p.player().equals(player) && p.phase() == GoblinParty.Phase.PARTY)
                .flatMap(GoblinParty::doorman);
    }

    public static boolean isDoorman(UUID persona) {
        return service().flatMap(PrankService::party).flatMap(GoblinParty::doorman).filter(persona::equals).isPresent();
    }

    /** A porta que este porteiro guarda. */
    public static Optional<BlockPos> door(UUID persona) {
        if (!isDoorman(persona)) return Optional.empty();
        return service().flatMap(PrankService::party).map(p -> DOORS.get(p.id())).map(HouseDoor::door);
    }

    /** O porteiro foi enganado (convite falso): volta a pé para a vila e os outros discutem quem assume. */
    public static boolean doormanLeaves(UUID persona) {
        if (service == null) return false;
        long now = LweServer.get().map(s -> s.server().overworld().getGameTime()).orElse(0L);
        return service.doormanLeaves(persona, now);
    }

    /** O porteiro deixa o dono entrar ("AGORA VOCÊ SER CONVIDADO!"): sai da frente por 30 s. */
    public static boolean letIn(ServerPlayer player) {
        if (service == null) return false;
        return service.letIn(player.getUUID(), player.level().getGameTime(), 600);
    }

    /** O chat do Diálogo registra aqui quem abre a conversa do porteiro. */
    public static void onPlayerAtDoor(BiConsumer<ServerPlayer, UUID> listener) {
        AT_DOOR.add(listener);
    }

    // ------------------------------------------------------------------ pistas

    static void clue(ServerPlayer p, BlockPos at, HomeClues.Kind kind) {
        if (service == null || p.isSpectator()) return;
        long now = p.level().getGameTime();
        String key = p.getUUID() + "|" + kind + "|" + at.asLong();
        Long last = RECENT.get(key);
        if (last != null && now - last < 600) return;
        RECENT.put(key, now);
        if (RECENT.size() > 4096) RECENT.clear();
        service.clue(p.getUUID(), DimensionKeys.location(p.level(), net.minecraft.world.phys.Vec3.atBottomCenterOf(at)), kind, now);
    }

    static void onRightClickBlock(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getLevel().isClientSide()) return;
        BlockPos pos = e.getPos();
        BlockState st = e.getLevel().getBlockState(pos);
        HomeClues.Kind kind = kindOf(st);
        // Baú de outros mods: qualquer bloco com inventário que não seja estação. Só a posição: o conteúdo nunca é lido.
        if (kind == null && e.getLevel().getBlockEntity(pos) instanceof Container) kind = HomeClues.Kind.CHEST;
        if (kind != null) clue(p, pos, kind);
    }

    static HomeClues.Kind kindOf(BlockState st) {
        var b = st.getBlock();
        if (b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock) return HomeClues.Kind.DOOR;
        if (b instanceof ChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock) return HomeClues.Kind.CHEST;
        if (b instanceof CraftingTableBlock || b instanceof AbstractFurnaceBlock || b instanceof AnvilBlock || b instanceof EnchantingTableBlock
                || b instanceof BrewingStandBlock || b instanceof LoomBlock || b instanceof CartographyTableBlock
                || b instanceof GrindstoneBlock || b instanceof StonecutterBlock) return HomeClues.Kind.STATION;
        return null;
    }

    static void onWakeUp(PlayerWakeUpEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) p.getSleepingPos().ifPresentOrElse(b -> clue(p, b, HomeClues.Kind.BED),
                () -> clue(p, p.blockPosition(), HomeClues.Kind.BED));
    }

    static void onSetSpawn(PlayerSetSpawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getNewSpawn() != null && !e.isForced()
                && p.level().getBlockState(e.getNewSpawn()).getBlock() instanceof net.minecraft.world.level.block.BedBlock)
            clue(p, e.getNewSpawn(), HomeClues.Kind.BED);
    }

    /** A cada minuto: quem ficou parado no mesmo canto ganha uma pista "tempo parado" ali. */
    private static void lingerClues(MinecraftServer server, long now) {
        if (now % 1200 >= 20) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSpectator() || p.isPassenger()) continue;
            var before = LAST_POS.put(p.getUUID(), p.position());
            if (before != null && before.distanceToSqr(p.position()) < 16) clue(p, p.blockPosition(), HomeClues.Kind.LINGER);
        }
    }

    /** Jogador bateu num Goblin da festa: a festa acaba e eles fogem rindo. */
    static void onDamaged(LivingDamageEvent.Post e) {
        if (service == null || !(e.getEntity() instanceof CivilianBody b) || b.level().isClientSide) return;
        if (!(e.getSource().getEntity() instanceof net.minecraft.world.entity.player.Player)) return;
        UUID id = b.personaId().orElse(null);
        if (id == null || !service.involved(id)) return;
        GoblinParty p = service.party().orElse(null);
        if (p == null || p.phase() == GoblinParty.Phase.LEAVING) return;
        service.interrupt("um jogador bateu num Goblin", b.level().getGameTime());
        PartyBody.fleeing(p.id());
        say((ServerLevel) b.level(), b, GoblinLines.When.RUN, true);
    }

    // ------------------------------------------------------------------ falas

    /** Uma fala no chat de quem está a até 24 blocos (no máximo uma a cada 12 s por festa, salvo {@code force}). */
    static void say(ServerLevel level, CivilianBody body, GoblinLines.When when, boolean force) {
        long now = level.getGameTime();
        if (!force && now - lastLine < 240) return;
        Persona p = body.persona().orElse(null);
        if (p == null) return;
        lastLine = now;
        String text = GoblinLines.pick(when, GoblinTemper.of(p.id(), p.personality()), p.id(), now / 20);
        Component c = Component.literal("[" + p.name() + "] ").withStyle(ChatFormatting.DARK_GREEN)
                .append(Component.literal(text).withStyle(ChatFormatting.WHITE));
        for (ServerPlayer pl : level.players())
            if (!pl.isSpectator() && pl.distanceToSqr(body) < 24 * 24) pl.sendSystemMessage(c);
    }

    // ------------------------------------------------------------------ ajudas

    static Optional<HouseDoor> doorOf(GoblinParty p) {
        return Optional.ofNullable(DOORS.get(p.id()));
    }

    static ServerLevel levelOf(MinecraftServer server, Location l) {
        for (ServerLevel lv : server.getAllLevels()) if (DimensionKeys.dimension(lv).equals(l.dimension())) return lv;
        return null;
    }

    static String playerName(MinecraftServer server, UUID id) {
        ServerPlayer sp = server.getPlayerList().getPlayer(id);
        if (sp != null) return sp.getGameProfile().getName();
        return service().flatMap(s -> s.book().target()).filter(t -> t.player().equals(id)).map(t -> t.name()).orElse(id.toString());
    }
}
