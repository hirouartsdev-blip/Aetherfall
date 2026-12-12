package dev.aetherfall.lwe.core;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.id.Key;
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
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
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

    private LweCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2))
                .then(Commands.literal("diag").executes(LweCommands::diag)
                        .then(Commands.literal("reset").executes(LweCommands::diagReset)))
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
                .then(Commands.literal("settlement")
                        .then(Commands.literal("create")
                                .then(Commands.argument("name", StringArgumentType.string())
                                        .then(Commands.argument("faction", ResourceLocationArgument.id())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                                        LweServer.definitions().allFactions().stream().map(f -> DimensionKeys.rl(f.id())), b))
                                                .executes(LweCommands::createSettlement))))));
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
        LweServer.get().ifPresent(LweServer::markDirty);
        int n = moved;
        c.getSource().sendSuccess(() -> Component.literal("Assentamento " + name + " criado com " + n + " moradores"), true);
        return 1;
    }
}
