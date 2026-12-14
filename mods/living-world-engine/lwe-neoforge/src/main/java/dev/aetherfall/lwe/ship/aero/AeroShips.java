package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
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
import net.minecraft.util.Mth;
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

    @Nullable
    static ShipsData data() {
        return data;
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
        return spawn(level, template, at, rotation, -1);
    }

    /** {@code id} ≥ 0: a nave volta do papel com o mesmo número (o registro antigo sai da lista). */
    static AeroShip spawn(ServerLevel level, String template, BlockPos at, Rotation rotation, int reuse) throws ShipException {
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
        ShipLayout.HelmControls hc = layout.helmControls();
        java.util.function.Function<BlockPos, BlockPos> rel = p -> p == null ? null : StructureTemplate.calculateRelativePosition(settings, p).offset(at);
        BlockPos throttle = hc != null && hc.burner() != null ? rel.apply(hc.burner()) : find(level, box, s -> is(s, "simulated:throttle_lever"));
        BlockPos engine = find(level, box, s -> path(s).endsWith("portable_engine"));
        BlockPos burner = find(level, box, s -> path(s).endsWith("burner"));
        List<BlockPos> engines = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (!p.equals(engine) && path(level.getBlockState(p)).endsWith("portable_engine")) engines.add(p.immutable());
        BlockPos lever = null;
        BlockPos gearshift = find(level, box, s -> is(s, "simulated:directional_gearshift"));
        if (gearshift != null) lever = find(level, new BoundingBox(gearshift).inflatedBy(1), s -> s.getBlock() instanceof LeverBlock);

        // Num timão preso na parede ou no teto, o piso do convés não é a altura do timão: é onde o capitão fica de pé.
        BlockPos captainWorld = hc != null ? rel.apply(hc.captain()) : null;
        List<BlockPos> deckSpots = deckSpots(level, box, helm, captainWorld);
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
        if (captainWorld != null) postWorld = captainWorld;
        else if (helmState.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING))
            postWorld = helm.relative(helmState.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING));
        List<BlockPos> deck = new ArrayList<>();
        for (BlockPos d : deckSpots) deck.add(toPlot(pose, d));
        AeroShip ship = new AeroShip(reuse >= 0 ? reuse : data.nextId++, template, toPlot(pose, helm), toPlot(pose, postWorld), toPlot(pose, throttle),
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
        ship.restoreUntil = level.getGameTime() + 200;
        // Queimador no máximo desde a montagem: o balão começa a esquentar já, pelo próprio queimador da nave, e o
        // capitão regula quando assume. (Antes a nave nascia com o queimador apagado e despencava até o mar.)
        throttle(level, ship, 15);
        // Todos os motores portáteis do modelo recebem carvão juntos (o Akis tem três, o Starter dois).
        for (BlockPos p : engines) ship.extraEngines.add(toPlot(pose, p));
        if (hc != null) {
            ship.thrust = toPlot(pose, rel.apply(hc.thrust()));
            ship.reverse = toPlot(pose, rel.apply(hc.reverse()));
            ship.reverseForward = hc.reverseForward();
            ship.captainSpot = toPlot(pose, rel.apply(hc.captain()));
            if (hc.bow() != null && hc.bow().getAxis().isHorizontal()) ship.bowBase = hc.bow();
            ship.turnAssist = hc.turnAssist();
            ship.maxCrew = hc.maxCrew();
        }
        // Modelo cujo timão não vira a nave sozinho (o leme é fraco para o tamanho dela): ajuda do mod.
        if (layout.turnAssist()) ship.turnAssist = true;
        if (layout.lookout() != null)
            ship.lookout = toPlot(pose, StructureTemplate.calculateRelativePosition(settings, layout.lookout()).offset(at));
        ship.bowRot = rotation.ordinal();
        ship.min = new BlockPos(x0, y0, z0);
        ship.max = new BlockPos(x1, y1, z1);
        sub.setName("LWE nave " + ship.id + " (" + template + ")");
        if (!(level.getBlockEntity(ship.helm) instanceof SteeringWheelBlockEntity))
            throw new ShipException("montou, mas o timão não apareceu onde o Sable diz (" + ship.helm.toShortString() + ")");
        if (reuse >= 0) data.ships.removeIf(o -> o.id == reuse);
        data.ships.add(ship);
        data.setDirty();
        LivingWorld.LOG.info("Living World: nave {} ({}) montada; timão no plot em {}", ship.id, template, ship.helm);
        return ship;
    }

    /** Lugares de pé no convés (ar com ar em cima e chão firme embaixo), dos mais perto do timão. */
    private static List<BlockPos> deckSpots(ServerLevel level, BoundingBox box, BlockPos helm, @Nullable BlockPos captain) {
        int deckY = captain != null ? captain.getY() : helm.getY();
        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY() + 1, box.minZ(), box.maxX(), box.maxY() - 1, box.maxZ())) {
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) continue;
            BlockState below = level.getBlockState(p.below());
            if (!below.isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
            // Só o piso do convés (altura do timão, ou do posto do capitão): nada de ficar em cima de barris e caixas.
            if (p.getY() != deckY) continue;
            // O lugar do capitão e o que fica entre ele e o timão são só dele.
            if (captain != null && Math.abs(p.getX() - captain.getX()) + Math.abs(p.getZ() - captain.getZ()) <= 1) continue;
            if (p.getX() == helm.getX() && p.getZ() == helm.getZ()) continue;
            // Poleiro isolado (um degrau do lado de fora da amurada): sem nenhum vizinho onde se ficar de pé, é beirada.
            int around = 0;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos q = p.relative(d);
                if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir()
                        && level.getBlockState(q.below()).isFaceSturdy(level, q.below(), net.minecraft.core.Direction.UP)) around++;
            }
            if (around == 0) continue;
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
        if (!(level.getBlockEntity(ship.helm) instanceof SteeringWheelBlockEntity w)) {
            ship.helmCmd = Float.NaN; // timão arrancado: sem comando de leme (o leme assistido também para)
            return false;
        }
        float limit = w.angleInput.getValue();
        w.targetAngleToUpdate = Math.max(-limit, Math.min(limit, degrees));
        ship.helmCmd = degrees;
        w.startHolding();
        return true;
    }

    /** Solta o timão: sem ninguém segurando, ele para de mandar comando. */
    public static void releaseHelm(ServerLevel level, AeroShip ship) {
        if (level.getBlockEntity(ship.helm) instanceof SteeringWheelBlockEntity w) w.stopHolding();
        ship.helmCmd = Float.NaN;
    }

    public static boolean throttle(ServerLevel level, AeroShip ship, int signal) {
        return lever(level, ship.throttle, signal);
    }

    /**
     * Põe uma alavanca de aceleração no sinal pedido (0 a 15). Alavanca "invertida" solta o contrário do que marca,
     * então ela é posta em 15 − sinal: quem chama pensa sempre no sinal que sai.
     */
    static boolean lever(ServerLevel level, @Nullable BlockPos at, int signal) {
        if (at == null || !(level.getBlockEntity(at) instanceof ThrottleLeverBlockEntity t)) return false;
        int s = Math.max(0, Math.min(15, signal));
        t.setSignal(inverted(level.getBlockState(at)) ? 15 - s : s);
        return true;
    }

    static int lever(ServerLevel level, @Nullable BlockPos at) {
        if (at == null || !(level.getBlockEntity(at) instanceof ThrottleLeverBlockEntity t)) return -1;
        // setSignal já desfaz a inversão por dentro: com o 15 − sinal que {@link #lever(ServerLevel, BlockPos, int)}
        // manda, o estado guardado é o próprio sinal. Ler invertido de novo dava o contrário (mandava 15, lia 0).
        return t.getState();
    }

    private static boolean inverted(BlockState s) {
        for (var p : s.getProperties()) if (p.getName().equals("inverted") && s.getValue(p) instanceof Boolean b) return b;
        return false;
    }

    public static int throttle(ServerLevel level, AeroShip ship) {
        return lever(level, ship.throttle);
    }

    /** Alavanca do câmbio da hélice: liga ou desliga. */
    public static boolean engineLever(ServerLevel level, AeroShip ship, boolean on) {
        if (ship.engineLever == null) {
            // Sem alavanca de câmbio: a força da hélice vem da alavanca de aceleração "thrust" (transmissão analógica),
            // e a alavanca de ré fica sempre no "para a frente". A transmissão analógica do Simulated passa
            // 1 - (sinal + 1) / 16 da rotação e trava em 15: sinal 0 é força total, 15 é hélice parada.
            if (ship.reverse != null) {
                BlockState r = level.getBlockState(ship.reverse);
                if (r.getBlock() instanceof LeverBlock lv && r.getValue(LeverBlock.POWERED) != ship.reverseForward)
                    lv.pull(r, level, ship.reverse, null);
            }
            return lever(level, ship.thrust, on ? 0 : 15);
        }
        BlockState s = level.getBlockState(ship.engineLever);
        if (!(s.getBlock() instanceof LeverBlock lever)) return false;
        if (s.getValue(LeverBlock.POWERED) != on) lever.pull(s, level, ship.engineLever, null);
        return true;
    }

    /** A nave sabe dar ré? (Tem alavanca que inverte a hélice e a força vem da alavanca de aceleração.) */
    public static boolean canReverse(AeroShip ship) {
        return ship.reverse != null && ship.engineLever == null && ship.thrust != null;
    }

    /** Hélice para trás, com força total: a alavanca de ré no contrário do "para a frente". */
    public static boolean engineBack(ServerLevel level, AeroShip ship) {
        if (!canReverse(ship)) return false;
        BlockState r = level.getBlockState(ship.reverse);
        if (r.getBlock() instanceof LeverBlock lv && r.getValue(LeverBlock.POWERED) == ship.reverseForward)
            lv.pull(r, level, ship.reverse, null);
        return lever(level, ship.thrust, 0);
    }

    @Nullable
    public static Boolean engineLever(ServerLevel level, AeroShip ship) {
        if (ship.engineLever == null) {
            int t = lever(level, ship.thrust);
            return t < 0 ? null : t < 15;
        }
        BlockState s = level.getBlockState(ship.engineLever);
        return s.getBlock() instanceof LeverBlock ? s.getValue(LeverBlock.POWERED) : null;
    }

    /** Combustível do motor portátil, em ticks. */
    public static boolean fuel(ServerLevel level, AeroShip ship, int ticks) {
        if (ship.engine == null || !(level.getBlockEntity(ship.engine) instanceof PortableEngineBlockEntity e)) return false;
        e.setCurrentBurnTime(ticks);
        e.setChanged();
        for (BlockPos x : ship.extraEngines)
            if (level.getBlockEntity(x) instanceof PortableEngineBlockEntity o) { o.setCurrentBurnTime(ticks); o.setChanged(); }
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
    static {
        // Quem está a bordo (não caiu nem desceu pela corda) só ganha corpo no convés, pelo ShipCrew.
        dev.aetherfall.lwe.embodiment.EmbodimentManager.placedElsewhere(id -> {
            if (data == null) return false;
            for (AeroShip s : data.ships)
                if (s.crew.contains(id)) return s.state == AeroShip.State.CREWED && !s.fallen.contains(id) && !ShipRope.busy(s, id);
            return false;
        });
    }

    public static void tick(net.minecraft.server.MinecraftServer server) {
        ShipCamera.tick(server);
        if (data == null || data.ships.isEmpty()) return;
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        PaperShips.tick(level, data, now);
        for (AeroShip s : new ArrayList<>(data.ships)) {
            if (s.paper) continue;
            if (!level.isLoaded(s.helm)) {
                s.restoreUntil = 0; // ao carregar de novo, confere os blocos que o Sable perde
                ShipCrew.unloaded(s);
                continue;
            }
            if (s.state == AeroShip.State.LOST) {
                if ((now + s.id) % 5 == 0) ShipWreck.tick(level, s, now);
                continue;
            }
            if (s.state == AeroShip.State.WRECKED) continue;
            if (!s.linksTuned) s.linksTuned = tuneLinks(level, s);
            if (s.restoreUntil == 0) s.restoreUntil = now + 200;
            if (now < s.restoreUntil && (now + s.id) % 10 == 0) {
                // Ao montar e ao carregar, o Sable perde alguns blocos (barris, alçapões, tronco, conector de corda: na
                // Starter, o chão do convés); põe de volta só esses, para não desfazer estrago de batalha.
                for (int i = 0; i < s.designPos.size(); i++) {
                    BlockPos p = s.designPos.get(i);
                    String kind = path(s.designState.get(i));
                    boolean lost = kind.equals("barrel") || kind.endsWith("_trapdoor") || kind.startsWith("stripped_") || kind.equals("rope_connector");
                    if (lost && level.getBlockState(p).isAir()) {
                        level.setBlock(p, s.designState.get(i), Block.UPDATE_ALL);
                        LivingWorld.LOG.info("Living World: nave {}: bloco {} sumiu na montagem e voltou", s.id, path(s.designState.get(i)));
                    }
                }
            }
            if (s.turnAssist && !Float.isNaN(s.helmCmd)) turnAssist(level, s);
            if (s.turnAssist && s.thrustWant != 0) thrustAssist(level, s);
            if (s.state == AeroShip.State.CREWED) ShipRope.tick(level, s, now);
            if (s.state == AeroShip.State.CREWED && (now + s.id) % 20 == 0) {
                ShipMission.tick(level, s, now);
                ShipDirector.tick(level, s, now);
                ShipContract.tick(level, s, now);
            }
            if (!Float.isNaN(s.manualHelm)) helm(level, s, s.manualHelm);
            else if ((now + s.id) % 5 == 0) ShipCrew.tick(level, s, now);
        }
    }

    /** Giro máximo do leme assistido, em graus por segundo (timão todo para um lado). */
    static final double ASSIST_RATE = 10;

    /**
     * Leme assistido: puxa a velocidade de giro da nave (em torno do eixo vertical) para a que o timão pede. Timão
     * positivo diminui o yaw, como nas naves cujo leme funciona sozinho. Só o giro em pé: inclinação fica com a física.
     */
    private static void turnAssist(ServerLevel level, AeroShip ship) {
        var sub = body(level, ship).orElse(null);
        if (!(sub instanceof ServerSubLevel ss)) return;
        RigidBodyHandle rb = RigidBodyHandle.of(ss);
        if (rb == null || !rb.isValid()) return;
        double want = Math.toRadians(ship.helmCmd / 45.0 * ASSIST_RATE);
        org.joml.Vector3d w = rb.getAngularVelocity(new org.joml.Vector3d());
        rb.addLinearAndAngularVelocity(new org.joml.Vector3d(), new org.joml.Vector3d(0, (want - w.y) * 0.2, 0));
    }

    /**
     * Hélice assistida: a hélice do modelo empurra pouco (cerca de 1 bloco/s), e a nave parecia parada no combate,
     * levando minutos para dar uma volta no inimigo. Com a hélice ligada, o motor inteiro e combustível, a nave chega
     * à velocidade que o capitão pede. Motor atingido ou sem fogo: o empurrão some e a nave fica à deriva.
     * A deriva de lado também é amortecida um pouco, para a curva "pegar".
     */
    /** Ganho e empurrão máximo por tick (blocos/s) da hélice assistida; ajustáveis em teste (lwe ship thrust). */
    static double THRUST_GAIN = 0.1, THRUST_MAX = 0.15;

    private static void thrustAssist(ServerLevel level, AeroShip ship) {
        var sub = body(level, ship).orElse(null);
        if (!(sub instanceof ServerSubLevel ss)) return;
        if (ship.engine != null && level.getBlockState(ship.engine).isAir()) return; // motor arrancado
        if (fuel(level, ship) == 0) return;
        Boolean lever = engineLever(level, ship);
        if (ship.thrustWant > 0 && !Boolean.TRUE.equals(lever)) return;
        RigidBodyHandle rb = RigidBodyHandle.of(ss);
        if (rb == null || !rb.isValid()) return;
        double rad = Math.toRadians(yaw(sub, ship));
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        Vec3 v = velocity(sub);
        double fwd = v.x * fx + v.z * fz;
        double side = -v.x * fz + v.z * fx;
        double push = Mth.clamp((ship.thrustWant - fwd) * THRUST_GAIN, -THRUST_MAX, THRUST_MAX);
        if (ship.thrustWant > 0 && push < 0) push = 0; // não freia: só não deixa passar do que a hélice já dá
        double damp = -side * 0.03;
        rb.addLinearAndAngularVelocity(new org.joml.Vector3d(fx * push - fz * damp, 0, fz * push + fx * damp), new org.joml.Vector3d());
    }

    /**
     * Dá aos links de redstone da nave uma frequência só dela. Duas naves do mesmo modelo traziam a mesma frequência
     * (no Starter, "lã branca de vela"), e o link do Create junta todos os transmissores ao alcance: a alavanca de uma
     * nave mexia na hélice da outra. O primeiro item da frequência fica o do modelo; o segundo vira um item escolhido
     * pelo número da nave. Refeito a cada carga do mundo (o mesmo item de novo não muda nada).
     */
    private static boolean tuneLinks(ServerLevel level, AeroShip ship) {
        if (ship.min == null || ship.max == null) return true;
        var items = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        int n = items.size();
        net.minecraft.world.item.Item mark = items.byId(1 + Math.floorMod(ship.id * 7919, n - 1));
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(mark);
        for (BlockPos p : BlockPos.betweenClosed(ship.min, ship.max)) {
            if (!level.isLoaded(p)) return false;
            if (!(level.getBlockEntity(p) instanceof com.simibubi.create.foundation.blockEntity.SmartBlockEntity be)) continue;
            var link = com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour.get(be,
                    com.simibubi.create.content.redstone.link.LinkBehaviour.TYPE);
            if (link == null) continue;
            link.setFrequency(false, stack);
            be.setChanged();
            be.sendData();
        }
        return true;
    }

    public static final class ShipException extends Exception {
        public ShipException(String msg) {
            super(msg);
        }
    }
}
