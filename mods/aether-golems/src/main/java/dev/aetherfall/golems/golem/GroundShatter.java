package dev.aetherfall.golems.golem;

import com.mojang.math.Transformation;
import dev.aetherfall.golems.GolemConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * O chão "desalinhado" de um impacto: cópias dos blocos da superfície (Block Display do próprio jogo) saltam um
 * pouco, tortas, numa onda que sai do centro, e depois voltam para o lugar e somem. Os blocos de verdade nunca
 * saem do lugar: é só visual, desenhado por cima deles.
 */
public final class GroundShatter {
    private GroundShatter() {}

    private static final String TAG = "aethergolems_shatter";
    private static final int MAX_PER_LEVEL = 220;
    private static final Map<ResourceKey<Level>, List<Piece>> ACTIVE = new HashMap<>();

    private static final class Piece {
        final Display.BlockDisplay display;
        final int raiseAt;
        final Transformation raised;
        int age;

        Piece(Display.BlockDisplay display, int raiseAt, Transformation raised) {
            this.display = display;
            this.raiseAt = raiseAt;
            this.raised = raised;
        }
    }

    /** Um bloco um tiquinho maior que o real, exatamente em cima dele (o display fica no ar acima, por causa da luz). */
    private static final float GROW = 0.012f;

    private static Transformation rest() {
        return new Transformation(new Vector3f(-GROW / 2, -1 - GROW / 2, -GROW / 2), new Quaternionf(), new Vector3f(1 + GROW), new Quaternionf());
    }

    /** Saltado {@code lift} blocos e girado {@code rot} em volta do centro do bloco. */
    private static Transformation raised(float lift, Quaternionf rot) {
        float s = 1 + GROW;
        Vector3f c = new Vector3f(0.5f * s);
        Vector3f t = new Vector3f(-GROW / 2, -1 - GROW / 2 + lift, -GROW / 2).add(c).sub(rot.transform(new Vector3f(c)));
        return new Transformation(t, rot, new Vector3f(s), new Quaternionf());
    }

    /**
     * Onda em volta de {@code center}: os blocos de {@code inner} até {@code radius} saltam em sequência (os de
     * perto primeiro), mais alto perto do centro.
     */
    public static void burst(ServerLevel level, Vec3 center, double inner, double radius, float strength) {
        if (!GolemConfig.GROUND_SHATTER.get()) return;
        List<Piece> list = ACTIVE.computeIfAbsent(level.dimension(), k -> new ArrayList<>());
        RandomSource rnd = level.random;
        int cx = Mth.floor(center.x), cz = Mth.floor(center.z);
        int gy = Ground.top(level, cx, cz, center.y) - 1;
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (list.size() >= MAX_PER_LEVEL) return;
                double d = Math.sqrt((dx + 0.5 - (center.x - cx)) * (dx + 0.5 - (center.x - cx)) + (dz + 0.5 - (center.z - cz)) * (dz + 0.5 - (center.z - cz)));
                if (d < inner || d > radius || rnd.nextFloat() < 0.3f) continue;
                int x = cx + dx, z = cz + dz;
                int y = Ground.top(level, x, z, center.y) - 1;
                if (Math.abs(y - gy) > 2) continue;
                BlockPos pos = new BlockPos(x, y, z);
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.hasBlockEntity() || !state.isCollisionShapeFullBlock(level, pos)) continue;
                if (!level.getBlockState(pos.above()).isAir()) continue;

                float fall = (float) (1 - (d - inner) / Math.max(0.5, radius - inner)); // 1 perto, 0 na borda
                float lift = strength * (0.12f + 0.45f * fall) * (0.7f + 0.6f * rnd.nextFloat());
                float tilt = strength * (float) Math.toRadians(6 + 16 * fall) * (rnd.nextBoolean() ? 1 : -1);
                // gira para fora do centro (como se o chão fosse empurrado de baixo)
                float ax = (float) -(dz + 0.5 - (center.z - cz)), az = (float) (dx + 0.5 - (center.x - cx));
                Quaternionf rot = new Quaternionf().rotateAxis(Math.abs(tilt), new Vector3f(ax, 0, az).normalize())
                        .rotateY((float) (rnd.nextGaussian() * 0.12));

                Display.BlockDisplay disp = EntityType.BLOCK_DISPLAY.create(level);
                if (disp == null) continue;
                disp.moveTo(x, y + 1, z, 0, 0);
                CompoundTag tag = disp.saveWithoutId(new CompoundTag());
                tag.put("block_state", NbtUtils.writeBlockState(state));
                Transformation.EXTENDED_CODEC.encodeStart(NbtOps.INSTANCE, rest()).result().ifPresent(t -> tag.put("transformation", t));
                tag.putInt("interpolation_duration", 0);
                tag.putFloat("view_range", 0.6f);
                disp.load(tag);
                disp.addTag(TAG);
                list.add(new Piece(disp, 1 + (int) (d * 0.9), raised(lift, rot)));
                level.addFreshEntity(disp);
            }
        }
    }

    private static void setTransform(Display.BlockDisplay d, Transformation tr, int duration) {
        CompoundTag tag = d.saveWithoutId(new CompoundTag());
        Transformation.EXTENDED_CODEC.encodeStart(NbtOps.INSTANCE, tr).result().ifPresent(t -> tag.put("transformation", t));
        tag.putInt("interpolation_duration", duration);
        tag.putInt("start_interpolation", 0);
        d.load(tag);
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<Piece> list = ACTIVE.get(level.dimension());
        if (list == null || list.isEmpty()) return;
        for (Iterator<Piece> it = list.iterator(); it.hasNext(); ) {
            Piece p = it.next();
            p.age++;
            if (p.display.isRemoved()) { it.remove(); continue; }
            if (p.age == p.raiseAt) setTransform(p.display, p.raised, 2);            // salta
            else if (p.age == p.raiseAt + 9) setTransform(p.display, rest(), 10);    // volta devagar
            else if (p.age >= p.raiseAt + 22) { p.display.discard(); it.remove(); }  // some
        }
    }

    /** Pedaços que sobraram de um jogo salvo no meio do efeito não voltam. */
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk()) return;
        Entity e = event.getEntity();
        if (e instanceof Display.BlockDisplay && e.getTags().contains(TAG)) event.setCanceled(true);
    }
}
