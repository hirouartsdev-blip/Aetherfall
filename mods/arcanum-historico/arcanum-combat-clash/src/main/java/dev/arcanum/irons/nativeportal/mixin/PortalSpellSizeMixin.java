package dev.arcanum.irons.nativeportal.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.arcanum.irons.nativeportal.PortalCastBridge;
import dev.arcanum.irons.nativeportal.PortalSizeCarrier;
import dev.arcanum.irons.nativeportal.PortalTuning;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalData;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalEntity;
import io.redspace.ironsspellbooks.spells.ender.PortalSpell;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

/** Only this native spell's free-standing portals receive book size; frames are untouched. */
@Mixin(value = PortalSpell.class, remap = false)
public abstract class PortalSpellSizeMixin {
    @WrapMethod(method = "setupPortalEntity", remap = false)
    private PortalEntity arcanum$freezePair(Level world, PortalData data, Player owner, Vec3 position,
                                            float rotation, Operation<PortalEntity> original) {
        var pair = (PortalSizeCarrier) data;
        if (!data.isBlock && !pair.arcanum$isTunedPortal() && data.portalEntityId1 == null) {
            var snapshot = PortalCastBridge.effectFor(owner);
            if (snapshot != null) pair.arcanum$configurePortalSize((float) PortalTuning.fromMap(snapshot.parameters().values()).size());
        }
        return original.call(world, data, owner, position, rotation);
    }
}
