package dev.arcanum.irons.spells;

import dev.arcanum.irons.spells.crush.ArcanumCrushSpell;
import dev.arcanum.irons.spells.crush.CrushCastController;
import dev.arcanum.irons.spells.crush.CrushImpact;

import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Arcanum spells use Iron's registry with their own namespace and configuration. */
public final class ArcanumSpellRegistry {
    public static final ResourceLocation FIREBALL_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fireball");
    private static final DeferredRegister<AbstractSpell> SPELLS =
            DeferredRegister.create(SpellRegistry.SPELL_REGISTRY_KEY, "arcanum");
    public static final DeferredHolder<AbstractSpell, ArcanumFireballSpell> FIREBALL =
            SPELLS.register("fireball", ArcanumFireballSpell::new);

    public static final DeferredHolder<AbstractSpell, ArcanumCrushSpell> CRUSH =
            SPELLS.register("crush", ArcanumCrushSpell::new);

    public static void register(IEventBus bus) {
        SPELLS.register(bus);
        NeoForge.EVENT_BUS.register(FireballCastController.class);
        NeoForge.EVENT_BUS.register(CrushCastController.class);
        NeoForge.EVENT_BUS.register(CrushImpact.class);
    }

    private ArcanumSpellRegistry() { }
}
