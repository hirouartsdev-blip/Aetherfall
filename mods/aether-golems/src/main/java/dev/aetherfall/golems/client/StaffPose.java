package dev.aetherfall.golems.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import io.redspace.ironsspellbooks.item.weapons.StaffItem;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * O cajado enquanto conjura: aponta para onde o mago mira, e a ponta de verdade (a cabeça do modelo 3D, onde a magia
 * sai) é medida no desenho, para o círculo mágico nascer logo à frente dela. Funciona com qualquer cajado: lê o modelo,
 * acha o eixo comprido e descobre qual ponta é a cabeça (a mais cheia de detalhes).
 */
public final class StaffPose {
    private StaffPose() {}

    /** Ponta medida no último quadro: posição no mundo e direção do cajado. */
    public record Tip(Vec3 at, Vec3 dir, long nanos) {}

    /** Eixo do modelo: pé e cabeça, no espaço do modelo (0..1). */
    private record Axis(Vector3f butt, Vector3f head) {}

    private static final Map<Integer, Tip> TIPS = new HashMap<>();
    private static final Map<Integer, Boolean> FORWARD = new HashMap<>();
    /** Punho e direção do braço (no espaço da pilha), medidos logo depois de posicionar a mão. */
    private static final Map<Integer, Vector3f[]> FIST = new HashMap<>();

    /** Centro do punho no espaço do braço (o braço vai de y=-2 a y=10 px, a partir do ombro). */
    public static final Vector3f FIST_LOCAL = new Vector3f(0, 11f / 16f, 0);

    /** Centro do punho no espaço do braço: o braço não fica centrado na junta, fica 1 px para fora. */
    public static Vector3f fistLocal(boolean right) { return new Vector3f(right ? -1f / 16f : 1f / 16f, FIST_LOCAL.y, 0); }
    /** Inclinação do cajado acima do braço (o pé passa por baixo do antebraço) e onde a mão segura (fração do pé à cabeça). */
    public static float TILT_3P = (float) Math.toRadians(25), TILT_1P = (float) Math.toRadians(14), GRIP = 0.42f;
    private static final Map<Item, Axis> AXES = new HashMap<>();

    public static boolean casting(LivingEntity e) {
        if (e instanceof Player p) {
            SyncedSpellData d = ClientMagicData.getSyncedSpellData(p);
            if (d != null && d.isCasting()) return true;
        }
        return MagicCircleClient.active(e.getId());
    }

    // ------------------------------------------------------------ terceira pessoa (mixin do ItemInHandLayer)

    /** Logo depois de posicionar a mão: o braço está à frente? (só então o cajado aponta para a mira). */
    private static final Map<String, Long> DBG = new HashMap<>();
    static void log(String f, Object... a) {
        if (!Boolean.getBoolean("aethergolems.debugStaff") && System.getenv("AG_AUTOTEST") == null) return;
        long now = System.currentTimeMillis();
        if (now - DBG.getOrDefault(f, 0L) < 500) return;
        DBG.put(f, now);
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[cajado] " + f, a);
    }

    /**
     * Fim do setupAnim do modelo: conjurando com o cajado, o braço dele fica esticado para a frente seguindo a cabeça
     * (o Player Animator, quando tem animação tocando, ainda pode sobrescrever depois).
     */
    public static void poseArm(net.minecraft.client.model.EntityModel<?> em, LivingEntity e) {
        if (!(em instanceof net.minecraft.client.model.HumanoidModel<?> model)) return;
        // primeira pessoa: o Player Animator desenha o corpo com os braços; nós já desenhamos o nosso braço com o cajado
        Minecraft mc = Minecraft.getInstance();
        if (e == mc.player && mc.options.getCameraType().isFirstPerson() && LevitateClient.ownHands(mc.player)) {
            model.rightArm.visible = false;
            model.leftArm.visible = false;
            if (model instanceof net.minecraft.client.model.PlayerModel<?> pm) { pm.rightSleeve.visible = false; pm.leftSleeve.visible = false; }
            return;
        }
        boolean main = e.getMainHandItem().getItem() instanceof StaffItem;
        if (!main && !(e.getOffhandItem().getItem() instanceof StaffItem)) return;
        if (!casting(e)) return;
        HumanoidArm side = main ? e.getMainArm() : e.getMainArm().getOpposite();
        net.minecraft.client.model.geom.ModelPart arm = side == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        float f = side == HumanoidArm.RIGHT ? 1 : -1;
        arm.xRot = model.head.xRot - (float) Math.PI / 2 + 0.05f;
        arm.yRot = model.head.yRot - f * 0.08f; // um pouco para dentro: o cajado mira onde o olhar mira
        arm.zRot = 0;
        if (model instanceof net.minecraft.client.model.PlayerModel<?> pm)
            (side == HumanoidArm.RIGHT ? pm.rightSleeve : pm.leftSleeve).copyFrom(arm);
    }

