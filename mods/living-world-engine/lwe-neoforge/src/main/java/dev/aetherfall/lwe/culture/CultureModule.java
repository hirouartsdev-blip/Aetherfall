package dev.aetherfall.lwe.culture;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.music.GroupMusic;
import dev.aetherfall.lwe.music.MusicDirector;
import dev.aetherfall.lwe.sim.music.MusicMood;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Liga a cultura dos ogros e a música em grupo (itens 13.4 e 13.5) aos eventos do jogo, e os comandos:
 * <ul>
 *   <li>{@code /lwe music event <vila> <happy|sad|feast|party|street>}, {@code /lwe music stop <vila>},
 *       {@code /lwe music status} (só OP);</li>
 *   <li>{@code /lwe ogres event <jogador> <feast|hunt|cat>}, {@code /lwe ogres culture <vila>}, {@code /lwe ogres status}
 *       (só OP);</li>
 *   <li>para o jogador (botões do chat): {@code /musica doar <evento> <n>} e {@code /ogro bigodes aceitar|recusar}.</li>
 * </ul>
 * {@code <vila>} é o nome entre aspas ou {@code aqui} (a vila onde você está).
 */
public final class CultureModule {
    private CultureModule() {}

    private static final SimpleCommandExceptionType NOT_RUNNING =
            new SimpleCommandExceptionType(Component.literal("A simulação não está ativa"));
    private static final SimpleCommandExceptionType NO_VILLAGE =
            new SimpleCommandExceptionType(Component.literal("Vila não encontrada (use o nome entre aspas ou \"aqui\" dentro de uma vila)"));

