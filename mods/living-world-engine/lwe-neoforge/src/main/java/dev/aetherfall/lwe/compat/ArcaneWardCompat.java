package dev.aetherfall.lwe.compat;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Totem da Barreira Arcana (mod do dono, {@code arcane_ward}, versão 0.4.0 do pack). Uso aprovado pelo dono em
 * 2026-12-14. Só chamamos a API pública dele em tempo de jogo, por reflexão (o jar não está em nenhum repositório);
 * nada do mod é alterado nem copiado. Conferido com {@code javap} no jar arcane-ward-1.21.1-0.4.0 do pack:
 * <pre>
 * WardSavedData.get(ServerLevel); all(); within(AABB); put(WardRecord)
 * new WardRecord(BlockPos, UUID owner, String name); owner(); pos(); center(); enabled(); setEnabled(boolean);
 *   radius(); radius(double); mana(); capacity(); allow(UUID, String); allows(UUID)
 * WardService.addMana(ServerLevel, BlockPos, double); WardNetwork.sync(ServerPlayer, WardSavedData)
 * WardTotemBlock.PART (0..HEIGHT-1), HEIGHT; bloco arcane_ward:totem
 * </pre>
 * A barreira só deixa passar jogadores da lista (criaturas nunca): por isso a vila só a liga durante um ataque.
 */
public final class ArcaneWardCompat {
    private ArcaneWardCompat() {}

    public static final String MOD_ID = "arcane_ward";
    private static Boolean ok;
    private static Class<?> savedData, record, service, network;
    private static Method get, all, within, put;

    public static boolean loaded() {
        if (ok != null) return ok;
        ok = false;
        if (ModList.get() == null || !ModList.get().isLoaded(MOD_ID)) return false;
        try {
            savedData = Class.forName("dev.minezinho.ward.WardSavedData");
            record = Class.forName("dev.minezinho.ward.WardRecord");
            service = Class.forName("dev.minezinho.ward.WardService");
            network = Class.forName("dev.minezinho.ward.WardNetwork");
            get = savedData.getMethod("get", ServerLevel.class);
            all = savedData.getMethod("all");
            within = savedData.getMethod("within", AABB.class);
            put = savedData.getMethod("put", record);
            ok = true;
            LivingWorld.LOG.info("Living World: Barreira Arcana encontrada — cidades com mago podem erguer a barreira");
        } catch (ReflectiveOperationException | LinkageError e) {
            LivingWorld.LOG.warn("Living World: Barreira Arcana com API diferente da esperada ({}); barreira das cidades desligada", e.toString());
        }
        return ok;
    }

    /** Uma barreira (embrulho do WardRecord). */
    public record Ward(Object handle) {
        public UUID owner() { return (UUID) call(handle, "owner"); }
        public BlockPos pos() { return (BlockPos) call(handle, "pos"); }
        public Vec3 center() { return (Vec3) call(handle, "center"); }
        public boolean enabled() { return Boolean.TRUE.equals(call(handle, "enabled")); }
        public double radius() { return ((Number) call(handle, "radius")).doubleValue(); }
        public double mana() { return ((Number) call(handle, "mana")).doubleValue(); }
        public double capacity() { return ((Number) call(handle, "capacity")).doubleValue(); }
        public boolean allows(UUID id) { return Boolean.TRUE.equals(call(handle, "allows", id)); }
    }

    private static Object call(Object o, String name, Object... args) {
        try {
            for (Method m : o.getClass().getMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
                Class<?>[] p = m.getParameterTypes();
                boolean fits = true;
                for (int i = 0; i < p.length; i++) {
                    Class<?> want = p[i].isPrimitive() ? box(p[i]) : p[i];
                    if (args[i] != null && !want.isInstance(args[i])) { fits = false; break; }
                }
                if (fits) return m.invoke(o, args);
            }
            throw new NoSuchMethodException(name);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Barreira Arcana: " + name + " falhou", e);
        }
    }

    private static Class<?> box(Class<?> c) {
        return c == boolean.class ? Boolean.class : c == double.class ? Double.class : c == int.class ? Integer.class
                : c == long.class ? Long.class : c == float.class ? Float.class : c;
    }

