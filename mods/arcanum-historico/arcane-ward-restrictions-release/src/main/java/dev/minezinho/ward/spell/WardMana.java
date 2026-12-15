package dev.minezinho.ward.spell;

import dev.minezinho.ward.WardBlocks;
import dev.minezinho.ward.WardNetwork;
import dev.minezinho.ward.WardService;
import dev.minezinho.ward.spell.mixin.ManaDataAccessor;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** All deposits and player transfers use the same server-only, reentrancy-guarded mana transaction. */
public final class WardMana {
    private static final ThreadLocal<Boolean> BUSY = ThreadLocal.withInitial(() -> false);

    public static float deposit(ServerPlayer donor, BlockPos position, float offered) {
        if (!eligible(donor) || BUSY.get() || !Float.isFinite(offered) || offered <= 0) return 0;
        ServerLevel level = donor.serverLevel();
        if (!level.hasChunkAt(position)) return 0;
        BlockPos base = WardBlocks.resolveBase(level, position);
        // Defense in depth: the spell cannot remotely donate through opaque terrain.
        Vec3 crystal = WardBlocks.crystalPosition(base);
        if (donor.getEyePosition().distanceToSqr(crystal) > 15 * 15) return 0;
        var obstruction = level.clip(new ClipContext(donor.getEyePosition(), crystal,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, donor));
        if (obstruction.getType() == HitResult.Type.BLOCK
                && !WardBlocks.resolveBase(level, obstruction.getBlockPos()).equals(base)) return 0;
        MagicData data = magic(donor);
        float before = data.getMana();
        ManaArithmetic.Debit plan = ManaArithmetic.debit(before, offered, WardService.capacityRemaining(level, base));
        if (plan.paid() <= 0) return 0;
        BUSY.set(true);
        try {
            if (!approve(donor, data, before, plan.after()) || data.getMana() != before
                    || WardService.capacityRemaining(level, base) < plan.paid()) return 0;
            rawSet(data, plan.after());
            double accepted = WardService.addMana(level, base, plan.paid());
            if (!Double.isFinite(accepted) || accepted < 0 || accepted > plan.paid())
                throw new IllegalStateException("Ward accepted an invalid mana amount");
            if (accepted != plan.paid()) {
                // A changed capacity never grants free mana: refund only a representable donor balance.
                rawSet(data, ManaArithmetic.floorFloat((double) before - accepted));
            }
            sync(donor, data);
            if (accepted > 0) WardNetwork.transfer(level, donor, crystal,
                    DonorManaColor.rgb(donor), (float) accepted);
            return (float) accepted;
        } finally { BUSY.set(false); }
    }

    /** Target acquisition additionally checks aim and unobstructed line of sight in ManaTransferSpell. */
    public static float transfer(ServerPlayer donor, ServerPlayer recipient, float offered) {
        if (!eligible(donor) || !eligible(recipient) || donor == recipient || BUSY.get()
                || donor.serverLevel() != recipient.serverLevel() || donor.distanceToSqr(recipient) > 15 * 15
                || !donor.hasLineOfSight(recipient)) return 0;
        MagicData sender = magic(donor), receiver = magic(recipient);
        float senderBefore = sender.getMana(), receiverBefore = receiver.getMana();
        ManaArithmetic.Transfer plan = ManaArithmetic.transfer(senderBefore, receiverBefore,
                recipient.getAttributeValue(AttributeRegistry.MAX_MANA), offered);
        if (!plan.valid()) return 0;
        BUSY.set(true);
        try {
            if (!approve(donor, sender, senderBefore, plan.donorAfter())
                    || !approve(recipient, receiver, receiverBefore, plan.recipientAfter())
                    || sender.getMana() != senderBefore || receiver.getMana() != receiverBefore
                    || recipient.getAttributeValue(AttributeRegistry.MAX_MANA) < plan.recipientAfter()) return 0;
            rawSet(sender, plan.donorAfter());
            rawSet(receiver, plan.recipientAfter());
            sync(donor, sender); sync(recipient, receiver);
            WardNetwork.transfer(donor.serverLevel(), donor, recipient.position().add(0, recipient.getBbHeight() * .6, 0),
                    DonorManaColor.rgb(donor), (float) plan.received());
            return (float) plan.received();
        } finally { BUSY.set(false); }
    }

    private static boolean eligible(ServerPlayer player) { return player.isAlive() && !player.isSpectator(); }
    private static MagicData magic(ServerPlayer player) {
        MagicData data = MagicData.getPlayerMagicData(player);
        data.setServerPlayer(player);
        return data;
    }
    private static boolean approve(ServerPlayer player, MagicData data, float before, float after) {
        ChangeManaEvent event = new ChangeManaEvent(player, data, before, after);
        return !NeoForge.EVENT_BUS.post(event).isCanceled() && Float.compare(event.getNewMana(), after) == 0;
    }
    private static void rawSet(MagicData data, float value) { ((ManaDataAccessor) data).arcaneWard$setMana(value); }
    private static void sync(ServerPlayer player, MagicData data) { PacketDistributor.sendToPlayer(player, new SyncManaPacket(data)); }
    private WardMana() {}
}
