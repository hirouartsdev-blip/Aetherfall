package dev.aetherfall.mana.mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import dev.aetherfall.mana.cost.ManaPaymentRejected;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
/** Native Iron clamps an unaffordable event-modified cost to zero; reject before payment/effect instead. */
@Mixin(value=AbstractSpell.class,remap=false)
public abstract class SpellPaymentGuardMixin {
    @WrapMethod(method="castSpell",remap=false)
    private void aetherfall$paymentBoundary(Level world,int level,ServerPlayer player,CastSource source,boolean cooldown,Operation<Void> original) {
        try { original.call(world,level,player,source,cooldown); }
        catch(ManaPaymentRejected rejected) {
            player.displayClientMessage(Component.literal("Magia cancelada: pagamento de mana não aprovado."),true);
            if(MagicData.getPlayerMagicData(player).isCasting())
                io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player,false);
        }
    }
    @WrapOperation(method="castSpell",at=@At(value="INVOKE",target="Lio/redspace/ironsspellbooks/api/magic/MagicData;setMana(F)V"),remap=false)
    private void aetherfall$payOnlyFullCost(MagicData magic,float requested,Operation<Void> original,
            @Local(argsOnly=true)ServerPlayer player,@Local SpellOnCastEvent event) {
        float before=magic.getMana();int cost=event.getManaCost();
        if(magic!=MagicData.getPlayerMagicData(player)||event.getEntity()!=player||!Float.isFinite(before)||cost<0||before<cost
                ||Float.compare(requested,before-cost)!=0)throw new ManaPaymentRejected();
        original.call(magic,requested);
        float accepted=magic.getMana();
        // Native ChangeManaEvent affixes may legitimately reduce a spell debit.
        // They may not increase the balance, overdraw it, or grant an unpaid effect.
        if(!Float.isFinite(accepted)||accepted<requested||accepted>before||(cost>0&&accepted==before))throw new ManaPaymentRejected();
    }
}