    private static Object data(ServerLevel level) {
        try { return get.invoke(null, level); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** A barreira cujo dono é {@code owner} (a vila), se houver. */
    public static Optional<Ward> ownedBy(ServerLevel level, UUID owner) {
        if (!loaded()) return Optional.empty();
        try {
            for (Object r : (Collection<?>) all.invoke(data(level))) {
                if (owner.equals(call(r, "owner"))) return Optional.of(new Ward(r));
            }
        } catch (ReflectiveOperationException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    /** Alguma barreira (de qualquer dono) encostaria numa esfera de raio {@code radius} em {@code center}? */
    public static boolean overlaps(ServerLevel level, Vec3 center, double radius) {
        try {
            for (Object r : (Collection<?>) within.invoke(data(level), new AABB(center, center).inflate(radius + 256))) {
                Ward w = new Ward(r);
                if (w.center().distanceTo(center) < radius + w.radius()) return true;
            }
            return false;
        } catch (ReflectiveOperationException e) {
            return true;
        }
    }

    /**
     * Põe o totem (as partes de baixo para cima, como o próprio bloco faz ao ser colocado) e registra a barreira com a
     * vila como dona, desligada. Devolve vazio se o bloco não existir.
     */
    public static Optional<Ward> build(ServerLevel level, BlockPos base, UUID owner, String name, double radius) {
        if (!loaded()) return Optional.empty();
        Block totem = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(MOD_ID, "totem"));
        if (totem == net.minecraft.world.level.block.Blocks.AIR) return Optional.empty();
        try {
            Class<?> blockClass = Class.forName("dev.minezinho.ward.WardTotemBlock");
            IntegerProperty part = (IntegerProperty) blockClass.getField("PART").get(null);
            int height = blockClass.getField("HEIGHT").getInt(null);
            for (int i = 0; i < height; i++) {
                BlockState st = totem.defaultBlockState().setValue(part, i);
                level.setBlock(base.above(i), st, Block.UPDATE_ALL);
            }
            Object r = record.getConstructor(BlockPos.class, UUID.class, String.class).newInstance(base, owner, name);
            call(r, "radius", radius);
            call(r, "setEnabled", false);
            put.invoke(data(level), r);
            syncAll(level);
            return Optional.of(new Ward(r));
        } catch (ReflectiveOperationException | RuntimeException e) {
            LivingWorld.LOG.warn("Living World: não deu para erguer o totem da barreira em {}: {}", base.toShortString(), e.toString());
            return Optional.empty();
        }
    }

    public static void setEnabled(ServerLevel level, Ward w, boolean on) {
        call(w.handle(), "setEnabled", on);
        dirty(level);
        syncAll(level);
    }

    /** Põe o jogador na lista de quem passa (o dono da barreira é a vila). */
    public static void allow(ServerLevel level, Ward w, UUID player, String name) {
        if (w.allows(player)) return;
        call(w.handle(), "allow", player, name);
        dirty(level);
    }

    /** Mana entregue de verdade (o totem aceita até a capacidade). Devolve quanto entrou. */
    public static double addMana(ServerLevel level, Ward w, double amount) {
        try {
            return ((Number) service.getMethod("addMana", ServerLevel.class, BlockPos.class, double.class)
                    .invoke(null, level, w.pos(), amount)).doubleValue();
        } catch (ReflectiveOperationException e) {
            return 0;
        }
    }

    private static void dirty(ServerLevel level) {
        Object d = data(level);
        if (d instanceof net.minecraft.world.level.saveddata.SavedData s) s.setDirty();
    }

    private static void syncAll(ServerLevel level) {
        try {
            Method sync = network.getMethod("sync", net.minecraft.server.level.ServerPlayer.class, savedData);
            Object d = data(level);
            for (var p : level.players()) sync.invoke(null, p, d);
        } catch (ReflectiveOperationException e) {
            // sem a sincronização, o cliente só vê a mudança quando reabrir o mundo
        }
    }
}
