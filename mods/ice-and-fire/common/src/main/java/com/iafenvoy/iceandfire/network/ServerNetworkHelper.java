package com.iafenvoy.iceandfire.network;

import com.iafenvoy.iceandfire.entity.*;
import com.iafenvoy.iceandfire.entity.util.ISyncMount;
import com.iafenvoy.iceandfire.event.ServerEvents;
import com.iafenvoy.iceandfire.network.payload.*;
import dev.architectury.networking.NetworkManager;
import dev.architectury.platform.Platform;
import dev.architectury.utils.Env;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;

public class ServerNetworkHelper {
    public static void registerReceivers() {
        if (Platform.getEnvironment() == Env.SERVER) {
            NetworkManager.registerS2CPayloadType(DragonSetBurnBlockS2CPayload.ID, DragonSetBurnBlockS2CPayload.CODEC);
            NetworkManager.registerS2CPayloadType(LightningBoltS2CPayload.ID, LightningBoltS2CPayload.CODEC);
            NetworkManager.registerS2CPayloadType(StartRidingMobS2CPayload.ID, StartRidingMobS2CPayload.CODEC);
            NetworkManager.registerS2CPayloadType(UpdatePixieHouseS2CPayload.ID, UpdatePixieHouseS2CPayload.CODEC);
            NetworkManager.registerS2CPayloadType(UpdatePixieJarS2CPayload.ID, UpdatePixieJarS2CPayload.CODEC);
            NetworkManager.registerS2CPayloadType(UpdatePodiumS2CPayload.ID, UpdatePodiumS2CPayload.CODEC);
        }

        NetworkManager.registerReceiver(NetworkManager.Side.C2S, DragonControlC2SPayload.ID, DragonControlC2SPayload.CODEC, (payload, ctx) -> {
            PlayerEntity player = ctx.getPlayer();
            if (player != null) {
                Entity entity = player.getWorld().getEntityById(payload.dragonId());
                if (ServerEvents.isRidingOrBeingRiddenBy(entity, player)) {
                    BlockPos pos = payload.pos();
                        /*
                            For some of these entities the `setPos` is handled in `Entity#move`
                            Doing it here would cause server-side movement checks to fail (resulting in "moved wrongly" messages)
                        */
                    switch (entity) {
                        case DragonBaseEntity dragon -> {
                            if (dragon.isOwner(player))
                                dragon.setControlState(payload.controlState());
                        }
                        case HippogryphEntity hippogryph -> {
                            if (hippogryph.isOwner(player))
                                hippogryph.setControlState(payload.controlState());
                        }
                        case HippocampusEntity hippo -> {
                            if (hippo.isOwner(player))
                                hippo.setControlState(payload.controlState());
                            hippo.setPos(pos.getX(), pos.getY(), pos.getZ());
                        }
                        case DeathWormEntity deathWorm -> {
                            deathWorm.setControlState(payload.controlState());
                            deathWorm.setPos(pos.getX(), pos.getY(), pos.getZ());
                        }
                        case AmphithereEntity amphithere -> {
                            if (amphithere.isOwner(player))
                                amphithere.setControlState(payload.controlState());
                            // TODO :: Is this handled by Entity#move due to recent changes?
                            amphithere.setPos(pos.getX(), pos.getY(), pos.getZ());
                        }
                        default -> {
                        }
                    }
                }
            }
        });
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, DragonFlightStateC2SPayload.ID, DragonFlightStateC2SPayload.CODEC, (payload, ctx) -> {
            PlayerEntity player = ctx.getPlayer();
            ctx.queue(() -> {
                if (player == null || !com.iafenvoy.iceandfire.entity.util.dragon.HiroDragonFlight.isEnabled()) return;
                if (!(player.getWorld().getEntityById(payload.dragonId()) instanceof DragonBaseEntity dragon)) return;
                if (!dragon.isOwner(player) || dragon.getControllingPassenger() != player) return;
                if (!Float.isFinite(payload.roll()) || !Float.isFinite(payload.pitch()) || !Float.isFinite(payload.flap()) || !Float.isFinite(payload.tuck()))
                    return;
                boolean airborne = dragon.isFlying() || dragon.isHovering();
                // The rider may only switch flying<->hovering or land. Take-off stays a server rule (hold jump).
                if (airborne) {
                    boolean flying = payload.flying();
                    boolean hovering = payload.hovering() && !flying;
                    if (dragon.isTouchingWater() && !flying && !hovering) {
                        dragon.setFlying(false);
                        dragon.setHovering(false);
                    } else {
                        dragon.setFlying(flying);
                        dragon.setHovering(hovering);
                    }
                    if (flying) dragon.setDragonPitch(net.minecraft.util.math.MathHelper.clamp(payload.pitch(), -90, 90));
                }
                dragon.setTrackedFlightState(payload.roll(), payload.flap(), payload.tuck());
            });
        });
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, MultipartInteractC2SPayload.ID, MultipartInteractC2SPayload.CODEC, (payload, ctx) -> {
            PlayerEntity player = ctx.getPlayer();
            ctx.queue(() -> {
                if (player != null && player.getWorld() instanceof ServerWorld serverWorld) {
                    Entity entity = serverWorld.getEntity(payload.creatureID());
                    if (entity instanceof LivingEntity livingEntity) {
                        double dist = player.distanceTo(livingEntity);
                        if (dist < 100) {
                            float dmg = payload.dmg();
                            if (dmg > 0F) livingEntity.damage(player.getWorld().damageSources.mobAttack(player), dmg);
                            else livingEntity.interact(player, Hand.MAIN_HAND);
                        }
                    }
                }
            });
        });
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, PlayerHitMultipartC2SPayload.ID, PlayerHitMultipartC2SPayload.CODEC, (payload, ctx) -> {
            PlayerEntity player = ctx.getPlayer();
            if (player != null) {
                Entity entity = player.getWorld().getEntityById(payload.entityId());
                if (entity instanceof LivingEntity livingEntity) {
                    double dist = player.distanceTo(livingEntity);
                    if (dist < 100) {
                        player.attack(livingEntity);
                        if (livingEntity instanceof HydraEntity hydra)
                            hydra.triggerHeadFlags(payload.index());
                    }
                }
            }
        });
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, StartRidingMobC2SPayload.ID, StartRidingMobC2SPayload.CODEC, (payload, ctx) -> {
            PlayerEntity player = ctx.getPlayer();
            if (player != null) {
                Entity entity = player.getWorld().getEntityById(payload.dragonId());
                if (entity instanceof ISyncMount && entity instanceof TameableEntity tamable)
                    if (tamable.isOwner(player) && tamable.distanceTo(player) < 14)
                        if (payload.ride()) {
                            if (payload.baby()) tamable.startRiding(player, true);
                            else player.startRiding(tamable, true);
                        } else {
                            if (payload.baby()) tamable.stopRiding();
                            else player.stopRiding();
                        }
            }
        });
    }
}
