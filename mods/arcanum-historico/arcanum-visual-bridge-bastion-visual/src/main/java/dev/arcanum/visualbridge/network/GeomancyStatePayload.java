package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/** Geometry and timings authored by the server, shared by visible warning and attack volumes. */
public record GeomancyStatePayload(ResourceLocation dimension, long actionId, int kind, long born,
                                   int warning, int interval, float radius, float terminalRadius,
                                   float height, List<Vec3> points, boolean active) implements CustomPacketPayload {
    public GeomancyStatePayload { points = List.copyOf(points); }
    public static final int FRACTURE = 0, SPIRES = 1;
    public static final Type<GeomancyStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            ArcanumVisualBridge.MOD_ID, "geomancy_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GeomancyStatePayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeResourceLocation(value.dimension()); buf.writeLong(value.actionId());
                buf.writeVarInt(value.kind()); buf.writeLong(value.born()); buf.writeVarInt(value.warning());
                buf.writeVarInt(value.interval()); buf.writeFloat(value.radius()); buf.writeFloat(value.terminalRadius());
                buf.writeFloat(value.height()); buf.writeBoolean(value.active()); buf.writeVarInt(value.points().size());
                for (Vec3 p : value.points()) { buf.writeDouble(p.x); buf.writeDouble(p.y); buf.writeDouble(p.z); }
            }, buf -> {
                var dimension = buf.readResourceLocation(); long id = buf.readLong(); int kind = buf.readVarInt();
                long born = buf.readLong(); int warn = buf.readVarInt(), interval = buf.readVarInt();
                float radius = buf.readFloat(), terminal = buf.readFloat(), height = buf.readFloat();
                boolean active = buf.readBoolean(); int count = buf.readVarInt();
                if (count < 0 || count > 24) throw new IllegalArgumentException("Invalid geomancy point count");
                List<Vec3> points = new ArrayList<>(count);
                for (int i = 0; i < count; i++) points.add(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
                return new GeomancyStatePayload(dimension, id, kind, born, warn, interval, radius, terminal, height, points, active);
            });
    @Override public Type<GeomancyStatePayload> type() { return TYPE; }
}
