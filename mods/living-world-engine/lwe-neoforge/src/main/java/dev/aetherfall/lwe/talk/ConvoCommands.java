package dev.aetherfall.lwe.talk;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.aetherfall.lwe.entity.PersonaBody;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.Optional;

/**
 * Comandos de administrador da conversa (OP 2):
 * <ul>
 *   <li>{@code /lwe conversa status}: quem está conversando e as últimas que acabaram (com o motivo);</li>
 *   <li>{@code /lwe conversa iniciar <assunto> <jogador> [andar]}: o NPC mais perto do jogador puxa conversa;</li>
 *   <li>{@code /lwe conversa porteiro <jogador>}: o goblin mais perto vira porteiro e fala com o jogador;</li>
 *   <li>{@code /lwe conversa encerrar <jogador>}: encerra a conversa do jogador.</li>
 * </ul>
 */
final class ConvoCommands {
    private ConvoCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").then(Commands.literal("conversa").requires(s -> s.hasPermission(2))
                .then(Commands.literal("status").executes(ConvoCommands::status))
                .then(Commands.literal("iniciar").then(Commands.argument("assunto", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (String t : Conversations.topics()) b.suggest(t);
                            return b.buildFuture();
                        })
                        .then(Commands.argument("jogador", EntityArgument.player())
                                .executes(c -> start(c, false))
                                .then(Commands.literal("andar").executes(c -> start(c, true))))))
                .then(Commands.literal("porteiro").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ConvoCommands::porter)))
                .then(Commands.literal("encerrar").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(c -> {
                            Conversations.end(EntityArgument.getPlayer(c, "jogador"));
                            c.getSource().sendSuccess(() -> Component.literal("Conversa encerrada."), true);
                            return 1;
                        })))));
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        var lines = Conversations.status();
        if (lines.isEmpty()) c.getSource().sendSuccess(() -> Component.literal("Nenhuma conversa."), false);
        for (String l : lines) c.getSource().sendSuccess(() -> Component.literal(l), false);
        return lines.size();
    }

    static Optional<PersonaBody> nearest(ServerPlayer p, double radius, boolean goblinOnly) {
        return p.serverLevel().getEntitiesOfClass(PersonaBody.class, p.getBoundingBox().inflate(radius),
                        b -> b.isAlive() && b.personaId().isPresent()
                                && (!goblinOnly || net.minecraft.world.entity.EntityType.getKey(b.getType()).getPath().contains("goblin")))
                .stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(p)));
    }

    private static int start(CommandContext<CommandSourceStack> c, boolean walk) throws CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(c, "jogador");
        String topic = StringArgumentType.getString(c, "assunto");
        PersonaBody npc = nearest(p, 24, false).orElse(null);
        if (npc == null) {
            c.getSource().sendFailure(Component.literal("Nenhum NPC perto de " + p.getGameProfile().getName() + "."));
            return 0;
        }
        boolean ok = Conversations.start(p, npc, topic, walk);
        c.getSource().sendSuccess(() -> Component.literal(ok ? "Conversa '" + topic + "' com " + npc.getName().getString()
                : "Não começou (NPC sem vontade, alguém ocupado, esperando, longe, ou cliente sem o mod)."), true);
        return ok ? 1 : 0;
    }

    private static int porter(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(c, "jogador");
        PersonaBody g = nearest(p, 32, true).orElse(null);
        if (g == null) {
            c.getSource().sendFailure(Component.literal("Nenhum goblin a 32 blocos."));
            return 0;
        }
        // Perto: fala ali mesmo, sem mexer no posto. Longe: vem a pé até o jogador (teste; na festa ele já está na porta).
        boolean ok = g.distanceTo(p) <= Conversations.TALK_RANGE ? Conversations.startInPlace(p, g, PorterScript.TOPIC)
                : Conversations.start(p, g, PorterScript.TOPIC, true);
        c.getSource().sendSuccess(() -> Component.literal(ok ? "O porteiro " + g.getName().getString() + " fala com você."
                : "Não começou (alguém ocupado, esperando, longe, ou cliente sem o mod)."), true);
        return ok ? 1 : 0;
    }
}
