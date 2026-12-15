package dev.arcanum.irons.command;

import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.tuning.TuningService;
import dev.arcanum.irons.spells.ArcanumSpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Locale;
import java.util.Map;

public final class ArcanumCommands {
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcanum")
                .then(Commands.literal("cor").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("cor", StringArgumentType.word())
                                .executes(ctx -> color(ctx.getSource(), StringArgumentType.getString(ctx, "cor")))))
                .then(Commands.literal("testar").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("fireball").executes(ctx -> fireball(ctx.getSource())))
                        .then(Commands.literal("crush").executes(ctx -> crush(ctx.getSource())))));
    }

    private static int color(CommandSourceStack source, String requested) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var store = ManaColorProfileStore.get(player.serverLevel().getServer());
        String value = requested.toLowerCase(Locale.ROOT);
        if (value.equals("limpar")) {
            store.clearColor(player.getUUID());
            source.sendSuccess(() -> Component.literal("Cor pessoal removida. Uma nova cor será sorteada na próxima magia compatível."), false);
            return 1;
        }
        Map<String, Integer> presets = Map.of("azul", 0x2288FF, "verde", 0x20D070, "vermelho", 0xFF3030,
                "roxo", 0xA848EF, "dourado", 0xFFD04A, "branco", 0xEAEAFF);
        Integer rgb = presets.get(value);
        if (rgb == null && value.matches("[0-9a-f]{6}")) rgb = Integer.parseInt(value, 16);
        if (rgb == null) {
            source.sendFailure(Component.literal("Use azul, verde, vermelho, roxo, dourado, branco ou seis dígitos HEX; limpar remove a cor."));
            return 0;
        }
        store.setColor(player.getUUID(), rgb);
        source.sendSuccess(() -> Component.literal("Cor pessoal salva. Conjure a Fireball original do Iron’s por grimório ou pergaminho."), false);
        return 1;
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

    private static int crush(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ItemStack book = ArcanumItems.pilotGrimoire();
        var spells = ISpellContainer.get(book).mutableCopy();
        if (!spells.addSpellAtIndex(ArcanumSpellRegistry.CRUSH.get(), 1, 1, true))
            throw new IllegalStateException("Could not add Crush to test grimoire");
        ISpellContainer.set(book, spells.toImmutable());
        TuningService.initializeBook(book);
        if (!player.getInventory().add(book)) player.drop(book, false);
        source.sendSuccess(() -> Component.literal("Grimório de teste recebido: Bola de fogo na primeira página e Esmagar na segunda. "
                + "Equipe no Curios, selecione Esmagar na roda e mire uma criatura."), false);
        return 1;
    }
    private ArcanumCommands() { }
}
