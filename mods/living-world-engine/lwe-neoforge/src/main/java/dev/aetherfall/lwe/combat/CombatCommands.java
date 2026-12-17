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
 *   <li>{@code /lwe combat stage magos} — a mesma batalha a 50 blocos, com um mago golemante (Villager) e um do
 *       Zoltraak (Pillager);</li>
 *   <li>{@code /lwe combat stage cerco} — a mesma batalha, mas os Pillagers atacam a vila: os Villagers seguram a
 *   posição e esperam; {@code ataque} — o contrário (os Villagers vão ao posto Pillager);</li>
 *   <li>{@code /lwe combat stage arsenal} — 6 contra 6 com as armas de cada patente e 2 magos de cada lado que sabem
 *   todas as magias;</li>
 *   <li>{@code /lwe combat stage clear} — apaga a encenação e devolve a diplomacia.</li>
 * </ul>
 * Só para mundo de teste: a encenação põe as facções em guerra até o {@code clear}.
 */
public final class CombatCommands {
    private CombatCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2)).then(Commands.literal("combat")
                .then(Commands.literal("squads").executes(CombatCommands::squads))
                .then(Commands.literal("dungeons").executes(CombatCommands::dungeons))
                .then(Commands.literal("probe").then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                        .executes(c -> {
                            var p = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pos");
                            String line = dev.aetherfall.lwe.combat.raid.DungeonRaid.probe(c.getSource().getLevel(), p);
                            c.getSource().sendSuccess(() -> Component.literal(line), false);
                            return 1;
                        })))
                .then(Commands.literal("adventure").executes(c -> adventure(c, null))
                        .then(Commands.literal("explore").executes(c -> adventure(c, dev.aetherfall.lwe.sim.combat.RaidRules.Mode.ADVENTURE)))
                        .then(Commands.literal("seal").executes(c -> adventure(c, dev.aetherfall.lwe.sim.combat.RaidRules.Mode.SEAL))))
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
                        .then(Commands.literal("magos").executes(CombatCommands::mages))
                        .then(Commands.literal("arsenal").executes(CombatCommands::arsenal))
                        .then(Commands.literal("cerco").executes(c -> siege(c, dev.aetherfall.lwe.sim.combat.Posture.DEFEND)))
                        .then(Commands.literal("ataque").executes(c -> siege(c, dev.aetherfall.lwe.sim.combat.Posture.ATTACK)))
                        .then(Commands.literal("clear").executes(CombatCommands::clear)))));
    }

    /** A vila mais perto de quem chamou manda aventureiros agora à masmorra mais perto dela. */
    private static int adventure(CommandContext<CommandSourceStack> c, dev.aetherfall.lwe.sim.combat.RaidRules.Mode forced) {
        var level = c.getSource().getLevel();
        var pos = c.getSource().getPosition();
        var sim = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim).orElse(null);
        if (sim == null) return 0;
        var dim = dev.aetherfall.lwe.world.DimensionKeys.dimension(level);
        var list = sim.communities().settlements().stream().filter(x -> x.center().dimension().equals(dim))
                .sorted(java.util.Comparator.comparingDouble(x -> Math.pow(x.center().x() - pos.x, 2) + Math.pow(x.center().z() - pos.z, 2))).toList();
        if (list.isEmpty()) {
            c.getSource().sendFailure(Component.literal("Nenhuma vila por perto."));
            return 0;
        }
        // A vila mais perto que tem gente para ir (uma encenação antiga no mesmo lugar pode ter ficado sem ninguém).
        var s = list.get(0);
        boolean ok = false;
        for (var x : list.stream().filter(x -> Math.pow(x.center().x() - pos.x, 2) + Math.pow(x.center().z() - pos.z, 2) < 256 * 256).toList())
            if (dev.aetherfall.lwe.combat.raid.AdventureScheduler.sendNow(level, x, level.getGameTime(), forced)) {
                s = x;
                ok = true;
                break;
            }
        var home = s;
        var targets = dev.aetherfall.lwe.combat.raid.DungeonFinder.near(level, home.id(), dev.aetherfall.lwe.world.DimensionKeys.blockPos(home.center()), 96);
        boolean sent = ok;
        c.getSource().sendSuccess(() -> Component.literal(home.name() + ": " + targets.size() + " masmorra(s) perto · "
                + (sent ? "aventureiros a caminho" : "não saiu ninguém (sem masmorra, sem gente ou já foram)")), false);
        return ok ? 1 : 0;
    }

    /** Masmorras perto de quem chamou: quantos spawners e baús o grupo consegue alcançar a pé, pelo mapa. */
    private static int dungeons(CommandContext<CommandSourceStack> c) {
        var level = c.getSource().getLevel();
        var pos = net.minecraft.core.BlockPos.containing(c.getSource().getPosition());
        var list = dev.aetherfall.lwe.combat.raid.DungeonFinder.near(level, new java.util.UUID(0, 0), pos, 128);
        for (var t : list) {
            String line = dev.aetherfall.lwe.combat.raid.DungeonRaid.describe(level, t);
            c.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        if (list.isEmpty()) c.getSource().sendSuccess(() -> Component.literal("Nenhuma masmorra perto."), false);
        return list.size();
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

    private static int mages(CommandContext<CommandSourceStack> c) {
        var src = c.getSource();
        var pos = src.getPosition();
        double yaw = Math.toRadians(src.getRotation().y);
        var center = CombatStage.ground(src.getLevel(), pos.x - Math.sin(yaw) * 16, pos.z + Math.cos(yaw) * 16);
        var sides = CombatStage.battle(src.getLevel(), center, true);
        int n = sides.stream().mapToInt(s -> s.bodies().size()).sum();
        src.sendSuccess(() -> Component.literal("Encenação com magos: " + n + " lutadores. Use /lwe combat stage clear para apagar."), true);
        return n;
    }

    /** Arsenal: armas de cada patente e magos que sabem todas as magias. */
    private static int arsenal(CommandContext<CommandSourceStack> c) {
        var src = c.getSource();
        var pos = src.getPosition();
        double yaw = Math.toRadians(src.getRotation().y);
        var center = CombatStage.ground(src.getLevel(), pos.x - Math.sin(yaw) * 16, pos.z + Math.cos(yaw) * 16);
        var sides = CombatStage.arsenal(src.getLevel(), center);
        int n = sides.stream().mapToInt(s -> s.bodies().size()).sum();
        src.sendSuccess(() -> Component.literal("Encenação (arsenal): " + n + " lutadores. Use /lwe combat stage clear para apagar."), true);
        return n;
    }

    /** Cerco (a vila defende) ou ataque (a vila vai ao posto Pillager); com os magos. */
    private static int siege(CommandContext<CommandSourceStack> c, dev.aetherfall.lwe.sim.combat.Posture villagers) {
        var src = c.getSource();
        var pos = src.getPosition();
        double yaw = Math.toRadians(src.getRotation().y);
        var center = CombatStage.ground(src.getLevel(), pos.x - Math.sin(yaw) * 16, pos.z + Math.cos(yaw) * 16);
        var sides = CombatStage.battle(src.getLevel(), center, true, villagers);
        int n = sides.stream().mapToInt(s -> s.bodies().size()).sum();
        String who = villagers == dev.aetherfall.lwe.sim.combat.Posture.DEFEND ? "os Pillagers atacam, a vila defende"
                : "a vila ataca, o posto Pillager defende";
        src.sendSuccess(() -> Component.literal("Encenação (" + who + "): " + n + " lutadores. Use /lwe combat stage clear para apagar."), true);
        return n;
    }

    private static int clear(CommandContext<CommandSourceStack> c) {
        int n = CombatStage.clear(c.getSource().getLevel().getGameTime());
        c.getSource().sendSuccess(() -> Component.literal("Encenação apagada (" + n + " lutadores)."), true);
        return n;
    }
}
