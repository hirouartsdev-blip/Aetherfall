package com.iafenvoy.iceandfire.command;

import com.iafenvoy.iceandfire.entity.PixieEntity;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;
import java.util.List;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class PixieDebugCommand {
    private PixieDebugCommand() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("iaf_pixie_debug")
                .requires(source -> source.hasPermissionLevel(2))
                .then(literal("help").executes(ctx -> help(ctx.getSource())))
                .then(literal("status").executes(ctx -> status(ctx.getSource())))
                .then(literal("bond")
                        .then(argument("affinity", IntegerArgumentType.integer(0, 100))
                                .then(argument("familiarity", IntegerArgumentType.integer(0, 100))
                                        .then(argument("fear", IntegerArgumentType.integer(0, 100))
                                                .then(argument("respect", IntegerArgumentType.integer(0, 100))
                                                        .executes(ctx -> bond(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "affinity"), IntegerArgumentType.getInteger(ctx, "familiarity"), IntegerArgumentType.getInteger(ctx, "fear"), IntegerArgumentType.getInteger(ctx, "respect"))))))))
                .then(literal("tag").executes(ctx -> social(ctx.getSource(), "tag")))
                .then(literal("circle").executes(ctx -> social(ctx.getSource(), "circle")))
                .then(literal("player_orbit").executes(ctx -> social(ctx.getSource(), "player_orbit")))
                .then(literal("hide").executes(ctx -> social(ctx.getSource(), "hide")))
                .then(literal("log_rest").executes(ctx -> social(ctx.getSource(), "log_rest")))
                .then(literal("pond_reflect").executes(ctx -> social(ctx.getSource(), "pond_reflect")))
                .then(literal("flower_admire").executes(ctx -> social(ctx.getSource(), "flower_admire")))
                .then(literal("dance").executes(ctx -> social(ctx.getSource(), "dance")))
                .then(literal("dragon_quest")
                        .then(literal("fire").executes(ctx -> dragonQuest(ctx.getSource(), PixieEntity.QUEST_FIRE_DRAGON)))
                        .then(literal("ice").executes(ctx -> dragonQuest(ctx.getSource(), PixieEntity.QUEST_ICE_DRAGON)))
                        .then(literal("lightning").executes(ctx -> dragonQuest(ctx.getSource(), PixieEntity.QUEST_LIGHTNING_DRAGON))))
                .then(literal("complete_quest").executes(ctx -> completeQuest(ctx.getSource())))
                .then(literal("stop").executes(ctx -> social(ctx.getSource(), "stop"))));
    }

    private static int help(ServerCommandSource source) {
        source.sendFeedback(() -> Text.literal("/iaf_pixie_debug status | bond <afinidade> <convivencia> <medo> <respeito> | tag | circle | player_orbit | hide | log_rest | pond_reflect | flower_admire | dance | stop"), false);
        return 1;
    }

    private static int status(ServerCommandSource source) {
        PixieEntity pixie = nearest(source);
        if (pixie == null) return fail(source, "Nenhuma fada por perto.");
        source.sendFeedback(() -> Text.literal("Fada próxima -> afinidade " + pixie.getAffinity() + "% | convivência " + pixie.getFamiliarity() + "% | medo " + pixie.getFear() + "% | respeito " + pixie.getRespect() + "% | social: " + pixie.getSocialStateName()).formatted(Formatting.LIGHT_PURPLE), false);
        return 1;
    }

    private static int bond(ServerCommandSource source, int affinity, int familiarity, int fear, int respect) {
        PixieEntity pixie = nearest(source);
        if (pixie == null) return fail(source, "Nenhuma fada por perto.");
        PlayerEntity player;
        try {
            player = source.getPlayerOrThrow();
        } catch (Exception ex) {
            return fail(source, "Esse comando precisa ser usado por um jogador.");
        }
        pixie.debugSetRelationship(affinity, familiarity, fear, respect, player);
        source.sendFeedback(() -> Text.literal("Debug bond aplicado na fada mais próxima."), false);
        return 1;
    }

    private static int social(ServerCommandSource source, String mode) {
        PixieEntity pixie = nearest(source);
        if (pixie == null) return fail(source, "Nenhuma fada por perto.");
        PlayerEntity player;
        try {
            player = source.getPlayerOrThrow();
        } catch (Exception ex) {
            return fail(source, "Esse comando precisa ser usado por um jogador.");
        }
        boolean ok = pixie.debugForceSocial(mode, player);
        if (!ok) return fail(source, "Não consegui iniciar esse comportamento agora. Tente perto de outras fadas, água, flor ou tronco deitado.");
        source.sendFeedback(() -> Text.literal("Pixie debug: " + mode + " -> " + pixie.getSocialStateName()).formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int dragonQuest(ServerCommandSource source, int quest) {
        PixieEntity pixie = nearest(source);
        if (pixie == null) return fail(source, "Nenhuma fada por perto.");
        PlayerEntity player;
        try {
            player = source.getPlayerOrThrow();
        } catch (Exception ex) {
            return fail(source, "Esse comando precisa ser usado por um jogador.");
        }
        pixie.startDragonQuestFor(player, quest, true);
        return 1;
    }

    private static int completeQuest(ServerCommandSource source) {
        PixieEntity pixie = nearest(source);
        if (pixie == null) return fail(source, "Nenhuma fada por perto.");
        PlayerEntity player;
        try {
            player = source.getPlayerOrThrow();
        } catch (Exception ex) {
            return fail(source, "Esse comando precisa ser usado por um jogador.");
        }
        pixie.completeDragonQuest(player, true);
        return 1;
    }

    private static PixieEntity nearest(ServerCommandSource source) {
        Vec3d pos = source.getPosition();
        List<PixieEntity> pixies = source.getWorld().getEntitiesByClass(PixieEntity.class,
                new Box(pos.x - 32, pos.y - 16, pos.z - 32, pos.x + 32, pos.y + 16, pos.z + 32),
                pixie -> pixie.isAlive());
        if (pixies.isEmpty()) return null;
        pixies.sort(Comparator.comparingDouble(p -> p.squaredDistanceTo(pos)));
        return pixies.getFirst();
    }

    private static int fail(ServerCommandSource source, String msg) {
        source.sendError(Text.literal(msg));
        return 0;
    }
}
