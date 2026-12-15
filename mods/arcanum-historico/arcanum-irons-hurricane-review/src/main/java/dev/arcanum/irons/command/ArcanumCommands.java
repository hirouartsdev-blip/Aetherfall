package dev.arcanum.irons.command;

import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.tuning.TuningService;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

public final class ArcanumCommands {
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcanum")
                .then(Commands.literal("testar").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("fireball").executes(ctx -> fireball(ctx.getSource())))));
    }

    private static int fireball(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ItemStack book = ArcanumItems.pilotGrimoire();
        TuningService.initializeBook(book);
        if (!player.getInventory().add(book)) player.drop(book, false);
        source.sendSuccess(() -> Component.literal("Grimório Arcanum recebido. Shift + botão direito para ajustar. "
                + "Equipe no slot de grimório do Curios e use a tecla de conjuração do Iron’s (veja os controles)."), false);
        return 1;
    }
    private ArcanumCommands() { }
}
