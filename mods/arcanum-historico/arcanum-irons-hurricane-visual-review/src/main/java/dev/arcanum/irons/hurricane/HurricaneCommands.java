package dev.arcanum.irons.hurricane;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.spells.ArcanumSpellRegistry;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Opt-in review presets create new books and leave existing inventory books untouched. */
public final class HurricaneCommands {
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcanum")
                .then(Commands.literal("testar").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("hurricane").executes(ctx -> give(ctx.getSource(), false)))
                        .then(Commands.literal("fire_hurricane").executes(ctx -> give(ctx.getSource(), true)))));
    }

    private static int give(CommandSourceStack source, boolean fireFirst) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        ItemStack book = new ItemStack(ArcanumItems.GRIMOIRE.get());
        var spells = ISpellContainer.create(8, true, true).mutableCopy();
        boolean populated = spells.addSpellAtIndex(fireFirst ? HurricaneRegistry.FIRE_HURRICANE.get()
                        : HurricaneRegistry.HURRICANE.get(), 1, 0, true)
                && spells.addSpellAtIndex(fireFirst ? HurricaneRegistry.HURRICANE.get()
                        : HurricaneRegistry.FIRE_HURRICANE.get(), 1, 1, true)
                && spells.addSpellAtIndex(ArcanumSpellRegistry.FIREBALL.get(), 1, 2, true);
        if (!populated) throw new IllegalStateException("Could not create the hurricane review book");
        ISpellContainer.set(book, spells.toImmutable());
        TuningService.initializeBook(book);
        if (!player.getInventory().add(book)) player.drop(book, false);
        source.sendSuccess(() -> Component.literal("Grimório com Furacão, Furacão de Fogo e Bola de Fogo recebido. "
                + "Equipe no Curios para conjurar; Shift + botão direito para ajustar."), false);
        return 1;
    }

    private HurricaneCommands() { }
}