    public static void register(IEventBus bus) {
        bus.addListener((LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof ServerLevel sl) {
                GroupMusic.tick(sl);
                MusicDirector.tick(sl);
                OgreLife.tick(sl);
            }
        });
        bus.addListener((ServerTickEvent.Post e) -> OgreLife.tickTalks(e.getServer()));
        bus.addListener(GroupMusic::onJoin);
        bus.addListener((LivingDropsEvent e) -> { if (!e.getEntity().level().isClientSide()) OgreLife.onDrops(e); });
        bus.addListener((LivingDeathEvent e) -> { if (!e.getEntity().level().isClientSide()) OgreLife.onDeath(e); });
        bus.addListener((ServerStoppedEvent e) -> { GroupMusic.reset(); MusicDirector.reset(); OgreLife.reset(); });
        bus.addListener((RegisterCommandsEvent e) -> commands(e.getDispatcher()));
    }

    static WorldSim sim() throws CommandSyntaxException {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow(NOT_RUNNING::create);
    }

    static Settlement village(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
        WorldSim sim = sim();
        if (name.equalsIgnoreCase("aqui") || name.equalsIgnoreCase("here")) {
            var where = DimensionKeys.location(c.getSource().getLevel(), c.getSource().getPosition());
            return sim.communities().settlements().stream()
                    .filter(s -> s.center().dimension().equals(where.dimension()) && s.center().horizontalDistance(where) <= s.radius() + 8)
                    .min(Comparator.comparingDouble(s -> s.center().horizontalDistance(where))).orElseThrow(NO_VILLAGE::create);
        }
        return sim.communities().settlements().stream().filter(s -> s.name().equalsIgnoreCase(name)).findFirst().orElseThrow(NO_VILLAGE::create);
    }

    static List<String> villageNames() {
        List<String> out = new ArrayList<>(List.of("aqui"));
        LweServer.get().flatMap(LweServer::sim).ifPresent(sim -> sim.communities().settlements().forEach(s -> out.add('"' + s.name() + '"')));
        return out;
    }

    static void commands(CommandDispatcher<CommandSourceStack> d) {
        var villageArg = Commands.argument("vila", StringArgumentType.string())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(villageNames(), b));
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2))
                .then(Commands.literal("music")
                        .then(Commands.literal("status").executes(c -> {
                            c.getSource().sendSuccess(() -> Component.literal(GroupMusic.status()), false);
                            return GroupMusic.events().size();
                        }))
                        .then(Commands.literal("stop").then(Commands.argument("vila", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(villageNames(), b))
                                .executes(c -> {
                                    Settlement s = village(c, StringArgumentType.getString(c, "vila"));
                                    int n = GroupMusic.stopSettlement(s.id());
                                    c.getSource().sendSuccess(() -> Component.literal(n == 0 ? "Nenhuma música tocando em " + s.name()
                                            : "Música parada em " + s.name() + " (instrumentos devolvidos)"), true);
                                    return n;
                                })))
                        .then(Commands.literal("event").then(villageArg.then(Commands.argument("evento", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("happy", "sad", "feast", "party", "street"), b))
                                .executes(CultureModule::musicEvent)))))
                .then(Commands.literal("ogres")
                        .then(Commands.literal("status").executes(c -> {
                            WorldSim sim = sim();
                            c.getSource().sendSuccess(() -> Component.literal(OgreLife.status(sim, c.getSource().getLevel().getGameTime())), false);
                            return 1;
                        }))
                        .then(Commands.literal("culture").then(Commands.argument("vila", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(villageNames(), b))
                                .executes(c -> {
                                    Settlement s = village(c, StringArgumentType.getString(c, "vila"));
                                    WorldSim sim = sim();
                                    c.getSource().sendSuccess(() -> Component.literal(OgreLife.culture(sim, s, c.getSource().getLevel().getGameTime())), false);
                                    return 1;
                                })))
                        .then(Commands.literal("event").then(Commands.argument("jogador", EntityArgument.player())
                                .then(Commands.argument("evento", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("feast", "hunt", "cat"), b))
                                        .executes(CultureModule::ogreEvent))))));
        // Para o jogador (sem OP): os botões do chat.
        d.register(Commands.literal("musica").then(Commands.literal("doar")
                .then(Commands.argument("evento", StringArgumentType.word()).then(Commands.argument("n", IntegerArgumentType.integer(1, 64))
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            UUID id;
                            try { id = UUID.fromString(StringArgumentType.getString(c, "evento")); }
                            catch (IllegalArgumentException e) { p.sendSystemMessage(Component.literal("Banda desconhecida.")); return 0; }
                            p.sendSystemMessage(Component.literal(GroupMusic.donate(p, id, IntegerArgumentType.getInteger(c, "n"))));
                            return 1;
                        })))));
        d.register(Commands.literal("ogro").then(Commands.literal("bigodes")
                .then(Commands.literal("aceitar").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); p.sendSystemMessage(Component.literal(OgreLife.whiskers(p, true))); return 1; }))
                .then(Commands.literal("recusar").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); p.sendSystemMessage(Component.literal(OgreLife.whiskers(p, false))); return 1; }))));
    }

    /** Começa uma música agora na vila, com os moradores que estiverem por perto (qualquer atividade menos dormir). */
    static int musicEvent(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Settlement s = village(c, StringArgumentType.getString(c, "vila"));
        MusicMood mood = MusicMood.of(StringArgumentType.getString(c, "evento"))
                .orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Evento: happy, sad, feast, party ou street")).create());
        WorldSim sim = sim();
        ServerLevel level = c.getSource().getLevel();
        long now = level.getGameTime();
        Vec3 at = dev.aetherfall.lwe.life.VillageLeisure.gatheringOf(level, s, now);
        List<CivilianBody> crowd = new ArrayList<>();
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, new AABB(at, at).inflate(s.radius() + 8, 8, s.radius() + 8),
                b -> b.isAlive() && b.getTarget() == null && !dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(b))) {
            Persona p = b.persona().orElse(null);
            if (p != null && sim.homeOf(p).map(h -> h.id().equals(s.id())).orElse(false)) crowd.add(b);
        }
        Optional<UUID> ev = GroupMusic.start(level, at, mood, crowd, 2400, "comando de admin", s.id());
        if (ev.isEmpty()) throw new SimpleCommandExceptionType(Component.literal(crowd.isEmpty()
                ? "Nenhum morador de " + s.name() + " com corpo por perto" : "Já tem música tocando perto (a menos de 64 blocos)")).create();
        c.getSource().sendSuccess(() -> Component.literal("Música " + mood.id() + " em " + s.name() + " com " + crowd.size() + " pessoas"), true);
        return 1;
    }

    /** Eventos dos ogros para um jogador: banquete e caçada na aldeia de ogros mais perto, ou a conversa do gato. */
    static int ogreEvent(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(c, "jogador");
        String ev = StringArgumentType.getString(c, "evento").toLowerCase(Locale.ROOT);
        WorldSim sim = sim();
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        var where = DimensionKeys.location(level, player.position());
        Settlement s = sim.communities().settlements().stream()
                .filter(x -> x.center().dimension().equals(where.dimension()) && !OgreLife.ogresOf(sim, x).isEmpty())
                .min(Comparator.comparingDouble(x -> x.center().horizontalDistance(where)))
                .orElseThrow(() -> new SimpleCommandExceptionType(Component.literal("Nenhuma aldeia com ogros nesta dimensão")).create());
        switch (ev) {
            case "feast" -> {
                Optional<String> why = OgreLife.tryFeast(level, sim, s, now, true);
                if (why.isPresent()) throw new SimpleCommandExceptionType(Component.literal("Sem banquete em " + s.name() + ": " + why.get())).create();
                c.getSource().sendSuccess(() -> Component.literal("Banquete dos ogros começou em " + s.name()), true);
            }
            case "hunt" -> {
                CivilianBody leader = nearestOgre(level, s, player.position(), 64);
                if (leader == null) throw new SimpleCommandExceptionType(Component.literal("Nenhum ogro de " + s.name() + " com corpo por perto")).create();
                if (!OgreLife.startHunt(leader, level, sim, s, now))
                    throw new SimpleCommandExceptionType(Component.literal("Sem caçada: precisa de 2 ogros livres, presa selvagem que pode ser caçada e limite do dia")).create();
                c.getSource().sendSuccess(() -> Component.literal("Ogros de " + s.name() + " saíram para caçar"), true);
            }
            case "cat" -> {
                // Nunca inventa: só se o gato do jogador morreu mesmo perto desta aldeia.
                if (OgreLife.untold(player.getUUID(), s.id()).filter(dev.aetherfall.lwe.sim.culture.PetIncident::isCat).isEmpty())
                    throw new SimpleCommandExceptionType(Component.literal("Nenhum acontecimento real com um gato de " + player.getGameProfile().getName()
                            + " perto de " + s.name() + ". O mod não inventa a morte do gato.")).create();
                CivilianBody ogre = nearestOgre(level, s, player.position(), 16);
                if (ogre == null) throw new SimpleCommandExceptionType(Component.literal("Chegue perto (16 blocos) de um ogro de " + s.name())).create();
                OgreLife.onTalk(player, ogre);
                c.getSource().sendSuccess(() -> Component.literal("Conversa do gato começou"), true);
            }
            default -> throw new SimpleCommandExceptionType(Component.literal("Evento: feast, hunt ou cat")).create();
        }
        return 1;
    }

    static CivilianBody nearestOgre(ServerLevel level, Settlement s, Vec3 from, double range) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return null;
        return level.getEntitiesOfClass(CivilianBody.class, new AABB(from, from).inflate(range), b -> b.isAlive() && OgreLife.isOgre(b)
                        && b.persona().flatMap(sim::homeOf).map(h -> h.id().equals(s.id())).orElse(false))
                .stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(from))).orElse(null);
    }
}
