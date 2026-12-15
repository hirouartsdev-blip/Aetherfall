package dev.minezinho.ward.spell;

import dev.minezinho.ward.WardMod;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class WardSpells {
    private static final DeferredRegister<AbstractSpell> SPELLS = DeferredRegister.create(SpellRegistry.SPELL_REGISTRY_KEY, WardMod.MOD_ID);
    public static final DeferredHolder<AbstractSpell, ManaTransferSpell> MANA_TRANSFER = SPELLS.register("mana_transfer", ManaTransferSpell::new);
    public static void register(IEventBus bus) { SPELLS.register(bus); }
    private WardSpells() {}
}