    public static void captureHand(LivingEntity e, ItemStack stack, HumanoidArm arm, PoseStack ps) {
        if (!(stack.getItem() instanceof StaffItem) || !casting(e)) { FORWARD.remove(e.getId()); return; }
        Matrix4f m = ps.last().pose();
        // no espaço do braço, +Y desce do ombro para a mão
        Vector3f a = m.transformPosition(new Vector3f(0, 0, 0));
        Vector3f b = m.transformPosition(new Vector3f(0, 1, 0));
        Vec3 dir = new Vec3(b.x - a.x, b.y - a.y, b.z - a.z).normalize();
        FORWARD.put(e.getId(), dir.dot(e.getViewVector(1f).normalize()) > 0.4);
        FIST.put(e.getId(), new Vector3f[]{m.transformPosition(fistLocal(arm == HumanoidArm.RIGHT)), new Vector3f((float) dir.x, (float) dir.y, (float) dir.z)});
        log("braço dir={} olhar={} frente={}", dir, e.getViewVector(1f), FORWARD.get(e.getId()));
    }

    /** Antes de desenhar o item: gira o cajado para apontar para a mira e guarda a ponta. */
    public static void tiltItem(LivingEntity e, ItemStack stack, ItemDisplayContext ctx, HumanoidArm arm, PoseStack ps) {
        if (!Boolean.TRUE.equals(FORWARD.get(e.getId())) || !(stack.getItem() instanceof StaffItem)) return;
        Minecraft mc = Minecraft.getInstance();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        Vector3f[] f = FIST.get(e.getId());
        if (f == null) return;
        Function<Vector3f, Vec3> toWorld = v -> new Vec3(v.x + cam.x, v.y + cam.y, v.z + cam.z);
        Function<Vector3f, Vec3> dirToWorld = v -> new Vec3(v.x, v.y, v.z);
        align(e, stack, ctx, arm == HumanoidArm.LEFT, ps, f[0], f[1], new Vector3f(0, 1, 0), TILT_3P, toWorld, dirToWorld);
    }

    // ------------------------------------------------------------ comum (também usado na primeira pessoa)

