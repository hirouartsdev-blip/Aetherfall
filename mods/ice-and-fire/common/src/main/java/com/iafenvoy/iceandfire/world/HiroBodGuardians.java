package com.iafenvoy.iceandfire.world;

import com.iafenvoy.iceandfire.IceAndFire;
import com.iafenvoy.iceandfire.config.IafCommonConfig;
import com.iafenvoy.iceandfire.data.DragonType;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.registry.IafDragonTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ServerWorldAccess;

import java.util.List;
import java.util.Optional;

/**
 * Minezinho 2026-11-30: the pack's dragons are Book of Dragons (bookofdragons). Ice and Fire keeps its roosts, caves and
 * hoards, but the guardian living there is a Book of Dragons dragon of the matching element, adult, persistent and bound
 * to the hoard. Wild Ice and Fire dragons already in the world are swapped the same way when they load.
 * Off with dragon.replaceWithBookOfDragons=false, or automatically when Book of Dragons is not installed.
 */
public final class HiroBodGuardians {
    private static final String BOD = "bookofdragons";
    private static final List<String> FIRE = List.of("monstrousnightmare", "gronckle", "hideous_zippleback", "whispering_death");
    private static final List<String> ICE = List.of("speed_stinger", "deadlynadder", "terrible_terror");
    private static final List<String> LIGHTNING = List.of("skrill", "nightfury", "hobgobbler");

    private HiroBodGuardians() {
    }

    public static boolean active() {
        return IafCommonConfig.INSTANCE.dragon.replaceWithBookOfDragons.getValue()
                && Registries.ENTITY_TYPE.containsId(Identifier.of(BOD, "gronckle"));
    }

    /** Element of an Ice and Fire dragon entity type (used by the roost/cave structures). */
    public static DragonType typeOf(EntityType<?> type) {
        if (type == com.iafenvoy.iceandfire.registry.IafEntities.ICE_DRAGON.get()) return IafDragonTypes.ICE;
        if (type == com.iafenvoy.iceandfire.registry.IafEntities.LIGHTNING_DRAGON.get()) return IafDragonTypes.LIGHTNING;
        return IafDragonTypes.FIRE;
    }

    private static List<String> speciesFor(DragonType type) {
        if (type == IafDragonTypes.ICE) return ICE;
        if (type == IafDragonTypes.LIGHTNING) return LIGHTNING;
        return FIRE;
    }

    private static Optional<EntityType<?>> pick(DragonType type, Random random) {
        List<String> pool = speciesFor(type);
        // try a random species first, then the others (a species may be missing in another BoD version)
        int start = random.nextInt(pool.size());
        for (int i = 0; i < pool.size(); i++) {
            Identifier id = Identifier.of(BOD, pool.get((start + i) % pool.size()));
            if (Registries.ENTITY_TYPE.containsId(id)) return Optional.of(Registries.ENTITY_TYPE.get(id));
        }
        return Optional.empty();
    }

    /**
     * Spawns a Book of Dragons guardian at a roost/cave hoard. Returns false when the original Ice and Fire dragon
     * should be spawned instead (feature off / Book of Dragons missing / creation failed).
     */
    public static boolean spawnGuardian(ServerWorldAccess world, DragonType type, BlockPos home, Random random) {
        if (!active()) return false;
        Optional<EntityType<?>> species = pick(type, random);
        if (species.isEmpty()) return false;
        ServerWorld server = world.toServerWorld();
        Entity entity = species.get().create(server);
        if (!(entity instanceof MobEntity mob)) return false;
        mob.refreshPositionAndAngles(home.getX() + 0.5D, home.getY() + 1.0D, home.getZ() + 0.5D, random.nextFloat() * 360.0F, 0.0F);
        try {
            mob.initialize(world, world.getLocalDifficulty(home), SpawnReason.STRUCTURE, null);
        } catch (Exception e) {
            IceAndFire.LOGGER.warn("Book of Dragons guardian init failed for {}", Registries.ENTITY_TYPE.getId(species.get()), e);
        }
        mob.setPersistent();
        if (mob instanceof net.minecraft.entity.mob.PathAwareEntity aware) aware.setPositionTarget(home, 24);
        world.spawnEntityAndPassengers(mob);
        return true;
    }

    /** Swaps a wild Ice and Fire dragon (never a tamed one) for a Book of Dragons dragon of the same element. */
    public static boolean replaceWild(DragonBaseEntity dragon) {
        if (!active() || dragon.isTamed() || dragon.isModelDead() || !(dragon.getWorld() instanceof ServerWorld server)) return false;
        BlockPos home = dragon.hasHomePosition && dragon.homePos != null ? dragon.homePos.getPosition() : dragon.getBlockPos();
        Optional<EntityType<?>> species = pick(dragon.dragonType, dragon.getRandom());
        if (species.isEmpty()) return false;
        Entity entity = species.get().create(server);
        if (!(entity instanceof MobEntity mob)) return false;
        mob.refreshPositionAndAngles(dragon.getX(), dragon.getY(), dragon.getZ(), dragon.getYaw(), 0.0F);
        try {
            mob.initialize(server, server.getLocalDifficulty(dragon.getBlockPos()), SpawnReason.CONVERSION, null);
        } catch (Exception e) {
            IceAndFire.LOGGER.warn("Book of Dragons replacement init failed", e);
        }
        if (dragon.hasHomePosition) {
            mob.setPersistent();
            if (mob instanceof net.minecraft.entity.mob.PathAwareEntity aware) aware.setPositionTarget(home, 24);
        }
        server.spawnEntityAndPassengers(mob);
        dragon.discard();
        return true;
    }
}
