package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.physics.SablePhysics;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Sentar num banco (Create ou qualquer bloco "seat") colocado no corpo de um golem.
 * <p>
 * O bloco do golem mora no plot do Sable, longe do mundo; o assento de verdade é um suporte invisível no mundo
 * que acompanha o bloco a cada tick. Agachar desce, como em qualquer montaria.
 */
public final class GolemSeats {
    private GolemSeats() {}

    private static final String TAG = "aethergolems_seat";

    private record Seat(UUID subLevel, BlockPos offset) {}

    private static final Map<UUID, Seat> SEATS = new HashMap<>();

    private static boolean isSeat(BlockState s) {
        String path = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return path.contains("seat") || path.contains("chair") || path.contains("bench") || path.contains("stool");
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Player player = event.getEntity();
        BlockPos pos = event.getPos();
        if (player.isShiftKeyDown() || player.isPassenger() || !SablePhysics.isInPlotGrid(level, pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!isSeat(state)) return;
        ServerSubLevel sub = subAt(level, pos);
        if (sub == null) return;
        BlockPos offset = pos.subtract(sub.getPlot().getCenterBlock());
        for (Seat s : SEATS.values()) if (s.subLevel.equals(sub.getUniqueId()) && s.offset.equals(offset)) return; // ocupado

        ArmorStand stand = EntityType.ARMOR_STAND.create(level);
        if (stand == null) return;
        CompoundTag t = stand.saveWithoutId(new CompoundTag());
        t.putBoolean("Marker", true);
        t.putBoolean("Invisible", true);
        t.putBoolean("NoGravity", true);
        t.putBoolean("Invulnerable", true);
        stand.load(t);
        stand.addTag(TAG);
        Vector3d w = seatPoint(sub, offset);
        stand.moveTo(w.x, w.y, w.z, player.getYRot(), 0);
        level.addFreshEntity(stand);
        if (!player.startRiding(stand, true)) { stand.discard(); return; }
        SEATS.put(stand.getUUID(), new Seat(sub.getUniqueId(), offset));
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || SEATS.isEmpty()) return;
        Iterator<Map.Entry<UUID, Seat>> it = SEATS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Seat> e = it.next();
            Entity stand = level.getEntity(e.getKey());
            if (stand == null) continue; // outra dimensão
            ServerSubLevel sub = SablePhysics.get(level, e.getValue().subLevel);
            boolean blockGone = sub == null || !isSeat(SablePhysics.getBlock(sub, e.getValue().offset));
            if (stand.getPassengers().isEmpty() || blockGone) {
                stand.ejectPassengers();
                stand.discard();
                it.remove();
                continue;
            }
            Vector3d w = seatPoint(sub, e.getValue().offset);
            stand.teleportTo(w.x, w.y, w.z);
        }
    }

    /** Suportes que ficaram salvos no mundo (servidor caiu com alguém sentado) somem ao carregar. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof ArmorStand a && a.getTags().contains(TAG)) event.setCanceled(true);
    }

    /** Onde a pessoa senta: em cima do meio do bloco do banco, no mundo. */
    private static Vector3d seatPoint(ServerSubLevel sub, BlockPos offset) {
        Vector3d c = SablePhysics.worldPoint(sub, offset);
        return c.add(0, -0.2, 0);
    }

    /** A sub-level (parte de golem ou outra) cujo plot contém {@code pos}. */
    private static ServerSubLevel subAt(ServerLevel level, BlockPos pos) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return null;
        ServerSubLevel best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerSubLevel s : container.getAllSubLevels()) {
            if (s.isRemoved()) continue;
            BlockPos c = s.getPlot().getCenterBlock();
            if (Math.abs(c.getX() - pos.getX()) > 256 || Math.abs(c.getZ() - pos.getZ()) > 256) continue; // outro plot
            double d = c.distSqr(pos);
            if (d < bestD && !SablePhysics.getBlock(s, pos.subtract(s.getPlot().getCenterBlock())).isAir()) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }
}
