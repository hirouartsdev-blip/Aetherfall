package dev.aetherfall.lwe.combat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.combat.formation.SquadManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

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
                .then(Commands.literal("stage")
                        .then(Commands.literal("villagers").executes(c -> stage(c, false)))
                        .then(Commands.literal("goblins").executes(c -> stage(c, true)))
                        .then(Commands.literal("battle").executes(c -> stage(c, null)))
                        .then(Commands.literal("magos").executes(CombatCommands::mages))
                        .then(Commands.literal("arsenal").executes(CombatCommands::arsenal))
                        .then(Commands.literal("cerco").executes(c -> siege(c, dev.aetherfall.lwe.sim.combat.Posture.DEFEND)))
                        .then(Commands.literal("ataque").executes(c -> siege(c, dev.aetherfall.lwe.sim.combat.Posture.ATTACK)))
                        .then(Commands.literal("clear").executes(CombatCommands::clear)))));
    }

    private static int squads(CommandContext<CommandSourceStack> c) {
        var lines = SquadManager.describe(c.getSource().getLevel());
        if (lines.isEmpty()) c.getSource().sendSuccess(() -> Component.literal("Nenhum grupo em formação agora."), false);
        for (String l : lines) c.getSource().sendSuccess(() -> Component.literal(l), false);
        return lines.size();
    }

    private static int stage(CommandContext<CommandSourceStack> c, Boolean goblins) {
        var src = c.getSource();
        var level = src.getLevel();
        var look = src.getRotation();
        var pos = src.getPosition();
        // A luta acontece 16 blocos à frente de quem chamou.
        double yaw = Math.toRadians(look.y);
        var center = CombatStage.ground(level, pos.x - Math.sin(yaw) * 16, pos.z + Math.cos(yaw) * 16);
        var sides = goblins == null ? CombatStage.battle(level, center) : goblins ? CombatStage.goblinRaid(level, center) : CombatStage.villagersVsPillagers(level, center);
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