    /**
     * Gira o item na pilha para a cabeça do cajado apontar para {@code aim} (no mesmo espaço da pilha) e guarda a
     * ponta em coordenadas do mundo. Devolve falso se não deu para ler o modelo.
     */
    public static boolean align(LivingEntity e, ItemStack stack, ItemDisplayContext ctx, boolean left, PoseStack ps, Vector3f fist, Vector3f armDir, Vector3f up, float tilt,
                                Function<Vector3f, Vec3> toWorld, Function<Vector3f, Vec3> dirToWorld) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getItemRenderer().getModel(stack, e.level(), e, e.getId());
        PoseStack tmp = new PoseStack();
        tmp.last().pose().set(ps.last().pose());
        tmp.last().normal().set(ps.last().normal());
        BakedModel hand = model.applyTransform(ctx, tmp, left);
        tmp.translate(-0.5F, -0.5F, -0.5F);
        Axis ax = axis(stack.getItem(), hand);
        if (ax == null) return false;
        Matrix4f full = tmp.last().pose();
        Vector3f butt = full.transformPosition(new Vector3f(ax.butt()));
        Vector3f head = full.transformPosition(new Vector3f(ax.head()));
        // a cabeça é a ponta mais longe da mão (a mão segura perto do pé)
        if (new Vector3f(butt).sub(fist).lengthSquared() > new Vector3f(head).sub(fist).lengthSquared()) { Vector3f t = butt; butt = head; head = t; }
        Vector3f along = new Vector3f(head).sub(butt);
        float len = along.length();
        if (len < 1e-4f) return false;
        along.div(len);
        // a mão segura um pouco abaixo do meio; esse ponto vai parar exatamente no punho
        Vector3f grip = new Vector3f(butt).add(new Vector3f(along).mul(len * GRIP));
        // o cajado sobe inclinado a partir do braço: o pé passa por baixo do antebraço e a cabeça fica no alto, à frente
        Vector3f a = new Vector3f(armDir).normalize();
        Vector3f u = new Vector3f(up).sub(new Vector3f(a).mul(up.dot(a)));
        if (u.lengthSquared() < 1e-4f) u.set(0, 0, 1);
        u.normalize();
        Vector3f want = new Vector3f(a).mul((float) Math.cos(tilt)).add(new Vector3f(u).mul((float) Math.sin(tilt)));
        Quaternionf q = new Quaternionf().rotationTo(along, want);
        Matrix4f m = new Matrix4f().translation(fist).rotate(q).translate(-grip.x, -grip.y, -grip.z).mul(ps.last().pose());
        ps.last().pose().set(m);
        ps.last().normal().set(new Matrix3f().rotation(q).mul(ps.last().normal()));
        float reach = new Vector3f(head).sub(grip).length();
        Vector3f tip = new Vector3f(fist).add(new Vector3f(want).mul(reach));
        TIPS.put(e.getId(), new Tip(toWorld.apply(tip), dirToWorld.apply(want).normalize(), System.nanoTime()));
        log("align " + ctx + " punho={} ponta={} mundo={} olho={}", fist, tip, toWorld.apply(tip), e.getEyePosition());
        return true;
    }

    /** Eixo comprido do modelo e qual ponta é a cabeça (a ponta com mais vértices: é onde ficam os enfeites). */
    private static @Nullable Axis axis(Item item, BakedModel model) {
        Axis cached = AXES.get(item);
        if (cached != null || AXES.containsKey(item)) return cached;
        java.util.List<Vector3f> pts = new java.util.ArrayList<>();
        RandomSource rand = RandomSource.create(42);
        for (Direction d : Direction.values()) collect(model.getQuads(null, d, rand), pts);
        collect(model.getQuads(null, null, rand), pts);
        // modelo desenhado pelo GeckoLib (builtin/entity, sem quads): lê os cubos do .geo.json
        if (pts.isEmpty()) geoPoints(item, pts);
        Axis ax = null;
        if (pts.size() >= 8) {
            Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
            for (Vector3f p : pts) { min.min(p); max.max(p); }
            Vector3f ext = new Vector3f(max).sub(min);
            int k = ext.x >= ext.y && ext.x >= ext.z ? 0 : ext.y >= ext.z ? 1 : 2;
            float lo = min.get(k), hi = max.get(k), band = (hi - lo) * 0.25f;
            int nLo = 0, nHi = 0;
            for (Vector3f p : pts) {
                if (p.get(k) < lo + band) nLo++;
                if (p.get(k) > hi - band) nHi++;
            }
            // centro da haste: só o trecho do meio (a cabeça tem enfeites para um lado e puxaria o eixo para fora)
            Vector3f c = new Vector3f(); int nMid = 0;
            for (Vector3f p : pts) {
                float t = (p.get(k) - lo) / (hi - lo);
                if (t > 0.3f && t < 0.7f) { c.add(p); nMid++; }
            }
            if (nMid > 0) c.div(nMid); else c.set(min).add(max).mul(0.5f);
            Vector3f a = new Vector3f(c).setComponent(k, lo), b = new Vector3f(c).setComponent(k, hi);
            ax = nHi >= nLo ? new Axis(a, b) : new Axis(b, a);
        }
        AXES.put(item, ax);
        return ax;
    }

    /**
     * Cantos dos cubos do .geo.json do item ({@code <ns>:geo/item/<id>.geo.json}), no mesmo espaço do modelo de item:
     * o GeckoLib desenha em pixels/16, com o X espelhado, a partir de (0,5; 0,51; 0,5).
     */
    private static void geoPoints(Item item, java.util.List<Vector3f> out) {
        net.minecraft.resources.ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
        for (String dir : new String[]{"geo/item/", "geo/"}) {
            net.minecraft.resources.ResourceLocation res = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(key.getNamespace(), dir + key.getPath() + ".geo.json");
            var found = Minecraft.getInstance().getResourceManager().getResource(res);
            if (found.isEmpty()) continue;
            try (var reader = found.get().openAsReader()) {
                var root = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                var geo = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
                for (var be : geo.getAsJsonArray("bones")) {
                    var bone = be.getAsJsonObject();
                    if (!bone.has("cubes")) continue;
                    for (var ce : bone.getAsJsonArray("cubes")) {
                        var c = ce.getAsJsonObject();
                        var o = c.getAsJsonArray("origin"); var z = c.getAsJsonArray("size");
                        float ox = o.get(0).getAsFloat(), oy = o.get(1).getAsFloat(), oz = o.get(2).getAsFloat();
                        float sx = z.get(0).getAsFloat(), sy = z.get(1).getAsFloat(), sz = z.get(2).getAsFloat();
                        for (int i = 0; i < 8; i++) {
                            float x = ox + ((i & 1) != 0 ? sx : 0), y = oy + ((i & 2) != 0 ? sy : 0), w = oz + ((i & 4) != 0 ? sz : 0);
                            out.add(new Vector3f(-x / 16f + 0.5f, y / 16f + 0.51f, w / 16f + 0.5f));
                        }
                    }
                }
            } catch (Exception ex) {
                dev.aetherfall.golems.AetherGolems.LOGGER.warn("[cajado] não li o geo de {}: {}", key, ex.toString());
            }
            return;
        }
    }

    private static void collect(java.util.List<BakedQuad> quads, java.util.List<Vector3f> out) {
        for (BakedQuad q : quads) {
            int[] v = q.getVertices();
            int stride = v.length / 4;
            for (int i = 0; i < 4; i++)
                out.add(new Vector3f(Float.intBitsToFloat(v[i * stride]), Float.intBitsToFloat(v[i * stride + 1]), Float.intBitsToFloat(v[i * stride + 2])));
        }
    }

    /** A ponta medida neste quadro (ou no anterior), se o cajado estiver apontado. */
    public static @Nullable Tip tip(LivingEntity e) {
        Tip t = TIPS.get(e.getId());
        if (t == null || System.nanoTime() - t.nanos() > 120_000_000L) return null;
        return t;
    }
}
