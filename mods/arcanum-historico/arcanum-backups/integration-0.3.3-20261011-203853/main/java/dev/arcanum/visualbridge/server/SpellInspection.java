package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import dev.arcanum.visualbridge.visual.SpellSemantics;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Read-only in-game verification of the semantic bridge, without another spell manager. */
public final class SpellInspection {
    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcanum").then(Commands.literal("hurricane")
                .executes(context -> {
                    var player = context.getSource().getPlayerOrException();
                    var data = HurricaneMastery.get(player.getServer()); int level = data.level(player.getUUID());
                    context.getSource().sendSuccess(() -> Component.literal("Furacão: maestria " + level + "/20 | experiência "
                            + data.experience(player.getUUID()) + (level < 20 ? " / " + HurricaneMastery.threshold(level + 1) : " (máximo)")), false);
                    return level;
                }).then(Commands.literal("mastery").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("level", IntegerArgumentType.integer(1, 20)).executes(context -> {
                            var player = context.getSource().getPlayerOrException(); int level = IntegerArgumentType.getInteger(context, "level");
                            HurricaneMastery.get(player.getServer()).setLevel(player.getUUID(), level);
                            context.getSource().sendSuccess(() -> Component.literal("Maestria de teste definida para " + level + "/20."), false);
                            return level;
                        })))));
        event.getDispatcher().register(Commands.literal("arcanum").then(Commands.literal("spell").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            var caster = SpellCasterRegistry.from(player.getMainHandItem());
            if (caster == null) { context.getSource().sendFailure(Component.literal("Segure o grimório do Ars na mão principal.")); return 0; }
            var semantic = SpellSemantics.classify(VisualProfiles.describe(caster.getSpell()));
            context.getSource().sendSuccess(() -> Component.literal("Arcanum: " + semantic.elements() + (semantic.hybrid() ? " (híbrida)" : "")
                    + " | " + semantic.castForm() + " | " + semantic.effects().size() + " efeitos"), false);
            if (!semantic.unknownGlyphs().isEmpty()) context.getSource().sendSuccess(() -> Component.literal("Sem metadados ainda: " + semantic.unknownGlyphs()), false);
            return 1;
        })));
    }
    private SpellInspection() {}
}
