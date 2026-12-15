package dev.aetherfall.golems.spell.command;

import dev.aetherfall.golems.AetherGolems;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * Quem tem "Despertar Golem" (de qualquer tipo) no livro/cajado ganha, logo depois dela na roda, as magias de comando.
 * O evento roda no cliente (a roda) e no servidor (quando a magia é lançada), então os dois lados concordam.
 */
public final class CommandInjector {
    private CommandInjector() {}

    @SubscribeEvent
    public static void onSelection(SpellSelectionManager.SpellSelectionEvent event) {
        SpellSelectionManager manager = event.getManager();
        SpellSelectionManager.SelectionOption awaken = null;
        for (SpellSelectionManager.SelectionOption o : manager.getAllSpells()) {
            var sp = o.spellData.getSpell();
            if (awaken == null && (sp == AetherGolems.AWAKEN_GOLEM.get() || sp == AetherGolems.AWAKEN_NATURE_GOLEM.get())) awaken = o;
            if (o.spellData.getSpell() == AetherGolems.COMMAND_ATTACK.get()) return; // já tem
        }
        if (awaken == null) return;
        int local = manager.getSpellsForSlot(awaken.slot).size();
        event.addSelectionOption(new SpellData(AetherGolems.COMMAND_ATTACK.get(), 1, true), awaken.slot, local++);
        event.addSelectionOption(new SpellData(AetherGolems.COMMAND_WALK.get(), 1, true), awaken.slot, local++);
        event.addSelectionOption(new SpellData(AetherGolems.COMMAND_SLEEP.get(), 1, true), awaken.slot, local++);
        event.addSelectionOption(new SpellData(AetherGolems.COMMAND_HAND.get(), 1, true), awaken.slot, local);
    }
}
