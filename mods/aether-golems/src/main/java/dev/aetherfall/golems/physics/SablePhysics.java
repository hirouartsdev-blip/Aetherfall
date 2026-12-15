package dev.aetherfall.golems.physics;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Único ponto do mod que fala com o Sable. Tudo o que o golem faz com física passa por aqui:
 * criar corpos de blocos (sub-levels), colocar e tirar blocos deles, ler a pose e empurrá-los.
 * <p>
 * Os empurrões são calculados no tick do servidor e aplicados uma vez no próximo tick de física
 * ({@link ForgeSablePrePhysicsTickEvent}), como variação de velocidade linear e angular (blocos/s e rad/s).
 */
public final class SablePhysics {
    private SablePhysics() {}

    private record Impulse(Vector3d linear, Vector3d angular) {}

    private static final Map<ResourceKey<Level>, Map<UUID, Impulse>> PENDING = new HashMap<>();

    /** Velocidade que um músculo quer para a parte, com o limite de quanto pode mudar por tick. */
    private record Drive(Vector3d linear, double maxLinear, Vector3d angular, double maxAngular) {}

    private static final Map<ResourceKey<Level>, Map<UUID, Drive>> DRIVES = new HashMap<>();

    // ---------------------------------------------------------------- consulta

    public static @Nullable ServerSubLevel get(ServerLevel level, @Nullable UUID id) {
        if (id == null) return null;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return null;
        return container.getSubLevel(id) instanceof ServerSubLevel s ? s : null;
    }

    public static Pose3dc pose(ServerSubLevel sub) {
        return sub.logicalPose();
    }

    public static Pose3dc lastPose(ServerSubLevel sub) {
        return sub.lastPose();
    }

    /** Ponto do plot (coordenadas absolutas do plot) do centro do bloco no deslocamento {@code offset} do bloco âncora. */
    public static Vector3d plotPoint(ServerSubLevel sub, BlockPos offset) {
        BlockPos c = sub.getPlot().getCenterBlock();
        return new Vector3d(c.getX() + offset.getX() + 0.5, c.getY() + offset.getY() + 0.5, c.getZ() + offset.getZ() + 0.5);
    }

    /** Posição no mundo do centro do bloco no deslocamento {@code offset} do âncora. */
    public static Vector3d worldPoint(ServerSubLevel sub, BlockPos offset) {
        return sub.logicalPose().transformPosition(plotPoint(sub, offset), new Vector3d());
    }

    /** Como {@link #worldPoint(ServerSubLevel, BlockPos)}, para um ponto quebrado (em blocos, a partir do centro do âncora). */
    public static Vector3d worldPoint(ServerSubLevel sub, Vector3d offset) {
        BlockPos c = sub.getPlot().getCenterBlock();
        Vector3d p = new Vector3d(c.getX() + offset.x + 0.5, c.getY() + offset.y + 0.5, c.getZ() + offset.z + 0.5);
        return sub.logicalPose().transformPosition(p, new Vector3d());
    }

    public static boolean isInPlotGrid(Level level, BlockPos pos) {
        return SableCompanion.INSTANCE.isInPlotGrid(level, pos);
    }

    // ---------------------------------------------------------------- criação e blocos

    /**
     * Cria um corpo físico com um único bloco, no lugar do bloco {@code worldPos} do mundo.
     * O bloco fica no deslocamento (0,0,0) do âncora do plot. Não mexe no bloco do mundo.
     */
    public static @Nullable UUID spawnBlockBody(ServerLevel level, BlockPos worldPos, BlockState state) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return null;

