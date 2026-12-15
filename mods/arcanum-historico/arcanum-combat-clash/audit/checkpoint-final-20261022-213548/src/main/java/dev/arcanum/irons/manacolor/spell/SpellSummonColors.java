package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import io.redspace.ironsspellbooks.api.events.SetSummonOwnerEvent;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Stage only cast-created summons; Iron's native ownership assignment provides positive proof. */
@EventBusSubscriber(modid = "arcanum")
public final class SpellSummonColors {
    private static final Map<UUID, ManaCastColor> PENDING = new HashMap<>();
    public static void stage(Entity summon, ManaCastColor color) { PENDING.putIfAbsent(summon.getUUID(), color); }
    @SubscribeEvent public static void owned(SetSummonOwnerEvent event) {
        Entity summon = event.getSummon();
        ManaCastColor pending = PENDING.remove(summon.getUUID());
        if (!(summon instanceof IMagicSummon) || !SpellEffectColors.mayCarrySnapshot(summon)
                || !(summon instanceof SpellEffectColorCarrier carrier) || carrier.arcanum$getSpellEffectColor().isPresent()) return;
        ManaCastColor color = SpellManaColorContext.current().orElse(pending);
        if (color == null || !event.getOwner().getUUID().equals(color.casterId())) return;
        carrier.arcanum$setSpellEffectColor(color);
        if (summon.isAddedToLevel()) SpellEffectColorNetwork.sendTracking(summon);
    }
    @SubscribeEvent public static void removed(EntityLeaveLevelEvent event) { if (!event.getLevel().isClientSide) PENDING.remove(event.getEntity().getUUID()); }
    public static void clear() { PENDING.clear(); }
    private SpellSummonColors() { }
}
