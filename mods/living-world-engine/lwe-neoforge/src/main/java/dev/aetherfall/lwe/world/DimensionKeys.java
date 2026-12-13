package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.space.Location;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Conversões entre os tipos do Minecraft e os tipos puros da simulação. */
public final class DimensionKeys {
    private DimensionKeys() {}

    public static Key key(ResourceLocation rl) {
        return Key.of(rl.getNamespace(), rl.getPath());
    }

    public static ResourceLocation rl(Key key) {
        return ResourceLocation.fromNamespaceAndPath(key.namespace(), key.path());
    }

    public static Key dimension(Level level) {
        return key(level.dimension().location());
    }

    public static ResourceKey<Level> levelKey(Key dimension) {
        return ResourceKey.create(Registries.DIMENSION, rl(dimension));
    }

    public static Location location(Level level, Vec3 pos) {
        return new Location(dimension(level), pos.x, pos.y, pos.z);
    }

    public static BlockPos blockPos(Location l) {
        return BlockPos.containing(l.x(), l.y(), l.z());
    }
}