        Pose3d pose = new Pose3d();
        pose.position().set(worldPos.getX() + 0.5, worldPos.getY() + 0.5, worldPos.getZ() + 0.5);
        ServerSubLevel sub = (ServerSubLevel) container.allocateNewSubLevel(pose);
        LevelPlot plot = sub.getPlot();
        plot.newEmptyChunk(plot.getCenterChunk());
        plot.getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, state, 3);

        BlockPos anchor = plot.getCenterBlock();
        Vector3dc com = sub.getMassTracker().getCenterOfMass();
        Vector3d position = new Vector3d(worldPos.getX(), worldPos.getY(), worldPos.getZ());
        if (com != null) {
            position.add(com.x() - anchor.getX(), com.y() - anchor.getY(), com.z() - anchor.getZ());
        } else {
            sub.logicalPose().rotationPoint().set(anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5);
            position.add(0.5, 0.5, 0.5);
        }
        sub.logicalPose().position().set(position);
        container.physicsSystem().getPipeline().teleport(sub, sub.logicalPose().position(), sub.logicalPose().orientation());
        sub.updateLastPose();
        return sub.getUniqueId();
    }

    /** Garante que o chunk do plot que contém {@code offset} existe. Devolve o chunk (para quem quiser lembrar). */
    public static ChunkPos ensureChunk(ServerSubLevel sub, BlockPos offset, java.util.Set<Long> knownChunks) {
        LevelPlot plot = sub.getPlot();
        ChunkPos chunk = new ChunkPos(plot.getCenterBlock().offset(offset));
        if (knownChunks.isEmpty()) knownChunks.add(plot.getCenterChunk().toLong());
        if (knownChunks.add(chunk.toLong())) {
            plot.newEmptyChunk(chunk);
        }
        return chunk;
    }

    public static void setBlock(ServerSubLevel sub, BlockPos offset, BlockState state, java.util.Set<Long> knownChunks) {
        ensureChunk(sub, offset, knownChunks);
        sub.getPlot().getEmbeddedLevelAccessor().setBlock(offset, state, 3);
    }

    public static void removeBlock(ServerSubLevel sub, BlockPos offset) {
        sub.getPlot().getEmbeddedLevelAccessor().setBlock(offset, Blocks.AIR.defaultBlockState(), 3);
    }

    public static BlockState getBlock(ServerSubLevel sub, BlockPos offset) {
        return sub.getPlot().getEmbeddedLevelAccessor().getBlockState(offset);
    }

    /**
     * Tira o corpo do mundo NA HORA.
     * <p>
     * Só marcar ({@code markRemoved}) deixa a sub-level registrada até o próximo tick do Sable; se o servidor salvar
     * nesse meio-tempo, o Sable tenta salvar um corpo que já saiu da física e o servidor cai
     * ("Body has been removed"). Por isso, além de marcar, retira a sub-level do contêiner aqui mesmo.
     */
    public static void remove(ServerSubLevel sub) {
        sub.markRemoved();
        ServerLevel level = sub.getLevel();
        if (level == null) return;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        Map<UUID, Impulse> pending = PENDING.get(level.dimension());
        if (pending != null) pending.remove(sub.getUniqueId());
        Map<UUID, Drive> drives = DRIVES.get(level.dimension());
        if (drives != null) drives.remove(sub.getUniqueId());
        try {
            if (container.getSubLevel(sub.getUniqueId()) == sub) container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
        } catch (RuntimeException e) {
            dev.aetherfall.golems.AetherGolems.LOGGER.warn("Não deu para retirar a sub-level {} agora; o Sable retira no próximo tick", sub, e);
        }
    }

    /**
     * Rede de segurança: no fim de cada tick do mundo, retira as sub-levels que ficaram marcadas como removidas
     * (pelo mod ou pelo próprio Sable, por exemplo quando o último bloco de uma parte quebra), antes de qualquer
     * salvamento automático.
     */
    @SubscribeEvent
    public static void onLevelTickEnd(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) sweepRemoved(level);
    }

    private static void sweepRemoved(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        List<ServerSubLevel> removed = null;
        for (ServerSubLevel s : container.getAllSubLevels()) {
            if (!s.isRemoved()) continue;
            if (removed == null) removed = new ArrayList<>();
            removed.add(s);
        }
        if (removed == null) return;
        for (ServerSubLevel s : removed) {
            try {
                if (container.getSubLevel(s.getUniqueId()) == s) container.removeSubLevel(s, SubLevelRemovalReason.REMOVED);
            } catch (RuntimeException e) {
                dev.aetherfall.golems.AetherGolems.LOGGER.warn("Falha ao retirar a sub-level removida {}", s, e);
            }
        }
    }

    /** Antes de salvar o mundo, a mesma limpeza (o salvamento pode vir de /save-all, fora do tick). */
    @SubscribeEvent
    public static void onLevelSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level) sweepRemoved(level);
    }

    public static void teleport(ServerLevel level, ServerSubLevel sub, Vector3dc position) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        sub.logicalPose().position().set(position);
        container.physicsSystem().getPipeline().teleport(sub, sub.logicalPose().position(), sub.logicalPose().orientation());
        sub.updateLastPose();
    }

    public static void teleport(ServerLevel level, ServerSubLevel sub, Vector3dc position, org.joml.Quaterniondc orientation) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        sub.logicalPose().position().set(position);
        sub.logicalPose().orientation().set(orientation);
        container.physicsSystem().getPipeline().teleport(sub, sub.logicalPose().position(), sub.logicalPose().orientation());
        sub.updateLastPose();
    }

    /**
     * Liga dois corpos com uma junta "solta" (não prende nada) só para desligar a colisão entre eles:
     * as partes do mesmo golem passam umas pelas outras em vez de se enroscar.
     */
    public static @Nullable dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle noContact(ServerLevel level, ServerSubLevel a, ServerSubLevel b) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || a.isRemoved() || b.isRemoved()) return null;
        try {
            var h = container.physicsSystem().getPipeline().addConstraint(a, b,
                    new dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration(
                            plotPoint(a, BlockPos.ZERO), plotPoint(b, BlockPos.ZERO), new org.joml.Quaterniond()));
            if (h != null) h.setContactsEnabled(false);
            return h;
        } catch (RuntimeException e) {
            dev.aetherfall.golems.AetherGolems.LOGGER.debug("Junta sem contato falhou", e);
            return null;
        }
    }

    // ---------------------------------------------------------------- movimento

    /** Velocidade linear aproximada do centro de massa, em blocos/s (diferença entre as poses de dois ticks). */
    public static Vector3d linearVelocity(ServerSubLevel sub) {
        return new Vector3d(sub.logicalPose().position()).sub(sub.lastPose().position()).mul(20.0);
    }

    /** Velocidade angular aproximada no espaço do mundo, em rad/s. */
    public static Vector3d angularVelocity(ServerSubLevel sub) {
        var delta = new org.joml.Quaterniond(sub.logicalPose().orientation())
                .mul(new org.joml.Quaterniond(sub.lastPose().orientation()).conjugate());
        return GolemMath.toRotationVector(delta).mul(20.0);
    }

    /** Agenda uma variação de velocidade para o próximo tick de física (soma com o que já estiver agendado). */
    public static void push(ServerLevel level, ServerSubLevel sub, Vector3dc dLinear, Vector3dc dAngular) {
        Map<UUID, Impulse> map = PENDING.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        Impulse imp = map.computeIfAbsent(sub.getUniqueId(), k -> new Impulse(new Vector3d(), new Vector3d()));
        imp.linear.add(dLinear);
        imp.angular.add(dAngular);
    }

    /**
     * Músculo: pede que a parte chegue à velocidade {@code linear}/{@code angular} (blocos/s, rad/s), mudando no máximo
     * {@code maxLinear}/{@code maxAngular} por tick. A diferença é calculada no tick de física com a velocidade REAL do
     * corpo (e não estimada pela pose), então uma parte que levou um tranco forte é freada em vez de acelerada.
     */
    public static void drive(ServerLevel level, ServerSubLevel sub, Vector3dc linear, double maxLinear, Vector3dc angular, double maxAngular) {
        DRIVES.computeIfAbsent(level.dimension(), k -> new HashMap<>())
                .put(sub.getUniqueId(), new Drive(new Vector3d(linear), maxLinear, new Vector3d(angular), maxAngular));
    }

    @SubscribeEvent
    public static void onPrePhysics(ForgeSablePrePhysicsTickEvent event) {
        SubLevelPhysicsSystem physics = event.getPhysicsSystem();
        ServerLevel level = physics.getLevel();
        Map<UUID, Impulse> map = PENDING.get(level.dimension());
        Map<UUID, Drive> drives = DRIVES.get(level.dimension());
        boolean noImpulses = map == null || map.isEmpty(), noDrives = drives == null || drives.isEmpty();
        if (noImpulses && noDrives) return;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return;

        if (!noDrives) {
            for (var entry : drives.entrySet()) {
                if (!(container.getSubLevel(entry.getKey()) instanceof ServerSubLevel sub) || sub.isRemoved()) continue;
                RigidBodyHandle handle = physics.getPhysicsHandle(sub);
                if (handle == null || !handle.isValid()) continue;
                Drive d = entry.getValue();
                Vector3d dv = GolemMath.clampLength(new Vector3d(d.linear).sub(handle.getLinearVelocity(new Vector3d())), d.maxLinear);
                Vector3d dw = GolemMath.clampLength(new Vector3d(d.angular).sub(handle.getAngularVelocity(new Vector3d())), d.maxAngular);
                if (dv.isFinite() && dw.isFinite()) handle.addLinearAndAngularVelocity(dv, dw);
            }
            drives.clear();
        }
        if (!noImpulses) {
            for (var entry : map.entrySet()) {
                if (!(container.getSubLevel(entry.getKey()) instanceof ServerSubLevel sub) || sub.isRemoved()) continue;
                RigidBodyHandle handle = physics.getPhysicsHandle(sub);
                if (handle == null || !handle.isValid()) continue;
                handle.addLinearAndAngularVelocity(entry.getValue().linear, entry.getValue().angular);
            }
            map.clear();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING.clear();
        DRIVES.clear();
    }
}
