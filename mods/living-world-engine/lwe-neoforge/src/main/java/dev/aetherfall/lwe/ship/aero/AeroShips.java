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
import java.util.List;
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
    @Nullable private static ShipsData data;

    private AeroShips() {}

    /** Carrega as naves salvas do mundo (chamado quando o servidor inicia). */
    public static void start(net.minecraft.server.MinecraftServer server) {
        data = server.overworld().getDataStorage().computeIfAbsent(ShipsData.factory(), ShipsData.NAME);
        LivingWorld.LOG.info("Living World: {} naves conhecidas", data.ships.size());
    }

    public static void clear() {
        data = null;
    }

    static void dirty() {
        if (data != null) data.setDirty();
    }

    public static List<AeroShip> all() {
        return data == null ? List.of() : new ArrayList<>(data.ships);
    }

    public static Optional<AeroShip> get(int id) {
        if (data == null) return Optional.empty();
        for (AeroShip s : data.ships) if (s.id == id) return Optional.of(s);
        return Optional.empty();
    }

    /** Coloca o modelo, monta como nave do Sable e guarda onde ficaram os controles. */
    public static AeroShip spawn(ServerLevel level, String template, BlockPos at, Rotation rotation) throws ShipException {
        // Ajustes do modelo (data/livingworld/ship_layouts/<modelo>.json): variante de outro modelo, cores trocadas,
        // blocos retirados e canhões postos. O arquivo do modelo nunca é alterado.
        ShipLayout layout = ShipLayout.load(level.getServer(), template);
        String blocksOf = layout.base() != null ? layout.base() : template;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "ships/" + blocksOf);
        StructureTemplate t = level.getStructureManager().get(id).orElseThrow(() -> new ShipException("modelo de nave desconhecido: " + template));
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation).setIgnoreEntities(true);
        BoundingBox box = t.getBoundingBox(settings, at);
        if (!level.isLoaded(new BlockPos(box.minX(), box.minY(), box.minZ())) || !level.isLoaded(new BlockPos(box.maxX(), box.maxY(), box.maxZ())))
            throw new ShipException("a área da nave não está carregada");
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (!level.getBlockState(p).isAir()) throw new ShipException("o espaço da nave não está vazio em " + p.toShortString());
        t.placeInWorld(level, at, at, settings, level.random, Block.UPDATE_CLIENTS);
        if (!layout.recolor().isEmpty()) {
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                BlockState st = level.getBlockState(p);
                ResourceLocation to = layout.recolor().get(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()));
                if (to == null) continue;
                Block nb = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(to);
                if (nb == net.minecraft.world.level.block.Blocks.AIR) continue;
                level.setBlock(p, nb.withPropertiesOf(st), Block.UPDATE_CLIENTS);
            }
        }
        for (BlockPos rel : layout.remove())
            level.setBlock(StructureTemplate.calculateRelativePosition(settings, rel).offset(at), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        List<BlockPos> cannonWorld = new ArrayList<>();
        for (ShipLayout.Mount m : layout.cannons()) {
            BlockPos w = StructureTemplate.calculateRelativePosition(settings, m.pos()).offset(at);
            level.setBlock(w, dev.aetherfall.lwe.block.LweBlocks.CANNON.get().defaultBlockState()
                    .setValue(dev.aetherfall.lwe.block.CannonBlock.FACING, rotation.rotate(m.facing())), Block.UPDATE_CLIENTS);
            cannonWorld.add(w);
        }

        BlockPos helm = find(level, box, s -> is(s, "simulated:steering_wheel"));
        if (helm == null) throw new ShipException("modelo sem timão");
        BlockPos throttle = find(level, box, s -> is(s, "simulated:throttle_lever"));
        BlockPos engine = find(level, box, s -> path(s).endsWith("portable_engine"));
        BlockPos burner = find(level, box, s -> path(s).endsWith("burner"));
        BlockPos lever = null;
        BlockPos gearshift = find(level, box, s -> is(s, "simulated:directional_gearshift"));
        if (gearshift != null) lever = find(level, new BoundingBox(gearshift).inflatedBy(1), s -> s.getBlock() instanceof LeverBlock);

        List<BlockPos> deckSpots = deckSpots(level, box, helm);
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
        if (data == null) throw new ShipException("servidor ainda iniciando");
        var pose = sub.logicalPose();
        // Posto do capitão: o lado para onde o timão está virado (onde um jogador fica para girá-lo).
        BlockPos postWorld = helm;
        BlockState helmState = level.getBlockState(helm);
        if (helmState.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING))
            postWorld = helm.relative(helmState.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING));
        List<BlockPos> deck = new ArrayList<>();
        for (BlockPos d : deckSpots) deck.add(toPlot(pose, d));
        AeroShip ship = new AeroShip(data.nextId++, template, toPlot(pose, helm), toPlot(pose, postWorld), toPlot(pose, throttle),
                toPlot(pose, lever), toPlot(pose, engine), toPlot(pose, burner), deck);
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos b : blocks) {
            BlockPos q = toPlot(pose, b);
            x0 = Math.min(x0, q.getX()); y0 = Math.min(y0, q.getY()); z0 = Math.min(z0, q.getZ());
            x1 = Math.max(x1, q.getX()); y1 = Math.max(y1, q.getY()); z1 = Math.max(z1, q.getZ());
        }
        // Projeto para o reparo: o que está no plot logo depois de montar. As velas das hélices ficam de fora:
        // quando a hélice gira, o Create as transforma numa peça giratória e elas somem do plot sem estarem quebradas.
        for (BlockPos b : blocks) {
            BlockPos q = toPlot(pose, b);
            BlockState st = level.getBlockState(q);
            // Velas (e lã, que o Create também usa como vela) viram peça giratória quando a hélice gira.
            if (st.isAir() || path(st).contains("sail") || path(st).endsWith("_wool")) continue;
            ship.designPos.add(q);
            ship.designState.add(st);
            BlockEntity be = level.getBlockEntity(q);
            if (be != null) ship.designData.put(q, be.saveWithoutMetadata(level.registryAccess()));
        }
        for (BlockPos w : cannonWorld) {
            // A direção da boca no plot: o Sable monta sem girar, então é a mesma do bloco no mundo.
            BlockState cs = level.getBlockState(toPlot(pose, w));
            net.minecraft.core.Direction f = cs.hasProperty(dev.aetherfall.lwe.block.CannonBlock.FACING)
                    ? cs.getValue(dev.aetherfall.lwe.block.CannonBlock.FACING) : null;
            if (f != null) ship.cannons.add(new AeroShip.Cannon(toPlot(pose, w), f));
            else LivingWorld.LOG.warn("Living World: canhão da nave {} não apareceu no plot em {}", ship.id, toPlot(pose, w));
        }
        if (layout.lookout() != null)
            ship.lookout = toPlot(pose, StructureTemplate.calculateRelativePosition(settings, layout.lookout()).offset(at));
        ship.bowRot = rotation.ordinal();
        ship.min = new BlockPos(x0, y0, z0);
        ship.max = new BlockPos(x1, y1, z1);
        sub.setName("LWE nave " + ship.id + " (" + template + ")");
        if (!(level.getBlockEntity(ship.helm) instanceof SteeringWheelBlockEntity))
            throw new ShipException("montou, mas o timão não apareceu onde o Sable diz (" + ship.helm.toShortString() + ")");
        data.ships.add(ship);
        data.setDirty();
        LivingWorld.LOG.info("Living World: nave {} ({}) montada; timão no plot em {}", ship.id, template, ship.helm);
        return ship;
    }

    /** Lugares de pé no convés (ar com ar em cima e chão firme embaixo), dos mais perto do timão. */
    private static List<BlockPos> deckSpots(ServerLevel level, BoundingBox box, BlockPos helm) {
        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY() + 1, box.minZ(), box.maxX(), box.maxY() - 1, box.maxZ())) {
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) continue;
            BlockState below = level.getBlockState(p.below());
            if (!below.isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
            // Só o piso do convés (mesma altura do timão): nada de ficar em cima de barris e caixas.
            if (p.getY() != helm.getY()) continue;
            spots.add(p.immutable());
        }
        spots.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(helm)));
        if (spots.size() <= 12) return spots;
        // Espalhados pelo convés inteiro, não amontoados perto do timão.
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < 12; i++) out.add(spots.get(i * spots.size() / 12));
        return out;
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

    private static String ns(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace();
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

    /** Proa: para onde a nave aponta (graus, como o yaw do Minecraft), contando o giro da montagem. */
    public static double yaw(SubLevelAccess b, AeroShip ship) {
        Quaterniondc q = b.logicalPose().orientation();
        Vec3 bow = ship.bowLocal();
        Vector3d fwd = q.transform(new Vector3d(bow.x, bow.y, bow.z));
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

    /** Tripulação e comandos de teste (o timão precisa ser "segurado" de novo a cada poucos ticks). */
    public static void tick(net.minecraft.server.MinecraftServer server) {
        ShipCamera.tick(server);
        if (data == null || data.ships.isEmpty()) return;
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        for (AeroShip s : data.ships) {
            if (!level.isLoaded(s.helm)) {
                ShipCrew.unloaded(s);
                continue;
            }
            if (s.state == AeroShip.State.LOST) {
                if ((now + s.id) % 5 == 0) ShipWreck.tick(level, s, now);
                continue;
            }
            if (s.state == AeroShip.State.WRECKED) continue;
            if (s.state == AeroShip.State.CREWED) ShipRope.tick(level, s, now);
            if (!Float.isNaN(s.manualHelm)) helm(level, s, s.manualHelm);
            else if ((now + s.id) % 5 == 0) ShipCrew.tick(level, s, now);
        }
    }

    public static final class ShipException extends Exception {
        public ShipException(String msg) {
            super(msg);
        }
    }
}
