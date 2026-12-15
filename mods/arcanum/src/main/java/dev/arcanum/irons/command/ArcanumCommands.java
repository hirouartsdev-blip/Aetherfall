package dev.arcanum.irons.command;

import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.tuning.TuningService;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manacolor.ManaAffinity;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaProfilePayload;
import dev.arcanum.irons.manafamiliar.ManaFamiliarController;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Locale;
import java.util.List;

public final class ArcanumCommands {
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcanum")
                .then(Commands.literal("cor").executes(ctx -> affinityInfo(ctx.getSource()))
                        .then(Commands.argument("cor", StringArgumentType.word())
                                .requires(source -> source.hasPermission(2))
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(affinityNames(), builder))
                                .executes(ctx -> color(ctx.getSource(), StringArgumentType.getString(ctx, "cor")))))
                .then(Commands.literal("afinidade").executes(ctx -> affinityInfo(ctx.getSource()))
                        .then(Commands.argument("elemento", StringArgumentType.word())
                                .requires(source -> source.hasPermission(2))
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(affinityNames(), builder))
                                .executes(ctx -> color(ctx.getSource(), StringArgumentType.getString(ctx, "elemento")))))
                .then(Commands.literal("testar").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("fireball").executes(ctx -> fireball(ctx.getSource())))));
    }

    private static int color(CommandSourceStack source, String requested) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var store = ManaColorProfileStore.get(player.serverLevel().getServer());
        String value = requested.toLowerCase(Locale.ROOT);
        if (value.equals("limpar")) {
            store.clearColor(player.getUUID());
            store.ensureColor(player.getUUID());
            syncColor(player);
            return affinityInfo(source);
        }
        var affinity = ManaAffinity.named(value);
        if (affinity.isPresent()) store.setAffinity(player.getUUID(), affinity.get());
        else if (value.matches("[0-9a-f]{6}")) store.setColor(player.getUUID(), Integer.parseInt(value, 16));
        else {
            source.sendFailure(Component.literal("Use arcano, terra, fogo, gravidade, sagrado, gelo, raio, natureza, "
                    + "necromancia, invocacao, tempo, vazio, agua, vento ou seis dígitos HEX."));
            return 0;
        }
        syncColor(player);
        return affinityInfo(source);
    }

    private static List<String> affinityNames() {
        return List.of("arcano", "terra", "fogo", "gravidade", "sagrado", "gelo", "raio", "natureza",
                "necromancia", "invocacao", "tempo", "vazio", "agua", "vento");
    }

    private static int affinityInfo(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var store = ManaColorProfileStore.get(player.serverLevel().getServer());
        var rgb = store.ensureColor(player.getUUID());
        var affinity = store.affinityFor(player.getUUID());
        if (rgb.isEmpty() || affinity.isEmpty()) {
            source.sendFailure(Component.literal("O perfil de mana ainda está sendo recuperado."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Afinidade da mana: ")
                .append(Component.translatable(affinity.get().translationKey()))
                .append(Component.literal(String.format(Locale.ROOT, " · #%06X", rgb.getAsInt()))), false);
        return 1;
    }

    private static void syncColor(ServerPlayer player) {
        ManaFamiliarController.sync(player);
        SpellEffectColors.capture(player).ifPresent(color ->
                PacketDistributor.sendToAllPlayers(new SpellManaProfilePayload(color)));
        // Existing cast/entity snapshots retain the color with which they were created.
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
