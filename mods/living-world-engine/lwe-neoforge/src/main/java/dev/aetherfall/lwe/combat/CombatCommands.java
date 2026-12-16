package dev.aetherfall.lwe.combat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.combat.formation.SquadManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Comandos de teste do combate tático (operador):
 * <ul>
 *   <li>{@code /lwe combat squads} — grupos lutando agora e a formação de cada um;</li>
 *   <li>{@code /lwe combat stage villagers} — 6 guardas Villager contra 6 Pillagers (2 besteiros), aqui na frente;</li>
 *   <li>{@code /lwe combat stage goblins} — bando Goblin e um Ogro contra 4 guardas Villager;</li>
 *   <li>{@code /lwe combat stage battle} — 10 espadachins com escudo e 5 atiradores de cada lado;</li>
 *   <li>{@code /lwe combat stage clear} — apaga a encenação e devolve a diplomacia.</li>
 * </ul>
 * Só para mundo de teste: a encenação põe as facções em guerra até o {@code clear}.
 */
public final class CombatCommands {
    private CombatCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2)).then(Commands.literal("combat")
                .then(Commands.literal("squads").executes(CombatCommands::squads))
                .then(Commands.literal("adventure").executes(CombatCommands::adventure))
                .then(Commands.literal("stage")
                        .then(Commands.literal("villagers").executes(c -> stage(c, false)))
                        .then(Commands.literal("goblins").executes(c -> stage(c, true)))
                        .then(Commands.literal("battle").executes(c -> stage(c, null)))
                        .then(Commands.literal("champion").executes(CombatCommands::stageChampion))
                        .then(Commands.literal("goblinrout").executes(c -> stage(c, null, false, true)))
                        .then(Commands.literal("siege").executes(c -> { siegeNext = true; return stage(c, null, false, false); }))
                        .then(Commands.literal("dungeon").executes(c -> { dungeonNext = true; return stage(c, null, false, false); }))
                        .then(Commands.literal("adventure").executes(c -> {
                            var src = c.getSource();
                            var sides = CombatStage.adventure(src.getLevel(), src.getPosition());
                            src.sendSuccess(() -> Component.literal("Vila dos Aventureiros com " + sides.get(0).bodies().size() + " guardas."), false);
                            return 1;
                        }))
                        .then(Commands.literal("clear").executes(CombatCommands::clear)))));
    }

    /** A vila mais perto de quem chamou manda aventureiros agora à masmorra mais perto dela. */
    private static int adventure(CommandContext<CommandSourceStack> c) {
        var level = c.getSource().getLevel();
        var pos = c.getSource().getPosition();
        var sim = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim).orElse(null);
        if (sim == null) return 0;
        var dim = dev.aetherfall.lwe.world.DimensionKeys.dimension(level);
        var s = sim.communities().settlements().stream().filter(x -> x.center().dimension().equals(dim))
                .min(java.util.Comparator.comparingDouble(x -> Math.pow(x.center().x() - pos.x, 2) + Math.pow(x.center().z() - pos.z, 2))).orElse(null);
        if (s == null) {
            c.getSource().sendFailure(Component.literal("Nenhuma vila por perto."));
            return 0;
        }
        boolean ok = dev.aetherfall.lwe.combat.raid.AdventureScheduler.sendNow(level, s, level.getGameTime());
        var targets = dev.aetherfall.lwe.combat.raid.DungeonFinder.near(level, s.id(), dev.aetherfall.lwe.world.DimensionKeys.blockPos(s.center()), 96);
        c.getSource().sendSuccess(() -> Component.literal(s.name() + ": " + targets.size() + " masmorra(s) perto · "
                + (ok ? "aventureiros a caminho" : "não saiu ninguém (sem masmorra, sem gente ou já foram)")), false);
        return ok ? 1 : 0;
    }

    private static int squads(CommandContext<CommandSourceStack> c) {
        var lines = SquadManager.describe(c.getSource().getLevel());
        if (lines.isEmpty()) c.getSource().sendSuccess(() -> Component.literal("Nenhum grupo em formação agora."), false);
        for (String l : lines) c.getSource().sendSuccess(() -> Component.literal(l), false);
        return lines.size();
    }

    private static boolean siegeNext, dungeonNext;

    private static int stageChampion(CommandContext<CommandSourceStack> c) {
        int n = stage(c, null, true, false);
        if (n > 0) for (var b : CombatStage.lastChampionWeapons()) c.getSource().sendSuccess(() -> Component.literal(b), false);
        return n;
    }

    private static int stage(CommandContext<CommandSourceStack> c, Boolean goblins) {
        return stage(c, goblins, false, false);
    }

    private static int stage(CommandContext<CommandSourceStack> c, Boolean goblins, boolean champion, boolean rout) {
        var src = c.getSource();
        var level = src.getLevel();
        var look = src.getRotation();
        var pos = src.getPosition();
        // A luta acontece 16 blocos à frente de quem chamou.
        double yaw = Math.toRadians(look.y);
        var center = CombatStage.ground(level, pos.x - Math.sin(yaw) * 16, pos.z + Math.cos(yaw) * 16);
        if (!level.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(center))) {
            src.sendFailure(Component.literal("O terreno ali ainda está carregando. Tente de novo em alguns segundos."));
            return 0;
        }
        List<CombatStage.Side> sides;
        try {
            boolean siege = siegeNext, dungeon = dungeonNext;
            siegeNext = dungeonNext = false;
            sides = dungeon ? CombatStage.dungeon(level, center) : siege ? CombatStage.siege(level, center) : rout ? CombatStage.goblinRout(level, center) : champion ? CombatStage.champion(level, center) : goblins == null ? CombatStage.battle(level, center) : goblins ? CombatStage.goblinRaid(level, center) : CombatStage.villagersVsPillagers(level, center);
        } catch (java.util.NoSuchElementException e) {
            // Algum lutador não coube (chão ainda carregando ou bloco no lugar): desfaz o que já tinha aparecido.
            CombatStage.clear(level.getGameTime());
            src.sendFailure(Component.literal("Não deu para pôr todos os lutadores (terreno carregando ou sem espaço). Tente de novo."));
            return 0;
        }
        int n = sides.stream().mapToInt(s -> s.bodies().size()).sum();
        src.sendSuccess(() -> Component.literal("Encenação: " + n + " lutadores em " + (int) center.x + " " + (int) center.y + " "
                + (int) center.z + ". Use /lwe combat stage clear para apagar."), true);
        return n;
    }

    private static int clear(CommandContext<CommandSourceStack> c) {
        int n = CombatStage.clear(c.getSource().getLevel().getGameTime());
        c.getSource().sendSuccess(() -> Component.literal("Encenação apagada (" + n + " lutadores)."), true);
        return n;
    }
}
