package dev.aetherfall.lwe.ship.far;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * A forma de cada modelo de nave para o desenho de longe: todos os blocos do modelo (com as cores da facção e os blocos
 * que o layout acrescenta ou tira), cada um com a cor do mapa e o tipo de material, em coordenadas com a proa para +Z
 * e a origem no meio dos blocos (onde o Sable põe a posição da nave, aproximadamente). O servidor manda cada forma uma
 * vez por jogador; o cliente gira, junta blocos em caixas e escolhe o detalhe pela distância (FarShipsDh).
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = LivingWorld.MOD_ID)
public final class FarShapes {
    /** Material como o DH entende: 0 desconhecido, 1 madeira, 2 metal, 3 pedra, 4 luz. */
    public record Voxel(byte x, byte y, byte z, int rgb, byte material) {}

    public record Shape(String template, float ox, float oy, float oz, List<Voxel> voxels) implements CustomPacketPayload {
        public static final Type<Shape> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "far_shape"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Shape> CODEC = StreamCodec.of((buf, s) -> {
            buf.writeUtf(s.template);
            buf.writeFloat(s.ox); buf.writeFloat(s.oy); buf.writeFloat(s.oz);
            buf.writeVarInt(s.voxels.size());
            for (Voxel v : s.voxels) {
                buf.writeByte(v.x); buf.writeByte(v.y); buf.writeByte(v.z);
                buf.writeMedium(v.rgb); buf.writeByte(v.material);
            }
        }, buf -> {
            String t = buf.readUtf();
            float ox = buf.readFloat(), oy = buf.readFloat(), oz = buf.readFloat();
            int n = buf.readVarInt();
            List<Voxel> l = new ArrayList<>(n);
            for (int i = 0; i < n; i++) l.add(new Voxel(buf.readByte(), buf.readByte(), buf.readByte(), buf.readUnsignedMedium(), buf.readByte()));
            return new Shape(t, ox, oy, oz, l);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static Consumer<Shape> clientSink = s -> {};

    private static final Map<String, Shape> CACHE = new HashMap<>();
    private static final Map<UUID, Set<String>> SENT = new HashMap<>();

    private FarShapes() {}

    /** Manda a forma do modelo ao jogador se ele ainda não a tem. */
    public static void ensure(ServerLevel level, ServerPlayer player, String template) {
        if (!player.connection.hasChannel(Shape.TYPE)) return;
        Set<String> sent = SENT.computeIfAbsent(player.getUUID(), k -> new HashSet<>());
        if (sent.contains(template)) return;
        sent.add(template);
        Shape s = CACHE.computeIfAbsent(template, t -> build(level, t));
        if (s != null) PacketDistributor.sendToPlayer(player, s);
    }

    /** Jogador saiu: na volta recebe as formas de novo (o cliente esquece tudo ao sair do mundo). */
    public static void forget(UUID player) { SENT.remove(player); }

    @net.neoforged.bus.api.SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) { forget(e.getEntity().getUUID()); }

    @net.neoforged.bus.api.SubscribeEvent
    public static void onStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent e) { clear(); }

    /** Recarga dos dados: as formas podem ter mudado. */
    public static void clear() { CACHE.clear(); SENT.clear(); }

