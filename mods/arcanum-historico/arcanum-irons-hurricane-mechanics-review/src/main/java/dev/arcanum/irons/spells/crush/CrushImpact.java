package dev.arcanum.irons.spells.crush;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Register once on NeoForge.EVENT_BUS; only actual positive damage can confirm the strike. */
public final class CrushImpact {
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damageResolved(LivingDamageEvent.Post event) {
        if (event.getSource().getDirectEntity() instanceof ArcanumCrushEntity strike) {
            strike.confirmDamage(event.getEntity(), event.getNewDamage());
        }
    }

    private CrushImpact() { }
}
