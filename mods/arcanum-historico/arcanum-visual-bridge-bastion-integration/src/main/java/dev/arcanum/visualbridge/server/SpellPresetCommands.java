package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.registry.GlyphRegistry;
import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/** Operator-only preset books for hands-on review; casting retains Ars mana and validation. */
@EventBusSubscriber(modid = ArcanumVisualBridge.MOD_ID)
public final class SpellPresetCommands {
    private record Preset(String name, List<String> glyphs) {
        boolean available() {
            return glyphs.stream().allMatch(id -> {
                var part = GlyphRegistry.getSpellPart(ResourceLocation.parse(id));
                return part != null && part.isEnabled();
            });
        }
        Spell spell() {
            Spell spell = new Spell();
            for (String id : glyphs) spell = spell.add(GlyphRegistry.getSpellPart(ResourceLocation.parse(id)));
            return spell;
        }
    }

    private static Preset preset(String name, String... glyphs) {
        return new Preset(name, List.of(glyphs));
    }
    private static final String ARS = "ars_nouveau:";
    private static final String ARC = ArcanumVisualBridge.MOD_ID + ":";
    private static final List<Preset> SET01 = List.of(
            preset("Esmagar — marca e martelo", ARS + "glyph_projectile", ARS + "glyph_crush"),
            preset("Furacão de vento", ARS + "glyph_projectile", ARC + "glyph_hurricane"),
            preset("Furacão de brasa", ARS + "glyph_projectile", ARC + "glyph_hurricane", ARS + "glyph_ignite"),
            preset("Carga de fogo — atravesse o furacão", ARS + "glyph_projectile", ARS + "glyph_ignite"));
    private static final List<Preset> VISUALS = List.of(
            preset("Congelar", ARS + "glyph_projectile", ARS + "glyph_freeze"),
            preset("Raio", ARS + "glyph_projectile", ARS + "glyph_lightning"),
            preset("Repulsão", ARS + "glyph_projectile", ARS + "glyph_gust"),
            preset("Escudo de vento — segure o uso", ARS + "glyph_self", ARC + "glyph_wind_ward"),
            preset("Cura sustentada — segure o uso", ARS + "glyph_self", ARS + "glyph_heal"),
            preset("Estase temporal", ARS + "glyph_projectile", ARC + "glyph_temporal_stasis"));
    private static final List<Preset> GEOMANCY = List.of(
            preset("Fenda de Basalto", ARS + "glyph_projectile", ARC + "glyph_grounding", ARC + "glyph_fault", ARC + "glyph_fracture"),
            preset("Dentes do Abismo", ARS + "glyph_projectile", ARC + "glyph_grounding", ARC + "glyph_uplift", ARC + "glyph_stone_spires"),
            preset("Bastião de Estratos", ARS + "glyph_underfoot", ARC + "glyph_grounding", ARC + "glyph_uplift", ARC + "glyph_bastion", ARS + "glyph_extend_time"));

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        var test = Commands.literal("testar").requires(source -> source.hasPermission(2))
                .executes(context -> give(context.getSource(), "Set 01", SET01))
                .then(Commands.literal("set01").executes(context -> give(context.getSource(), "Set 01", SET01)))
                .then(Commands.literal("visuais").executes(context -> give(context.getSource(), "Visuais", VISUALS)))
                .then(Commands.literal("geomancia").executes(context -> give(context.getSource(), "Geomancia", GEOMANCY)))
                .then(Commands.literal("listar").executes(context -> list(context.getSource())));
        event.getDispatcher().register(Commands.literal("arcanum").then(test));
    }

    private static int give(CommandSourceStack source, String name, List<Preset> presets)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrException();
        List<Preset> ready = presets.stream().filter(Preset::available).toList();
        if (ready.isEmpty()) {
            source.sendFailure(Component.literal("Esse conjunto ainda não está disponível nesta versão."));
            return 0;
        }
        ItemStack book = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.asItem());
        var caster = SpellCasterRegistry.from(book);
        if (caster == null || ready.size() > caster.getMaxSlots()) {
            source.sendFailure(Component.literal("Não foi possível preparar o grimório de teste."));
            return 0;
        }
        for (int i = 0; i < ready.size(); i++) {
            Preset preset = ready.get(i);
            caster = caster.setSpell(preset.spell(), i).setSpellName(preset.name(), i);
        }
        caster.setCurrentSlot(0).saveToStack(book);
        book.set(DataComponents.CUSTOM_NAME, Component.literal("Arcanum — " + name));
        if (!player.getInventory().add(book)) player.drop(book, false);
        player.inventoryMenu.broadcastChanges();
        source.sendSuccess(() -> Component.literal("Grimório " + name + ": " + ready.size()
                + " receitas. Selecione a magia no livro do Ars. Mana e maestria continuam normais."), false);
        if (ready.size() != presets.size()) {
            source.sendSuccess(() -> Component.literal("Receitas ainda indisponíveis foram omitidas."), false);
        }
        for (Preset preset : ready) {
            source.sendSuccess(() -> Component.literal(preset.name() + " | " + String.join(" → ", preset.glyphs())), false);
        }
        return ready.size();
    }

    private static int list(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("/arcanum testar set01 | visuais | geomancia"), false);
        for (List<Preset> group : List.of(SET01, VISUALS, GEOMANCY)) {
            for (Preset preset : group) {
                source.sendSuccess(() -> Component.literal((preset.available() ? "Disponível: " : "Pendente: ")
                        + preset.name() + " | " + String.join(" → ", preset.glyphs())), false);
            }
        }
        return 1;
    }

    private SpellPresetCommands() { }
}