    private static Shape build(ServerLevel level, String template) {
        try {
            var layout = dev.aetherfall.lwe.ship.aero.ShipLayout.load(level.getServer(), template);
            String blocksOf = layout.base() != null ? layout.base() : template;
            StructureTemplate t = level.getStructureManager()
                    .get(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "ships/" + blocksOf)).orElse(null);
            if (t == null) return null;
            Map<BlockPos, BlockState> blocks = new HashMap<>();
            CompoundTag nbt = t.save(new CompoundTag());
            var getter = level.holderLookup(Registries.BLOCK);
            ListTag palette = nbt.contains("palette") ? nbt.getList("palette", Tag.TAG_COMPOUND)
                    : nbt.getList("palettes", Tag.TAG_LIST).getList(0);
            List<BlockState> states = new ArrayList<>();
            for (int i = 0; i < palette.size(); i++) states.add(NbtUtils.readBlockState(getter, palette.getCompound(i)));
            ListTag list = nbt.getList("blocks", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag b = list.getCompound(i);
                ListTag p = b.getList("pos", Tag.TAG_INT);
                BlockState st = states.get(b.getInt("state"));
                if (!st.isAir()) blocks.put(new BlockPos(p.getInt(0), p.getInt(1), p.getInt(2)), st);
            }
            // O mesmo que AeroShips.spawn faz: blocos a mais, troca de cor, blocos tirados e canhões.
            for (var a : layout.add()) blocks.putIfAbsent(a.pos(), a.state());
            if (!layout.recolor().isEmpty())
                for (var e : blocks.entrySet()) {
                    ResourceLocation to = layout.recolor().get(BuiltInRegistries.BLOCK.getKey(e.getValue().getBlock()));
                    if (to == null) continue;
                    Block nb = BuiltInRegistries.BLOCK.get(to);
                    if (nb != Blocks.AIR) e.setValue(nb.withPropertiesOf(e.getValue()));
                }
            for (BlockPos r : layout.remove()) blocks.remove(r);
            for (var m : layout.cannons()) blocks.put(m.pos(), Blocks.IRON_BLOCK.defaultBlockState());
            if (blocks.isEmpty()) return null;

            // Proa: a do layout; sem ela, +X (como em AeroShip.bowBase).
            Direction bow = layout.helmControls() != null && layout.helmControls().bow() != null
                    && layout.helmControls().bow().getAxis().isHorizontal() ? layout.helmControls().bow() : Direction.EAST;
            double cx = 0, cy = 0, cz = 0;
            for (BlockPos p : blocks.keySet()) { cx += p.getX() + 0.5; cy += p.getY() + 0.5; cz += p.getZ() + 0.5; }
            int n = blocks.size();
            cx /= n; cy /= n; cz /= n;
            List<Voxel> out = new ArrayList<>(n);
            for (var e : blocks.entrySet()) {
                BlockPos p = e.getKey();
                int[] r = toBow(bow, p.getX(), p.getZ());
                int col = e.getValue().getMapColor(level, BlockPos.ZERO).col;
                if (col == 0) continue; // sem cor de mapa (vidro, tochas...): fica de fora
                out.add(new Voxel((byte) r[0], (byte) p.getY(), (byte) r[1], col, material(e.getValue())));
            }
            int[] c = toBowD(bow, cx, cz);
            return new Shape(template, c[0] / 1000f, (float) cy, c[1] / 1000f, out);
        } catch (RuntimeException e) {
            LivingWorld.LOG.warn("Living World: forma distante da nave {} falhou: {}", template, e.toString());
            return null;
        }
    }

    /** Leva (x, z) do modelo para o quadro da proa (+Z à frente), giro de quarto em quarto, sem perder bloco. */
    private static int[] toBow(Direction bow, int x, int z) {
        return switch (bow) {
            case SOUTH -> new int[]{x, z};
            case NORTH -> new int[]{-x, -z};
            case EAST -> new int[]{-z, x};
            default -> new int[]{z, -x}; // WEST
        };
    }

    /** O mesmo para o centro (em milésimos de bloco); +0,5 vira o centro do bloco girado. */
    private static int[] toBowD(Direction bow, double x, double z) {
        double a, b;
        switch (bow) {
            case SOUTH -> { a = x; b = z; }
            case NORTH -> { a = -x + 1; b = -z + 1; }
            case EAST -> { a = -z + 1; b = x; }
            default -> { a = z; b = -x + 1; }
        }
        return new int[]{(int) Math.round(a * 1000), (int) Math.round(b * 1000)};
    }

    private static byte material(BlockState s) {
        String p = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        if (s.getLightEmission() > 7) return 4;
        if (p.contains("plank") || p.contains("log") || p.contains("wood") || p.contains("stair") && !p.contains("stone")
                || p.contains("slab") && !p.contains("stone") || p.contains("fence") || p.contains("barrel") || p.contains("chest")) return 1;
        if (p.contains("iron") || p.contains("copper") || p.contains("metal") || p.contains("chain") || p.contains("anvil")
                || p.contains("engine") || p.contains("cannon") || p.contains("burner") || p.contains("casing")) return 2;
        if (p.contains("stone") || p.contains("brick") || p.contains("cobble")) return 3;
        return 0;
    }
}
