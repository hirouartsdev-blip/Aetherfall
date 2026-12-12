package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Naves físicas do Create Aeronautics: montar a partir dos modelos aprovados, achar os controles e mexer
 * neles pelo servidor, do mesmo jeito que o pacote do jogador faz (timão: ângulo-alvo e "segurar";
 * alavanca de aceleração: sinal 0–15; alavanca comum do câmbio: liga/desliga a hélice).
 *
 * <p>Nada aqui empurra a nave: quem a move é a física do Sable com as peças do Aeronautics.
 */
public final class AeroShips {
    private static final Map<Integer, AeroShip> SHIPS = new LinkedHashMap<>();
    private static int nextId = 1;

    private AeroShips() {}

    public static List<AeroShip> all() {
        return new ArrayList<>(SHIPS.values());
    }

    public static Optional<AeroShip> get(int id) {
        return Optional.ofNullable(SHIPS.get(id));
    }

    public static void clear() {
        SHIPS.clear();
        nextId = 1;
    }

    /** Coloca o modelo, monta como nave do Sable e guarda onde ficaram os controles. */
    public static AeroShip spawn(ServerLevel level, String template, BlockPos at, Rotation rotation) throws ShipException {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "ships/" + template);
        StructureTemplate t = level.getStructureManager().get(id).orElseThrow(() -> new ShipException("modelo de nave desconhecido: " + id));
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation).setIgnoreEntities(true);
        BoundingBox box = t.getBoundingBox(settings, at);
        if (!level.isLoaded(new BlockPos(box.minX(), box.minY(), box.minZ())) || !level.isLoaded(new BlockPos(box.maxX(), box.maxY(), box.maxZ())))
            throw new ShipException("a área da nave não está carregada");
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (!level.getBlockState(p).isAir()) throw new ShipException("o espaço da nave não está vazio em " + p.toShortString());
        t.placeInWorld(level, at, at, settings, level.random, Block.UPDATE_CLIENTS);

        BlockPos helm = find(level, box, s -> is(s, "simulated:steering_wheel"));
        if (helm == null) throw new ShipException("modelo sem timão");
        BlockPos throttle = find(level, box, s -> is(s, "simulated:throttle_lever"));
        BlockPos engine = find(level, box, s -> path(s).endsWith("portable_engine"));
        BlockPos burner = find(level, box, s -> path(s).endsWith("burner"));
        BlockPos lever = null;
        BlockPos gearshift = find(level, box, s -> is(s, "simulated:directional_gearshift"));
        if (gearshift != null) lever = find(level, new BoundingBox(gearshift).inflatedBy(1), s -> s.getBlock() instanceof LeverBlock);

        // Os modelos aprovados não trazem cola do Create (foram feitos como estrutura parada), então a busca
        // de blocos colados do Create pegaria só o timão. A nave é exatamente o modelo: todos os blocos dele.
        List<BlockPos> blocks = new ArrayList<>();
        blocks.add(helm); // o primeiro bloco é a origem da nave no Sable
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (!p.equals(helm) && !level.getBlockState(p).isAir()) blocks.add(p.immutable());
        ServerSubLevel sub;
        try {
            sub = SubLevelAssemblyHelper.assembleBlocks(level, helm, blocks, BoundingBox3i.from(blocks));
        } catch (RuntimeException e) {
            throw new ShipException("o Sable recusou montar: " + e.getMessage());
        }
        if (sub == null) throw new ShipException("o Sable não montou a nave");
        var pose = sub.logicalPose();
        AeroShip ship = new AeroShip(nextId++, template, toPlot(pose, helm), toPlot(pose, throttle), toPlot(pose, lever),
                toPlot(pose, engine), toPlot(pose, burner));
        sub.setName("LWE nave " + ship.id + " (" + template + ")");
        if (!(level.getBlockEntity(ship.helm) instanceof SteeringWheelBlockEntity))
            throw new ShipException("montou, mas o timão não apareceu onde o Sable diz (" + ship.helm.toShortString() + ")");
        SHIPS.put(ship.id, ship);
        LivingWorld.LOG.info("Living World: nave {} ({}) montada; timão no plot em {}", ship.id, template, ship.helm);
        return ship;
    }

    @Nullable
    private static BlockPos toPlot(dev.ryanhcode.sable.companion.math.Pose3dc pose, @Nullable BlockPos world) {
        if (world == null) return null;
        return BlockPos.containing(pose.transformPositionInverse(Vec3.atCenterOf(world)));
    }

    @Nullable
    private static BlockPos find(ServerLevel level, BoundingBox box, Predicate<BlockState> what) {
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (what.test(level.getBlockState(p))) return p.immutable();
        return null;
    }

    private static boolean is(BlockState s, String id) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals(id);
    }

    private static String path(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    // ------------------------------------------------------------------ estado no mundo

    /** A nave no Sable (vazio se foi desmontada, destruída ou está descarregada). */
    public static Optional<SubLevelAccess> body(ServerLevel level, AeroShip ship) {
        if (!level.isLoaded(ship.helm)) return Optional.empty();
        return Optional.ofNullable(SableCompanion.INSTANCE.getContaining(level, ship.helm));
    }

    /** Posição de um bloco da nave no mundo (para alguém ficar de pé na frente do timão). */
    public static Optional<Vec3> worldPos(ServerLevel level, AeroShip ship, BlockPos plot) {
        return body(level, ship).map(b -> b.logicalPose().transformPosition(Vec3.atCenterOf(plot)));
    }

    /** Proa: para onde a nave aponta (graus, como o yaw do Minecraft). */
    public static double yaw(SubLevelAccess b) {
        Quaterniondc q = b.logicalPose().orientation();
        Vector3d fwd = q.transform(new Vector3d(1, 0, 0));
        return Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
    }

    public static Vec3 velocity(SubLevelAccess b) {
        if (b instanceof ServerSubLevel s) return new Vec3(s.latestLinearVelocity.x, s.latestLinearVelocity.y, s.latestLinearVelocity.z);
        return Vec3.ZERO;
    }

    // ------------------------------------------------------------------ controles

    /** Gira o timão até {@code degrees} (limitado ao curso do próprio timão) e o segura. */
    public static boolean helm(ServerLevel level, AeroShip ship, float degrees) {
        if (!(level.getBlockEntity(ship.helm) instanceof SteeringWheelBlockEntity w)) return false;
        float limit = w.angleInput.getValue();
        w.targetAngleToUpdate = Math.max(-limit, Math.min(limit, degrees));
        w.startHolding();
        return true;
    }

    /** Solta o timão: sem ninguém segurando, ele para de mandar comando. */
    public static void releaseHelm(ServerLevel level, AeroShip ship) {
        if (level.getBlockEntity(ship.helm) instanceof SteeringWheelBlockEntity w) w.stopHolding();
    }

    public static boolean throttle(ServerLevel level, AeroShip ship, int signal) {
        if (ship.throttle == null || !(level.getBlockEntity(ship.throttle) instanceof ThrottleLeverBlockEntity t)) return false;
        t.setSignal(Math.max(0, Math.min(15, signal)));
        return true;
    }

    public static int throttle(ServerLevel level, AeroShip ship) {
        return ship.throttle != null && level.getBlockEntity(ship.throttle) instanceof ThrottleLeverBlockEntity t ? t.getState() : -1;
    }

    /** Alavanca do câmbio da hélice: liga ou desliga. */
    public static boolean engineLever(ServerLevel level, AeroShip ship, boolean on) {
        if (ship.engineLever == null) return false;
        BlockState s = level.getBlockState(ship.engineLever);
        if (!(s.getBlock() instanceof LeverBlock lever)) return false;
        if (s.getValue(LeverBlock.POWERED) != on) lever.pull(s, level, ship.engineLever, null);
        return true;
    }

    @Nullable
    public static Boolean engineLever(ServerLevel level, AeroShip ship) {
        if (ship.engineLever == null) return null;
        BlockState s = level.getBlockState(ship.engineLever);
        return s.getBlock() instanceof LeverBlock ? s.getValue(LeverBlock.POWERED) : null;
    }

    /** Combustível do motor portátil, em ticks. */
    public static boolean fuel(ServerLevel level, AeroShip ship, int ticks) {
        if (ship.engine == null || !(level.getBlockEntity(ship.engine) instanceof PortableEngineBlockEntity e)) return false;
        e.setCurrentBurnTime(ticks);
        e.setChanged();
        return true;
    }

    public static int fuel(ServerLevel level, AeroShip ship) {
        return ship.engine != null && level.getBlockEntity(ship.engine) instanceof PortableEngineBlockEntity e ? e.getCurrentBurnTime() : -1;
    }

    @Nullable
    public static BlockEntity blockEntity(ServerLevel level, @Nullable BlockPos plot) {
        return plot == null ? null : level.getBlockEntity(plot);
    }

    /** Comandos de teste que ficam valendo: o timão precisa ser "segurado" de novo a cada poucos ticks. */
    public static void tick(net.minecraft.server.MinecraftServer server) {
        if (SHIPS.isEmpty()) return;
        ServerLevel level = server.overworld();
        for (AeroShip s : SHIPS.values()) {
            if (!Float.isNaN(s.manualHelm) && level.isLoaded(s.helm)) helm(level, s, s.manualHelm);
        }
    }

    public static final class ShipException extends Exception {
        public ShipException(String msg) {
            super(msg);
        }
    }
}
