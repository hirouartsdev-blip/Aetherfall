package dev.aetherfall.lwe.core;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.Inventory;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Opinion;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.AttitudeContext;
import dev.aetherfall.lwe.sim.persona.AttitudeDecider;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code /lwe}: diagnóstico e ferramentas de administração (nível de permissão 2).
 */
public final class LweCommands {
    private static final SimpleCommandExceptionType NOT_RUNNING =
            new SimpleCommandExceptionType(Component.literal("A simulação não está ativa (veja /lwe diag)"));
    private static final SimpleCommandExceptionType NO_PERSONA =
            new SimpleCommandExceptionType(Component.literal("Nenhum NPC do Living World a até 8 blocos"));
    private static final SimpleCommandExceptionType NO_SETTLEMENT =
            new SimpleCommandExceptionType(Component.literal("Você não está dentro de nenhum assentamento"));

    private LweCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2))
                .then(Commands.literal("testplayer").requires(s -> s.hasPermission(4) && LweConfig.DEBUG_TEST_PLAYERS.get())
                        .then(Commands.literal("add").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .executes(c -> {
                                    String n = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name");
                                    TestPlayers.add(c.getSource().getServer(), c.getSource().getLevel(), n, c.getSource().getPosition());
                                    c.getSource().sendSuccess(() -> Component.literal("Jogador de teste " + n + " entrou"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("remove").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .executes(c -> {
                                    String n = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name");
                                    boolean ok = TestPlayers.remove(c.getSource().getServer(), n).isPresent();
                                    c.getSource().sendSuccess(() -> Component.literal(ok ? n + " saiu" : "Não há " + n), true);
                                    return ok ? 1 : 0;
                                }))))
                .then(Commands.literal("diag").executes(LweCommands::diag)
                        .then(Commands.literal("reset").executes(LweCommands::diagReset))
                        .then(Commands.literal("idle").executes(LweCommands::diagIdle)
                                .then(Commands.literal("reset").executes(c -> {
                                    dev.aetherfall.lwe.life.IdleWatch.reset();
                                    c.getSource().sendSuccess(() -> Component.literal("Contagem de ociosos zerada"), true);
                                    return 1;
                                }))))
                .then(Commands.literal("defs").executes(LweCommands::defs))
                .then(Commands.literal("spawn")
                        .then(Commands.argument("species", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                        LweServer.definitions().allSpecies().stream().map(s -> DimensionKeys.rl(s.id())), b))
                                .executes(c -> spawn(c, null))
                                .then(Commands.argument("faction", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                LweServer.definitions().allFactions().stream().map(f -> DimensionKeys.rl(f.id())), b))
                                        .executes(c -> spawn(c, ResourceLocationArgument.getId(c, "faction"))))))
                .then(Commands.literal("info").executes(LweCommands::info))
                .then(Commands.literal("debug")
                        .then(Commands.literal("witness")
                                .then(Commands.argument("deed", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                java.util.Arrays.stream(Deed.values()).map(x -> x.name().toLowerCase(Locale.ROOT)), b))
                                        .then(Commands.argument("radius", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 256))
                                                .executes(LweCommands::debugWitness)))))
                .then(Commands.literal("war")
                        .then(Commands.literal("list").executes(LweCommands::warList))
                        .then(Commands.literal("council").executes(LweCommands::warCouncil))
                        .then(Commands.literal("raid")
                                .then(Commands.argument("target", StringArgumentType.greedyString())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                LweServer.get().flatMap(LweServer::sim).map(w -> w.communities().settlements().stream()
                                                        .map(Settlement::name).toList()).orElse(java.util.List.of()), b))
                                        .executes(LweCommands::warRaid))))
                .then(Commands.literal("mine")
                        .then(Commands.literal("list").executes(LweCommands::mineList))
                        .then(Commands.literal("send").executes(LweCommands::mineSend)))
                .then(Commands.literal("found")
                        .then(Commands.literal("here").executes(c -> foundHere(c, null))
                                .then(Commands.argument("faction", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                LweServer.foundingDefinitions().stream().map(fd -> DimensionKeys.rl(fd.faction())), b))
                                        .executes(c -> foundHere(c, ResourceLocationArgument.getId(c, "faction")))))
                        .then(Commands.literal("near").then(Commands.argument("faction", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                        LweServer.foundingDefinitions().stream().map(fd -> DimensionKeys.rl(fd.faction())), b))
                                .executes(c -> foundNear(c, ResourceLocationArgument.getId(c, "faction")))))
                        .then(Commands.literal("now").executes(LweCommands::foundNow)))
                .then(Commands.literal("settlement")
                        .then(Commands.literal("create")
                                .then(Commands.argument("name", StringArgumentType.string())
                                        .then(Commands.argument("faction", ResourceLocationArgument.id())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                        LweServer.definitions().allFactions().stream().map(f -> DimensionKeys.rl(f.id())), b))
                                                .executes(LweCommands::createSettlement))))
                        .then(Commands.literal("info").executes(LweCommands::settlementInfo))
                        .then(Commands.literal("tier")
                                .then(Commands.argument("tier", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(
                                                dev.aetherfall.lwe.sim.settlement.SettlementTier.values()).map(t -> t.name().toLowerCase(Locale.ROOT)), b))
                                        .executes(LweCommands::settlementTier)))
                        .then(Commands.literal("arrive").executes(LweCommands::settlementArrive))
                        .then(Commands.literal("trader").executes(LweCommands::settlementTrader))
                        .then(Commands.literal("populate")
                                .then(Commands.argument("species", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                LweServer.definitions().allSpecies().stream().map(x -> DimensionKeys.rl(x.id())), b))
                                        .then(Commands.argument("profession", ResourceLocationArgument.id())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                        LweServer.definitions().allProfessions().stream().map(x -> DimensionKeys.rl(x.id())), b))
                                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                                        .executes(LweCommands::settlementPopulate)))))
                        .then(Commands.literal("station")
                                .then(Commands.argument("block", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.BLOCK.keySet(), b))
                                        .executes(LweCommands::settlementStation)))
                        .then(Commands.literal("stock")
                                .then(Commands.argument("item", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), b))
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(-100_000, 100_000))
                                                .executes(LweCommands::settlementStock)))))
                .then(Commands.literal("wall")
                        .then(Commands.literal("start").executes(LweCommands::wallStart))
                        .then(Commands.literal("finish").executes(LweCommands::wallFinish))
                        .then(Commands.literal("clear").executes(LweCommands::wallClear))
                        .then(Commands.literal("preview")
                                .then(Commands.argument("style", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(
                                                dev.aetherfall.lwe.build.wall.WallDesign.Style.values()).map(v -> v.name().toLowerCase(java.util.Locale.ROOT)), b))
                                        .executes(LweCommands::wallPreview)
                                        .then(Commands.literal("village").executes(LweCommands::wallPreviewVillage)))))
                .then(Commands.literal("building")
                        .then(Commands.literal("list").executes(LweCommands::buildingList))
                        .then(Commands.literal("plan")
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                LweServer.get().flatMap(LweServer::sim).map(sm -> sm.blueprints().plans().stream()
                                                        .map(p -> DimensionKeys.rl(p.id()))).orElse(java.util.stream.Stream.empty()), b))
                                        .executes(LweCommands::buildingPlan)))
                        .then(Commands.literal("complete").executes(LweCommands::buildingComplete))
                        .then(Commands.literal("watch").executes(LweCommands::buildingWatch))
                        .then(Commands.literal("info")
                                .then(Commands.argument("id", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                LweServer.get().flatMap(LweServer::sim).map(sm -> sm.blueprints().plans().stream()
                                                        .map(p -> DimensionKeys.rl(p.id()))).orElse(java.util.stream.Stream.empty()), b))
                                        .executes(LweCommands::buildingInfo))))
                .then(Commands.literal("profession")
                        .then(Commands.argument("profession", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                        LweServer.definitions().allProfessions().stream().map(x -> DimensionKeys.rl(x.id())), b))
                                .executes(LweCommands::setProfession))));
    }

    private static WorldSim sim() throws CommandSyntaxException {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow(NOT_RUNNING::create);
    }

    private static long now(CommandContext<CommandSourceStack> c) {
        return c.getSource().getServer().overworld().getGameTime();
    }

    private static int diag(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        Optional<LweServer> server = LweServer.get();
        if (server.isEmpty()) {
            src.sendSystemMessage(Component.literal("Living World: servidor não iniciado"));
            return 0;
        }
        LweServer s = server.get();
        s.saved().loadError().ifPresent(err -> src.sendSystemMessage(Component.literal("§cSave ilegível, simulação desligada: " + err)));
        src.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                "§6Living World§r — simulação %s, orçamento %d µs/tick, último %.3f ms, pior %.3f ms, %d ticks",
                LweConfig.SIMULATION_ENABLED.get() ? "§aligada§r" : "§cdesligada§r", LweConfig.TICK_BUDGET_MICROS.get(),
                s.lastTickNanos() / 1e6, s.maxTickNanos() / 1e6, s.ticks())));
        s.sim().ifPresent(sim -> {
            src.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                    "Personas: %d vivas / %d registradas (limite %d) · assentamentos %d · grupos %d · boatos %d · mensageiros %d",
                    sim.personas().aliveCount(), sim.personas().size(), sim.personas().limit(),
                    sim.communities().settlements().size(), sim.communities().groups().size(),
                    sim.rumors().rumorCount(), sim.rumors().couriers().size())));
            src.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                    "Reputação em cache: %d entradas, %d acertos, %d cálculos · eventos entregues %d, falhas %d",
                    sim.reputation().cacheSize(), sim.reputation().cacheHits(), sim.reputation().cacheMisses(),
                    sim.bus().delivered(), sim.bus().failures())));
        });
        s.embodiment().ifPresent(e -> src.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                "Corpos: %d ativos · criados %d · removidos %d · descarregados com o chunk %d · ignorados (chunk não carregado) %d",
                e.bodyCount(), e.spawned(), e.despawned(), e.unloaded(), e.skippedUnloadedChunk()))));
        src.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "Último save: %.2f ms para codificar, %d bytes",
                s.saved().lastSaveNanos() / 1e6, s.saved().lastSaveBytes())));
        List<BudgetScheduler.JobStats> stats = s.scheduler().stats().stream()
                .sorted(Comparator.comparingLong(BudgetScheduler.JobStats::totalNanos).reversed()).toList();
        for (BudgetScheduler.JobStats j : stats) {
            src.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                    "  %s: %d chamadas, média %.1f µs, pior %.1f µs, total %.1f ms, adiado %d×, erros %d%s",
                    j.name(), j.calls(), j.avgMicros(), j.maxNanos() / 1e3, j.totalNanos() / 1e6, j.deferrals(), j.failures(),
                    j.lastError() == null ? "" : " (" + j.lastError() + ")")));
        }
        return 1;
    }

    /** Moradores parados sem motivo ou na água (item 1.6). */
    private static int diagIdle(CommandContext<CommandSourceStack> c) {
        for (String line : dev.aetherfall.lwe.life.IdleWatch.report()) c.getSource().sendSystemMessage(Component.literal(line));
        return 1;
    }

    private static int diagReset(CommandContext<CommandSourceStack> c) {
        LweServer.get().ifPresent(LweServer::resetTickStats);
        c.getSource().sendSuccess(() -> Component.literal("Estatísticas zeradas"), true);
        return 1;
    }

    private static int defs(CommandContext<CommandSourceStack> c) {
        Definitions d = LweServer.definitions();
        CommandSourceStack src = c.getSource();
        src.sendSystemMessage(Component.literal("§6Espécies:§r " + d.allSpecies().stream()
                .map(s -> s.id() + (s.sentient() ? "" : " (instintiva)")).toList()));
        src.sendSystemMessage(Component.literal("§6Facções:§r " + d.allFactions().stream()
                .map(f -> f.id() + f.civilization().map(x -> " → " + x).orElse("")).toList()));
        src.sendSystemMessage(Component.literal("§6Civilizações:§r " + d.allCivilizations().stream().map(x -> x.id().toString()).toList()));
        for (String p : d.problems()) src.sendSystemMessage(Component.literal("§eProblema:§r " + p));
        return d.allSpecies().size();
    }

    private static int spawn(CommandContext<CommandSourceStack> c, ResourceLocation faction) throws CommandSyntaxException {
        WorldSim sim = sim();
        Key species = DimensionKeys.key(ResourceLocationArgument.getId(c, "species"));
        Optional<Key> f = Optional.ofNullable(faction).map(DimensionKeys::key);
        String name = species.path().substring(0, 1).toUpperCase(Locale.ROOT) + species.path().substring(1) + " " + (sim.personas().size() + 1);
        Optional<Persona> p;
        try {
            p = sim.createPersona(name, species, f, DimensionKeys.location(c.getSource().getLevel(), c.getSource().getPosition()), now(c));
        } catch (IllegalArgumentException e) {
            throw new SimpleCommandExceptionType(Component.literal(e.getMessage())).create();
        }
        if (p.isEmpty()) throw new SimpleCommandExceptionType(Component.literal("Limite de Personas atingido")).create();
        LweServer.get().ifPresent(LweServer::markDirty);
        c.getSource().sendSuccess(() -> Component.literal("Criado: " + p.get()), true);
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        CommandSourceStack src = c.getSource();
        PersonaBody body = src.getLevel().getEntitiesOfClass(PersonaBody.class, src.getEntityOrException().getBoundingBox().inflate(8))
                .stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(src.getPosition()))).orElseThrow(NO_PERSONA::create);
        Persona p = body.personaId().flatMap(sim.personas()::get).orElseThrow(NO_PERSONA::create);
        long now = now(c);
        src.sendSystemMessage(Component.literal("§6" + p.name() + "§r · " + p.species() + " · "
                + p.faction().map(Key::toString).orElse("sem facção") + " · lar " + p.home().map(UUID::toString).orElse("nenhum")));
        src.sendSystemMessage(Component.literal("Personalidade: " + p.personality()));
        src.sendSystemMessage(Component.literal("Lembranças: " + p.mind().memory().size() + "/" + p.mind().memory().capacity()
                + " · boatos conhecidos: " + sim.rumors().knownBy(p.id()).size()));
        if (src.getEntity() instanceof ServerPlayer player) {
            Opinion o = p.mind().opinionOf(Subject.player(player.getUUID()), p.personality(), now);
            src.sendSystemMessage(Component.literal("Opinião sobre você: " + o));
            src.sendSystemMessage(Component.literal("Postura agora: "
                    + AttitudeDecider.decide(p.personality(), o, AttitudeContext.CALM).attitude()));
        }
        return 1;
    }

    /**
     * Teste: as Personas no raio presenciam a quem executou o comando fazendo algo à comunidade
     * mais próxima. Do console, o autor é um jogador fictício "console".
     */
    private static int debugWitness(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Deed deed;
        try {
            deed = Deed.valueOf(StringArgumentType.getString(c, "deed").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new SimpleCommandExceptionType(Component.literal("Ato desconhecido")).create();
        }
        int radius = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "radius");
        var where = DimensionKeys.location(c.getSource().getLevel(), c.getSource().getPosition());
        List<Persona> witnesses = sim.personas().near(where, radius);
        if (witnesses.isEmpty()) throw NO_PERSONA.create();
        Subject actor = c.getSource().getEntity() != null ? Subject.player(c.getSource().getEntity().getUUID())
                : Subject.player(UUID.nameUUIDFromBytes("console".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        Optional<Settlement> near = sim.communities().settlements().stream()
                .filter(s -> s.center().horizontalDistance(where) <= s.radius())
                .min(Comparator.comparingDouble(s -> s.center().horizontalDistance(where)));
        Subject victim = near.map(s -> Subject.settlement(s.id())).orElse(witnesses.get(0).asSubject());
        long now = now(c);
        sim.witness(new Rumor(UUID.randomUUID(), deed, actor, victim, near.flatMap(Settlement::faction), near.map(Settlement::id),
                now, Optional.of(where), 1f), witnesses, now);
        LweServer.get().ifPresent(LweServer::markDirty);
        c.getSource().sendSuccess(() -> Component.literal(witnesses.size() + " testemunhas de " + deed), true);
        return witnesses.size();
    }

    /** Assentamento cujo raio contém a posição de quem rodou o comando (o mais próximo). */
    private static Settlement settlementHere(CommandContext<CommandSourceStack> c, WorldSim sim) throws CommandSyntaxException {
        var where = DimensionKeys.location(c.getSource().getLevel(), c.getSource().getPosition());
        return sim.communities().settlements().stream()
                .filter(s -> s.center().horizontalDistance(where) <= s.radius())
                .min(Comparator.comparingDouble(s -> s.center().horizontalDistance(where)))
                .orElseThrow(NO_SETTLEMENT::create);
    }

    // ------------------------------------------------------------------ guerra

    private static int warList(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        var bands = sim.war().book().bands();
        c.getSource().sendSystemMessage(Component.literal("§6Tropas em campo: " + bands.size()));
        for (var b : bands) {
            String home = sim.communities().settlement(b.home()).map(Settlement::name).orElse("?");
            String target = sim.communities().settlement(b.target()).map(Settlement::name).orElse("?");
            long bodies = b.members().stream().filter(sim::isEmbodied).count();
            c.getSource().sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                    "%s → %s · %s · %d membros (%d com corpo) · em %.0f %.0f %.0f · saque %s",
                    home, target, b.phase(), b.members().size(), bodies,
                    b.position().x(), b.position().y(), b.position().z(), b.loot())));
        }
        return bands.size();
    }

    /** O assentamento onde você está pensa em atacar agora (ignora o "uma vez por dia"). */
    private static int warCouncil(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var band = sim.war().council(s, now(c));
        c.getSource().sendSystemMessage(Component.literal(band.isPresent()
                ? "§c⚔§r " + s.name() + " decidiu atacar " + sim.communities().settlement(band.get().target()).map(Settlement::name).orElse("?")
                : s.name() + " não vai atacar agora (sem alvo hostil por perto, pouca vantagem, pouca comida, poucos lutadores ou já tem tropa fora)"));
        return band.isPresent() ? 1 : 0;
    }

    /** Manda os lutadores do assentamento onde você está atacar o assentamento pelo nome. */
    private static int warRaid(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement home = settlementHere(c, sim);
        String name = StringArgumentType.getString(c, "target");
        Settlement target = sim.communities().settlements().stream().filter(x -> x.name().equalsIgnoreCase(name)).findFirst()
                .orElseThrow(NO_SETTLEMENT::create);
        var band = sim.war().launch(home, target, now(c));
        c.getSource().sendSystemMessage(Component.literal(band.isPresent()
                ? "§c⚔§r " + band.get().members().size() + " lutadores de " + home.name() + " partiram para " + target.name()
                : home.name() + " não tem lutadores livres (ou já tem uma tropa fora)"));
        return band.isPresent() ? 1 : 0;
    }

    private static int mineList(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        var all = sim.mining().book().all();
        c.getSource().sendSystemMessage(Component.literal("§6Grupos minerando: " + all.size()));
        for (var e : all) {
            String home = sim.communities().settlement(e.home()).map(Settlement::name).orElse("?");
            long bodies = e.members().stream().filter(sim::isEmbodied).count();
            c.getSource().sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                    "%s · %s · %d trabalhadores + %d escolta (%d com corpo) · mina em %.0f %.0f %.0f · %.1f h cavadas · carga %s",
                    home, e.phase(), e.workers().size(), e.escorts().size(), bodies,
                    e.site().x(), e.site().y(), e.site().z(), e.worked(), e.haul())));
            var emb = LweServer.get().flatMap(LweServer::embodiment);
            long now = c.getSource().getLevel().getGameTime();
            for (var id : e.members()) {
                var body = emb.flatMap(m -> m.body(id)).orElse(null);
                if (!(body instanceof dev.aetherfall.lwe.entity.CivilianBody cb)) continue;
                var dest = sim.mining().objective(e).orElse(e.site());
                c.getSource().sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                        "  corpo em %.0f %.0f %.0f · falta %.0f · %s · alvo %s · atividade %s · navegação %s · andar até %s",
                        cb.getX(), cb.getY(), cb.getZ(), Math.sqrt(Math.pow(dest.x() - cb.getX(), 2) + Math.pow(dest.z() - cb.getZ(), 2)),
                        cb.tripDebug(now), cb.getTarget() == null ? "-" : cb.getTarget().getType().toShortString(),
                        cb.getBrain().getActiveNonCoreActivity().map(Object::toString).orElse("-"),
                        cb.getNavigation().isDone() ? "parada" : "andando",
                        cb.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET)
                                .map(w -> w.getTarget().currentPosition().toString()).orElse("-"))));
            }
        }
        return all.size();
    }

    /** O assentamento onde você está manda um grupo minerar agora (ignora o "uma vez por dia" e a falta). */
    private static int mineSend(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var site = sim.mining().bestSite(s);
        var e = site.flatMap(m -> sim.mining().send(s, m, now(c)));
        c.getSource().sendSystemMessage(Component.literal(e.isPresent()
                ? String.format(Locale.ROOT, "⛏ %d de %s foram minerar em %.0f %.0f %.0f", e.get().members().size(), s.name(),
                        e.get().site().x(), e.get().site().y(), e.get().site().z())
                : s.name() + " não tem 2 trabalhadores livres (coletores ou carregadores), ou já tem um grupo fora"));
        return e.isPresent() ? 1 : 0;
    }

    /** Muda o nível do assentamento onde você está (teste e ajuste de administrador). */
    private static int settlementTier(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var t = dev.aetherfall.lwe.sim.settlement.SettlementTier.valueOf(StringArgumentType.getString(c, "tier").toUpperCase(Locale.ROOT));
        s.setTier(t);
        sim.villages().keepGuards(s);
        c.getSource().sendSystemMessage(Component.literal(s.name() + " agora é " + t.label() + " (raio " + s.radius() + ")"));
        LweServer.get().ifPresent(LweServer::markDirty);
        return 1;
    }

    /** Chama um morador novo agora, se houver cama sobrando e comida. */
    private static int settlementArrive(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var p = sim.villages().arrive(s, now(c), new java.util.SplittableRandom(now(c)));
        c.getSource().sendSystemMessage(Component.literal(p.isPresent() ? p.get().name() + " chegou em " + s.name()
                : "Ninguém chega: " + String.join(", ", sim.villages().arrivalBlockers(s))));
        return p.isPresent() ? 1 : 0;
    }

    /** Faz o comerciante passar agora (teste e administração): só vem se houver vila de comerciante perto e em paz. */
    private static int settlementTrader(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var v = sim.traderVisit(s, now(c));
        if (v.isEmpty()) throw new SimpleCommandExceptionType(Component.literal("Nenhum comerciante veio: a vila precisa ser Aldeia ou mais, "
                + "com uma vila de comerciante perto e sem guerra")).create();
        String from = sim.communities().settlement(v.get().from()).map(Settlement::name).orElse("?");
        c.getSource().sendSuccess(() -> Component.literal("Comerciante de " + from + ": vendeu " + v.get().bought() + ", levou " + v.get().paid()), true);
        LweServer.get().ifPresent(LweServer::markDirty);
        return 1;
    }

    private static int settlementInfo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        CommandSourceStack src = c.getSource();
        java.util.Map<String, Integer> jobs = new java.util.TreeMap<>();
        for (UUID id : s.residentList()) {
            sim.personas().get(id).filter(Persona::alive)
                    .ifPresent(p -> jobs.merge(p.profession().map(Key::path).orElse("sem profissão"), 1, Integer::sum));
        }
        src.sendSystemMessage(Component.literal("§6" + s.name() + "§r · " + s.faction().map(Key::toString).orElse("sem facção")
                + " · raio " + s.radius() + " · " + s.residents().size() + " moradores " + jobs
                + (s.abandoned() ? " · §cruína há " + (now(c) - s.emptySince()) / 24000 + " dias§r (um grupo novo pode ocupar)" : "")));
        Inventory stock = s.stockpile();
        src.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "Estoque: %d/%d pilhas · %s",
                stock.usedSlots(), stock.slots(), stock.isEmpty() ? "vazio" : stock.asMap())));
        var farm = s.farm();
        String herds = farm.herds().stream().filter(h -> h.total() > 0 || h.capacity() > 0)
                .map(h -> h.animal().path() + " " + h.adults() + "+" + h.youngCount() + "/" + h.capacity())
                .collect(java.util.stream.Collectors.joining(", "));
        String fields = farm.fields().stream().filter(f -> f.plots() > 0)
                .map(f -> f.crop().path() + " " + f.plots() + (f.planted() ? " (plantado)" : ""))
                .collect(java.util.stream.Collectors.joining(", "));
        src.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "Comida: reserva de %.1f dias · lavoura: %s · cercados: %s · estações: %s",
                sim.reserveDays(s), fields.isEmpty() ? "nenhuma" : fields, herds.isEmpty() ? "nenhum" : herds,
                farm.stations().stream().map(Key::path).toList())));
        var sv = s.survey();
        src.sendSystemMessage(Component.literal(sv.done()
                ? "Região (" + sv.chunks() + " chunks): recursos " + new java.util.TreeMap<>(sv.resources()) + (sv.far().isEmpty() ? "" : " · fora do assentamento " + new java.util.TreeMap<>(sv.far())) + " · animais " + new java.util.TreeMap<>(sv.animals()) + " · lugares para minerar " + sv.mines().size()
                : "Região: ainda sem levantamento (feito quando alguém estiver por perto)"));
        long day = Math.floorDiv(now(c), dev.aetherfall.lwe.sim.time.SimTime.TICKS_PER_DAY);
        String quotas = sim.gatherables().stream().filter(g -> g.dailyQuota(sv) != Integer.MAX_VALUE && g.dailyQuota(sv) > 0)
                .map(g -> g.item().path() + " " + farm.takenOn(day, g.id()) + "/" + g.dailyQuota(sv))
                .collect(java.util.stream.Collectors.joining(", "));
        if (!quotas.isEmpty()) src.sendSystemMessage(Component.literal("Tirado da região hoje (limite pela reposição): " + quotas));
        if (!farm.fellDebt().isEmpty() || !farm.saplings().isEmpty()) {
            String st = LweServer.get().flatMap(LweServer::woodCutter).map(w -> w.status(s)).orElse("");
            src.sendSystemMessage(Component.literal("Árvores: a derrubar no mundo " + new java.util.TreeMap<>(farm.fellDebt())
                    + " · mudas crescendo " + farm.saplings().size() + (st.isEmpty() ? "" : " · " + st)));
        }
        src.sendSystemMessage(Component.literal("Madeira das construções: " + sim.regionalWood(s).map(Key::toString).orElse("carvalho (a das plantas)")));
        var tier = s.tier();
        var nextCheck = sim.villages().check(s, tier.next());
        src.sendSystemMessage(Component.literal("Nível: §6" + tier.label() + "§r (até " + tier.maxResidents() + " moradores, "
                + tier.guards() + " guardas)" + (tier.next() == tier ? "" : nextCheck.ok() ? " · pronta para virar " + tier.next().label()
                : " · para virar " + tier.next().label() + " falta: " + String.join(", ", nextCheck.missing()))));
        var blockers = sim.villages().arrivalBlockers(s);
        src.sendSystemMessage(Component.literal("Moradores novos: " + sim.villages().beds(s) + " camas · "
                + (blockers.isEmpty() ? "§apode chegar gente§r (" + Math.round(sim.villages().arrivalChance(s) * 100) + "% por dia)" : "ninguém chega: " + String.join(", ", blockers))));
        var supplies = sim.villages().suppliesMissing(s);
        if (!tier.supplies().isEmpty()) src.sendSystemMessage(Component.literal("Reserva do nível " + new java.util.TreeMap<>(sim.villages().suppliesFor(s))
                + (supplies.isEmpty() ? " · §acompleta§r" : " · falta " + new java.util.TreeMap<>(supplies))));
        LweServer.get().flatMap(LweServer::lookout).ifPresent(l -> {
            var who = l.lookoutOf(s).flatMap(id -> sim.personas().get(id)).map(x -> x.name()).orElse(null);
            var seen = l.alertOf(s, now(c));
            if (who != null || seen.isPresent())
                src.sendSystemMessage(Component.literal("Vigia: " + (who == null ? "ninguém na torre" : who + " na torre")
                        + seen.map(v -> String.format(Locale.ROOT, " · §cALERTA§r: ameaça vista em %.0f %.0f %.0f", v.x, v.y, v.z)).orElse("")));
        });
        long roadDone = s.buildings().stream().filter(b -> s.roaded().contains(b.id())).count();
        src.sendSystemMessage(Component.literal("Estradas: " + s.roads().size() + " blocos de caminho · " + roadDone + " construções já ligadas"));
        {
            var visit = sim.lastTrade(s);
            var from = sim.tradeSources(s);
            String line = visit.map(v -> "último há " + Math.max(0, (now(c) - v.tick()) / 24000) + " dias, trouxe " + v.bought()
                    + " e levou " + v.paid()).orElse("nunca veio");
            String origin = from.isEmpty() ? " · nenhuma vila de comerciante perto e em paz" : " · vem de " + from.get(0).name();
            src.sendSystemMessage(Component.literal("Comerciante: " + line + origin
                    + (s.tier().ordinal() < dev.aetherfall.lwe.sim.settlement.SettlementTier.HAMLET.ordinal() ? " (só visita a partir de Aldeia)" : "")));
        }
        src.sendSystemMessage(Component.literal("Próxima obra: " + sim.nextBuildingStatus(s)));
        sim.communities().wall(s.id()).ifPresentOrElse(
                w -> LweServer.get().flatMap(LweServer::walls).ifPresent(b -> src.sendSystemMessage(Component.literal(b.status(src.getLevel(), s, w)))),
                () -> src.sendSystemMessage(Component.literal(String.format(java.util.Locale.ROOT, "Muralha: ainda não (perigo %.2f; falta %s)",
                        sim.walls().threat(s, src.getLevel().getGameTime()), sim.walls().missing(s)))));
        src.sendSystemMessage(Component.literal("Vida: " + String.join(" · ", sim.life().describe(s, src.getLevel().getGameTime()))));
        for (var b : s.buildings()) {
            src.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "Obra %s · %s · %d/%d no papel · %d no mundo · lote %d, %s, %d%s",
                    b.plan().path(), b.stage().name().toLowerCase(Locale.ROOT), b.done(), b.steps(), b.placed(), b.x(),
                    b.sited() ? String.valueOf(b.y()) : "?", b.z(), (b.wood().map(w -> " · de " + w.path()).orElse(""))
                            + (b.blocked().isEmpty() ? "" : " · §cparada: " + b.blocked() + "§r")
                            + (b.stage() == dev.aetherfall.lwe.sim.build.Building.Stage.DONE || b.remaining().isEmpty() ? ""
                                : " · falta material " + new java.util.TreeMap<>(b.remaining())))));
        }
        List<String> problems = s.ledger().reconcile(stock);
        src.sendSystemMessage(Component.literal(problems.isEmpty() ? "Livro-caixa: §aem dia§r" : "Livro-caixa: §cdivergente§r " + problems));
        for (StockReason r : StockReason.values()) {
            long t = s.ledger().total(r);
            if (t != 0) src.sendSystemMessage(Component.literal("  " + r.name().toLowerCase(Locale.ROOT) + ": " + (t > 0 ? "+" : "") + t));
        }
        return s.residents().size();
    }

    private static int settlementStock(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        ResourceLocation id = ResourceLocationArgument.getId(c, "item");
        if (!BuiltInRegistries.ITEM.containsKey(id)) throw new SimpleCommandExceptionType(Component.literal("Item desconhecido: " + id)).create();
        Key item = DimensionKeys.key(id);
        int amount = IntegerArgumentType.getInteger(c, "amount");
        long now = now(c);
        int moved = amount >= 0 ? sim.stockIn(s, item, amount, StockReason.ADMIN, now)
                : -sim.stockOut(s, item, -amount, StockReason.ADMIN, now);
        LweServer.get().ifPresent(LweServer::markDirty);
        c.getSource().sendSuccess(() -> Component.literal("Estoque de " + s.name() + ": " + (moved >= 0 ? "+" : "") + moved + " " + id
                + " (agora " + s.stockpile().count(item) + ")"), true);
        return Math.abs(moved);
    }

    /**
     * Registra uma estação de cozinha no assentamento (ex.: {@code farmersdelight:cooking_pot}).
     * Provisório: na Fase 4 as estações passam a vir das construções reais da aldeia.
     */
    private static int settlementStation(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        ResourceLocation id = ResourceLocationArgument.getId(c, "block");
        if (!BuiltInRegistries.BLOCK.containsKey(id)) throw new SimpleCommandExceptionType(Component.literal("Bloco desconhecido: " + id)).create();
        s.farm().addStation(DimensionKeys.key(id));
        LweServer.get().ifPresent(LweServer::markDirty);
        c.getSource().sendSuccess(() -> Component.literal(s.name() + " agora cozinha em: " + s.farm().stations()), true);
        return 1;
    }

    private static int buildingList(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        for (var p : sim.blueprints().plans()) {
            int items = p.materials().values().stream().mapToInt(Integer::intValue).sum();
            c.getSource().sendSystemMessage(Component.literal(String.format(Locale.ROOT, "%s%s§r · %s · %dx%dx%d · %d blocos · %d camas%s",
                    p.buildable() ? "§a" : "§c", p.id(), p.def().function().name().toLowerCase(Locale.ROOT),
                    p.sizeX(), p.sizeY(), p.sizeZ(), items, p.beds(), p.buildable() ? "" : " · faltam " + p.missing())));
        }
        return sim.blueprints().plans().size();
    }

    /** Administrador: moradores novos (da facção do assentamento) com a profissão dada. */
    private static int settlementPopulate(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        Key species = DimensionKeys.key(ResourceLocationArgument.getId(c, "species"));
        Key profession = DimensionKeys.key(ResourceLocationArgument.getId(c, "profession"));
        int count = IntegerArgumentType.getInteger(c, "count"), made = 0;
        for (int i = 0; i < count; i++) {
            String name = species.path().substring(0, 1).toUpperCase(Locale.ROOT) + species.path().substring(1) + " " + (sim.personas().size() + 1);
            Optional<Persona> p;
            try {
                p = sim.createPersona(name, species, s.faction(), s.center(), now(c));
            } catch (IllegalArgumentException e) {
                throw new SimpleCommandExceptionType(Component.literal(e.getMessage())).create();
            }
            if (p.isEmpty()) break;
            if (!sim.assignProfession(p.get(), profession))
                throw new SimpleCommandExceptionType(Component.literal(species + " não pode ser " + profession)).create();
            sim.moveIn(s, p.get());
            made++;
        }
        LweServer.get().ifPresent(LweServer::markDirty);
        int n = made;
        if (made == 0) throw new SimpleCommandExceptionType(Component.literal(
                "Limite de Personas atingido (" + sim.personas().size() + "): nenhum morador criado. Aumente maxPersonas na configuração.")).create();
        String partial = made < count ? " (parou no limite de Personas)" : "";
        c.getSource().sendSuccess(() -> Component.literal(n + " moradores (" + profession.path() + ") em " + s.name() + partial), true);
        return n;
    }

    private static int buildingPlan(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        Key id = DimensionKeys.key(ResourceLocationArgument.getId(c, "id"));
        var p = sim.blueprints().plan(id).orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Construção desconhecida: " + id)).create());
        var b = dev.aetherfall.lwe.sim.build.SettlementPlanner.force(s, p, new java.util.SplittableRandom(now(c)), now(c))
                .orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Já há uma obra em andamento ou não cabe no assentamento")).create());
        LweServer.get().ifPresent(LweServer::markDirty);
        c.getSource().sendSuccess(() -> Component.literal("Obra " + p.id() + " planejada em " + b.x() + ", " + b.z()), true);
        return 1;
    }

    /** Leva quem rodou o comando para perto da obra em andamento, olhando para ela (prévias e vídeos). */
    private static int buildingWatch(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var b = s.buildings().stream().filter(x -> x.sited() && x.toPlace() > 0).findFirst()
                .or(() -> s.buildings().stream().filter(x -> x.toPlace() > 0).findFirst())
                .orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Nenhuma obra faltando no mundo")).create());
        var pl = c.getSource().getPlayerOrException();
        double cx = b.x() + b.sizeX() / 2.0, cz = b.z() + b.sizeZ() / 2.0;
        int by = b.sited() ? b.y() : (int) pl.getY();
        double x = cx - b.sizeX() - 4, z = cz - b.sizeZ() - 4, y = by + 9;
        double dx = cx - x, dz = cz - z, dy = by + 2 - y;
        float yaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        pl.teleportTo(c.getSource().getLevel(), x, y, z, yaw, pitch);
        c.getSource().sendSuccess(() -> Component.literal("Olhando a obra " + b.plan() + " em " + b.x() + ", " + b.z()), false);
        return 1;
    }

    private static int buildingComplete(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var b = s.activeBuilding().orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Nenhuma obra em andamento")).create());
        b.adminComplete();
        LweServer.get().ifPresent(LweServer::markDirty);
        c.getSource().sendSuccess(() -> Component.literal("Obra " + b.plan() + " terminada no papel (administrador); os blocos vão aparecendo com o chunk carregado"), true);
        return 1;
    }

    private static int buildingInfo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Key id = DimensionKeys.key(ResourceLocationArgument.getId(c, "id"));
        var p = sim.blueprints().plan(id).orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Construção desconhecida: " + id)).create());
        var src = c.getSource();
        src.sendSystemMessage(Component.literal("§6" + p.id() + "§r (" + p.def().template() + ") · estações " + p.stations()
                + " · armazenamento " + p.storage() + " · quem constrói " + (p.def().builders().isEmpty() ? "todos" : p.def().builders())));
        p.materials().entrySet().stream().sorted(java.util.Map.Entry.<Key, Integer>comparingByValue().reversed()).forEach(e -> {
            String how = sim.blueprints().recipes().stream().filter(r -> r.output().equals(e.getKey())).findFirst()
                    .map(r -> " ← " + r.inputs().stream().map(i -> i.count() + "×" + i.options().get(0).path()).toList() + " (" + r.station().path() + ")")
                    .orElse(p.missing().contains(e.getKey()) ? " §c(sem caminho)§r" : " (coleta)");
            src.sendSystemMessage(Component.literal("  " + e.getValue() + " " + e.getKey() + how));
        });
        return 1;
    }

    private static int setProfession(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        CommandSourceStack src = c.getSource();
        PersonaBody body = src.getLevel().getEntitiesOfClass(PersonaBody.class, src.getEntityOrException().getBoundingBox().inflate(8))
                .stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(src.getPosition()))).orElseThrow(NO_PERSONA::create);
        Persona p = body.personaId().flatMap(sim.personas()::get).orElseThrow(NO_PERSONA::create);
        Key prof = DimensionKeys.key(ResourceLocationArgument.getId(c, "profession"));
        if (!sim.assignProfession(p, prof)) {
            throw new SimpleCommandExceptionType(Component.literal("Profissão desconhecida ou não permitida para " + p.species() + ": " + prof)).create();
        }
        LweServer.get().ifPresent(LweServer::markDirty);
        src.sendSuccess(() -> Component.literal(p.name() + " agora é " + prof), true);
        return 1;
    }

    private static int createSettlement(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        String name = StringArgumentType.getString(c, "name");
        Key faction = DimensionKeys.key(ResourceLocationArgument.getId(c, "faction"));
        if (sim.definitions().faction(faction).isEmpty()) {
            throw new SimpleCommandExceptionType(Component.literal("Facção desconhecida: " + faction)).create();
        }
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(faction),
                DimensionKeys.location(c.getSource().getLevel(), c.getSource().getPosition()), 64, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        int moved = 0;
        for (Persona p : sim.personas().near(s.center(), s.radius())) {
            if (p.faction().filter(faction::equals).isPresent() && p.home().isEmpty()) {
                sim.moveIn(s, p);
                moved++;
            }
        }
        sim.foundingKit(s, new Key("minecraft", "bread"), 10, now(c));
        LweServer.get().flatMap(LweServer::surveyor).ifPresent(sv -> sv.requestNow(s));
        LweServer.get().ifPresent(LweServer::markDirty);
        int n = moved;
        c.getSource().sendSuccess(() -> Component.literal("Assentamento " + name + " criado com " + n + " moradores"), true);
        return 1;
    }

    /** Tenta fundar um povoado exatamente aqui, com as mesmas regras do surgimento natural (menos a distância do jogador). */
    /** Monta na hora uma muralha de amostra (25×25) em volta de onde o comando roda, para ver o desenho. */
    private static int wallPreview(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "style").toUpperCase(java.util.Locale.ROOT);
        dev.aetherfall.lwe.build.wall.WallDesign.Style style;
        try { style = dev.aetherfall.lwe.build.wall.WallDesign.Style.valueOf(name); }
        catch (IllegalArgumentException e) { throw new SimpleCommandExceptionType(Component.literal("Estilo desconhecido: " + name)).create(); }
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        var plan = dev.aetherfall.lwe.build.wall.WallPreview.build(c.getSource().getLevel(), at, style, 12, net.minecraft.core.Direction.SOUTH);
        var mats = dev.aetherfall.lwe.build.wall.WallDesign.materials(plan);
        c.getSource().sendSuccess(() -> Component.literal("Muralha " + name + " em " + at.toShortString() + ": " + plan.pieces().size() + " blocos, "
                + plan.firingSpots().size() + " lugares de tiro, " + plan.stairs().size() + " escadas, " + plan.towerTops().size() + " torres, "
                + plan.gates().size() + " portão · " + mats), true);
        return 1;
    }

    /** A vila onde você está começa a muralha agora (sem esperar o sorteio nem as 5 construções). */
    private static int wallStart(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var species = sim.dominantSpecies(s).orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Ninguém mora aqui")).create());
        var old = sim.communities().wall(s.id());
        var w = sim.walls().start(s, species, old.map(o -> o.generation() + 1).orElse(1),
                old.map(dev.aetherfall.lwe.sim.settlement.WallWork::stage).orElse(s.residentList().size() >= dev.aetherfall.lwe.sim.world.WallService.PALISADE_RESIDENTS
                        ? dev.aetherfall.lwe.sim.settlement.WallWork.Stage.PALISADE : dev.aetherfall.lwe.sim.settlement.WallWork.Stage.FENCE),
                old.filter(o -> o.placed() > 0).map(o -> new java.util.ArrayList<>(o.loop())).orElse(new java.util.ArrayList<>()), now(c));
        c.getSource().sendSuccess(() -> Component.literal(s.name() + " começou a muralha: " + w.loop().size() + " colunas, " + w.total() + " blocos"), true);
        return 1;
    }

    /**
     * Teste: tira do mundo tudo que é bloco de construção até 3 colunas da linha do muro desta vila (o muro posto, de
     * qualquer versão do desenho) e apaga a muralha do papel. As casas ficam a 8 da linha e não são tocadas.
     */
    private static int wallClear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var w = sim.communities().wall(s.id()).orElseThrow(() -> new SimpleCommandExceptionType(Component.literal(s.name() + " não tem muralha")).create());
        var level = c.getSource().getLevel();
        java.util.Set<Long> cols = new java.util.HashSet<>();
        java.util.List<Long> all = new java.util.ArrayList<>(w.loop());
        all.addAll(w.oldLoop());
        // Toda a área do anel (e 8 em volta), menos as construções da vila (com 2 de folga): pega restos de desenhos antigos.
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long k : all) {
            int x = dev.aetherfall.lwe.sim.settlement.WallWork.x(k), z = dev.aetherfall.lwe.sim.settlement.WallWork.z(k);
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        for (int x = minX - 8; x <= maxX + 8; x++) for (int z = minZ - 8; z <= maxZ + 8; z++) {
            boolean house = false;
            for (var b : s.buildings()) if (b.sited() && x >= b.x() - 2 && x < b.x() + b.sizeX() + 2 && z >= b.z() - 2 && z < b.z() + b.sizeZ() + 2) { house = true; break; }
            if (!house) cols.add(net.minecraft.core.BlockPos.asLong(x, 0, z));
        }
        int removed = 0;
        var p = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (long col : cols) {
            int x = net.minecraft.core.BlockPos.getX(col), z = net.minecraft.core.BlockPos.getZ(col);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) + 4;
            for (int y = top; y > top - 30; y--) {
                var st = level.getBlockState(p.set(x, y, z));
                if (st.isAir() || !st.getFluidState().isEmpty() || dev.aetherfall.lwe.build.BuildPlacer.tree(st) || dev.aetherfall.lwe.build.BuildPlacer.natural(st)) continue;
                if (!dev.aetherfall.lwe.build.wall.WallPreview.built(st) && !st.is(net.minecraft.tags.BlockTags.LOGS)) continue; // só restos de obra
                level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                removed++;
            }
        }
        sim.communities().removeWall(s.id());
        dev.aetherfall.lwe.combat.site.DefenseSites.unregister(s.id());
        final int r = removed;
        c.getSource().sendSuccess(() -> Component.literal("Muralha de " + s.name() + " desmanchada: " + r + " blocos"), true);
        return 1;
    }

    /** Termina no papel a muralha em obra da vila onde você está (os blocos aparecem aos poucos com alguém perto). */
    private static int wallFinish(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        var w = sim.communities().wall(s.id()).orElseThrow(() -> new SimpleCommandExceptionType(Component.literal(s.name() + " não tem muralha")).create());
        w.advance(w.total(), now(c));
        LweServer.get().ifPresent(LweServer::markDirty);
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: administrador terminou a muralha de {} no papel", s.name());
        c.getSource().sendSuccess(() -> Component.literal("Muralha de " + s.name() + " pronta no papel; os blocos aparecem aos poucos"), true);
        return 1;
    }

    /** Muralha torta em volta das casas da vila onde o comando roda (amostra montada na hora). */
    private static int wallPreviewVillage(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "style").toUpperCase(java.util.Locale.ROOT);
        var style = dev.aetherfall.lwe.build.wall.WallDesign.Style.valueOf(name);
        WorldSim sim = sim();
        Settlement s = settlementHere(c, sim);
        // Portão virado para a vila amiga mais perto (por onde vai a estrada); sem nenhuma, para o sul.
        double tx = 0, tz = 1, best = Double.MAX_VALUE;
        for (Settlement o : sim.communities().settlements()) {
            if (o == s || !o.center().dimension().equals(s.center().dimension())) continue;
            double d = o.center().horizontalDistance(s.center());
            if (d < best) { best = d; tx = o.center().x() - s.center().x(); tz = o.center().z() - s.center().z(); }
        }
        var plan = dev.aetherfall.lwe.build.wall.WallPreview.buildAround(c.getSource().getLevel(), s, style, tx, tz);
        c.getSource().sendSuccess(() -> Component.literal("Muralha " + name + " em volta de " + s.name() + ": " + plan.pieces().size() + " blocos, "
                + plan.firingSpots().size() + " lugares de tiro, " + plan.stairs().size() + " escadas, " + plan.towerTops().size() + " torres, "
                + plan.gates().size() + " portão em " + plan.gates().stream().map(g -> g.center().toShortString()).toList()
                + " · espaço reservado para " + dev.aetherfall.lwe.build.wall.WallPreview.LAST_FUTURE.getOrDefault(s.id(), java.util.List.of()).size()
                + " construções futuras"), true);
        return 1;
    }

    private static int foundHere(CommandContext<CommandSourceStack> c, net.minecraft.resources.ResourceLocation faction) throws CommandSyntaxException {
        var founder = LweServer.get().flatMap(LweServer::founder).orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Simulação desligada")).create());
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        var why = dev.aetherfall.lwe.world.Founder.terrainWhyNot(c.getSource().getLevel(), at);
        if (why.isPresent()) throw new SimpleCommandExceptionType(Component.literal("Não dá para fundar aqui: " + why.get())).create();
        var defs = LweServer.foundingDefinitions().stream()
                .filter(d -> faction == null || DimensionKeys.rl(d.faction()).equals(faction)).toList();
        if (defs.isEmpty()) throw new SimpleCommandExceptionType(Component.literal("Nenhum povoado dessa facção para fundar")).create();
        var r = founder.tryAt(c.getSource().getLevel(), at, defs, now(c))
                .orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Não fundou: " + founder.lastReason())).create());
        c.getSource().sendSuccess(() -> Component.literal("Surgiu " + r.settlement().name() + " · " + dev.aetherfall.lwe.sim.settlement.Founding.describe(r.def())), true);
        return 1;
    }

    /**
     * Procura sozinho um lugar bom (terreno plano e natural, carregado) até 96 blocos em volta e funda ali um povoado da
     * facção. Diz o motivo mais comum quando nenhum serve. Não olha jogadores perto (é comando de administrador).
     */
    private static int foundNear(CommandContext<CommandSourceStack> c, net.minecraft.resources.ResourceLocation faction) throws CommandSyntaxException {
        var founder = LweServer.get().flatMap(LweServer::founder).orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Simulação desligada")).create());
        var defs = LweServer.foundingDefinitions().stream().filter(d -> DimensionKeys.rl(d.faction()).equals(faction)).toList();
        if (defs.isEmpty()) throw new SimpleCommandExceptionType(Component.literal("Nenhum povoado dessa facção para fundar")).create();
        var level = c.getSource().getLevel();
        BlockPos origin = BlockPos.containing(c.getSource().getPosition());
        java.util.Map<String, Integer> reasons = new java.util.HashMap<>();
        java.util.SplittableRandom random = new java.util.SplittableRandom(origin.asLong() ^ now(c));
        for (int i = 0; i < 48; i++) {
            double a = random.nextDouble() * Math.PI * 2, d = random.nextDouble() * 96;
            BlockPos col = BlockPos.containing(origin.getX() + Math.cos(a) * d, 0, origin.getZ() + Math.sin(a) * d);
            if (!level.hasChunk(col.getX() >> 4, col.getZ() >> 4)) { reasons.merge("área não carregada", 1, Integer::sum); continue; }
            var why = dev.aetherfall.lwe.world.Founder.terrainWhyNot(level, col);
            if (why.isPresent()) { reasons.merge(why.get().replaceAll("Block\\{|\\}", ""), 1, Integer::sum); continue; }
            var r = founder.tryAt(level, col, defs, now(c), true);
            if (r.isPresent()) {
                c.getSource().sendSuccess(() -> Component.literal("Surgiu " + r.get().settlement().name() + " em " + col.toShortString()
                        + " · " + dev.aetherfall.lwe.sim.settlement.Founding.describe(r.get().def())), true);
                return 1;
            }
            reasons.merge(founder.lastReason().replaceAll(":.*", ""), 1, Integer::sum);
        }
        String top = reasons.entrySet().stream().sorted(java.util.Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(3).map(e -> e.getKey() + " (" + e.getValue() + "×)").collect(java.util.stream.Collectors.joining(", "));
        c.getSource().sendFailure(Component.literal("Nenhum lugar serviu em 48 tentativas: " + top));
        return 0;
    }

    /** Uma rodada do surgimento natural agora, perto de um jogador qualquer. */
    private static int foundNow(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var founder = LweServer.get().flatMap(LweServer::founder).orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Simulação desligada")).create());
        var s = founder.attempt(now(c));
        if (s.isEmpty()) {
            c.getSource().sendSuccess(() -> Component.literal("Nenhum lugar bom achado nesta rodada (ou limite de assentamentos atingido)"), false);
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Surgiu " + s.get().name() + " em " + s.get().center()), true);
        return 1;
    }
}
