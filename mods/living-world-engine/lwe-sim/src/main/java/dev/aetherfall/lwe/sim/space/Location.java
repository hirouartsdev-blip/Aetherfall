package dev.aetherfall.lwe.sim.space;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

/** Posição num mundo (dimensão + coordenadas de bloco em ponto flutuante). */
public record Location(Key dimension, double x, double y, double z) {
    public static final Key OVERWORLD = Key.of("minecraft", "overworld");
    public static final Codec<Location> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("dim").forGetter(Location::dimension),
            Codec.DOUBLE.fieldOf("x").forGetter(Location::x),
            Codec.DOUBLE.fieldOf("y").forGetter(Location::y),
            Codec.DOUBLE.fieldOf("z").forGetter(Location::z)
    ).apply(i, Location::new));

    public int chunkX() {
        return Math.floorDiv((int) Math.floor(x), 16);
    }

    public int chunkZ() {
        return Math.floorDiv((int) Math.floor(z), 16);
    }

    /** Chave de chunk no mesmo formato do ChunkPos.asLong do Minecraft. */
    public long chunkKey() {
        return chunkKey(chunkX(), chunkZ());
    }

    public static long chunkKey(int cx, int cz) {
        return (long) cx & 0xFFFFFFFFL | ((long) cz & 0xFFFFFFFFL) << 32;
    }

    /** Distância horizontal; infinita entre dimensões diferentes. */
    public double horizontalDistance(Location o) {
        if (!dimension.equals(o.dimension)) return Double.POSITIVE_INFINITY;
        double dx = x - o.x, dz = z - o.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    public double distanceSqr(Location o) {
        if (!dimension.equals(o.dimension)) return Double.POSITIVE_INFINITY;
        double dx = x - o.x, dy = y - o.y, dz = z - o.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
