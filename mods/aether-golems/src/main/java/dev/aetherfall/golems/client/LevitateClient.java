package dev.aetherfall.golems.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.net.LevitateAura;
import dev.aetherfall.golems.net.MagicCircles;
import dev.aetherfall.golems.spell.LevitateSpell;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.Map;

/**
 * O que a levitação mostra:
 * <ul>
 *   <li>a <b>aura azul</b> em volta da coisa erguida: um brilho suave colado nela e arcos elétricos correndo pelas
 *   bordas e pelas faces (sorteados de novo a cada 2 ticks, então parecem estalar), mais faíscas soltas;</li>
 *   <li>um <b>fio de energia</b> ondulando das mãos de quem conjura até a coisa;</li>
 *   <li>em <b>primeira pessoa</b>, as duas mãos esticadas para a frente, apontando para o que está sendo segurado
 *   (com o cajado na mão principal, se houver), tremendo de leve com o esforço.</li>
 * </ul>
 * A cor é o azul da mana por enquanto; quando cada jogador tiver a sua cor, ela entra em {@link #color}.
 */
@EventBusSubscriber(modid = AetherGolems.MODID, value = Dist.CLIENT)
public final class LevitateClient {
    private LevitateClient() {}

    /** Cor da aura (r, g, b) de quem conjura. Por enquanto, azul para todos. */
    static float[] color(Entity caster) {
        return new float[]{0.35f, 0.68f, 1f};
    }

    public static boolean levitating(LivingEntity e) {
        SyncedSpellData d = ClientMagicData.getSyncedSpellData(e);
        return d != null && d.isCasting() && LevitateSpell.SPELL_ID.equals(d.getCastingSpellId());
    }

    // ------------------------------------------------------------ estado e faíscas

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { synchronized (LevitateAura.ACTIVE) { LevitateAura.ACTIVE.clear(); } return; }
        long now = mc.level.getGameTime();
        RandomSource r = mc.level.random;
        synchronized (LevitateAura.ACTIVE) {
            for (Iterator<Map.Entry<Integer, LevitateAura.Aura>> it = LevitateAura.ACTIVE.entrySet().iterator(); it.hasNext(); ) {
                LevitateAura.Aura a = it.next().getValue();
                if (a.seen < 0) a.seen = now;
                boolean stale = now - a.seen > 10; // sem notícias do servidor: soltou e o pacote se perdeu
                a.fade = a.released || stale ? a.fade - 0.2f : Math.min(1f, a.fade + 0.25f);
                if (a.fade <= 0 && (a.released || stale)) { it.remove(); continue; }
                if (a.released) continue;
                // faíscas saindo da superfície
                int n = 1 + (int) Math.min(4, (a.half.x * a.half.y + a.half.y * a.half.z + a.half.x * a.half.z) * 0.6f);
                for (int i = 0; i < n; i++) {
                    Vector3f p = surfacePoint(a.half, r, 0.1f);
                    a.rot.transform(p).add(a.pos);
                    Vector3f out = new Vector3f(p).sub(a.pos).normalize(0.04f);
                    if (r.nextFloat() < 0.5f) mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, out.x * 2, out.y * 2, out.z * 2);
                    else mc.level.addParticle(new DustParticleOptions(new Vector3f(0.4f, 0.7f, 1f), 0.6f), p.x, p.y, p.z, 0, 0.02, 0);
                }
            }
        }
    }

    // ------------------------------------------------------------ desenho no mundo

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        boolean any = false;
        synchronized (LevitateAura.ACTIVE) {
            for (Map.Entry<Integer, LevitateAura.Aura> en : LevitateAura.ACTIVE.entrySet()) {
                LevitateAura.Aura a = en.getValue();
                if (a.fade <= 0 && a.released) continue;
                Entity caster = mc.level.getEntity(en.getKey());
                draw(ps, buf.getBuffer(RenderType.lightning()), a, caster, cam, now, pt);
                any = true;
            }
        }
        if (any) buf.endBatch(RenderType.lightning());
    }

    private static void draw(PoseStack ps, VertexConsumer vc, LevitateAura.Aura a, Entity caster, Vec3 cam, long now, float pt) {
        Matrix4f m = ps.last().pose();
        float[] col = color(caster);
        float k = Math.max(0, Math.min(1, a.fade + (a.released ? -0.2f : 0.25f) * pt));
        Vector3f c = new Vector3f(a.prev).lerp(a.pos, pt).sub((float) cam.x, (float) cam.y, (float) cam.z);
        Quaternionf q = new Quaternionf(a.prevRot).slerp(a.rot, pt);
        float pulse = 0.85f + 0.15f * (float) Math.sin((now + pt) * 0.35);
        // girando (Shift): a aura fica mais forte e mais branca
        float hot = a.rotating ? 1.35f : 1f;

        // brilho colado na coisa: duas cascas de caixa transparentes (somam luz)
        shell(vc, m, c, q, new Vector3f(a.half).add(0.06f, 0.06f, 0.06f), col, 0.13f * k * pulse * hot);
        shell(vc, m, c, q, new Vector3f(a.half).add(0.22f, 0.22f, 0.22f), col, 0.06f * k * pulse * hot);

        RandomSource r = RandomSource.create(Float.floatToIntBits(a.half.x * 7 + a.half.y) * 31L + now / 2);
        // arcos nas 12 arestas (o contorno do objeto estala), alguns apagados de cada vez
        Vector3f h = new Vector3f(a.half).add(0.05f, 0.05f, 0.05f);
        for (int axis = 0; axis < 3; axis++) {
            for (int s = 0; s < 4; s++) {
                if (r.nextFloat() < 0.35f) continue;
                Vector3f p0 = new Vector3f(), p1 = new Vector3f();
                float u = (s & 1) == 0 ? -1 : 1, v = (s & 2) == 0 ? -1 : 1;
                set(p0, axis, -1, u, v, h);
                set(p1, axis, 1, u, v, h);
                jagged(vc, m, q.transform(p0).add(c), q.transform(p1).add(c), r, 0.09f, 0.03f, light(col, 0.55f), 0.85f * k * hot);
            }
        }
        // arcos correndo pelas faces
        float area = a.half.x * a.half.y + a.half.y * a.half.z + a.half.x * a.half.z;
        int arcs = 3 + (int) Math.min(22, area * 2.5f);
        for (int i = 0; i < arcs; i++) {
            Vector3f p = surfacePoint(a.half, r, 0.04f);
            Vector3f prev = q.transform(new Vector3f(p)).add(c);
            Vector3f dir = new Vector3f(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f).normalize();
            int segs = 3 + r.nextInt(4);
            for (int sgm = 0; sgm < segs; sgm++) {
                dir.add((r.nextFloat() - 0.5f) * 1.2f, (r.nextFloat() - 0.5f) * 1.2f, (r.nextFloat() - 0.5f) * 1.2f).normalize();
                p.add(new Vector3f(dir).mul(0.18f + r.nextFloat() * 0.22f));
                clampToSurface(p, a.half, 0.04f + r.nextFloat() * 0.12f);
                Vector3f next = q.transform(new Vector3f(p)).add(c);
                ribbon(vc, m, prev, next, 0.022f, col, 0.75f * k * hot);
                prev = next;
            }
        }
        // fio de energia: das mãos até a coisa, ondulando
        if (caster instanceof LivingEntity le && !a.released) {
            Vector3f from = hands(le, pt).toVector3f().sub((float) cam.x, (float) cam.y, (float) cam.z);
            Vector3f to = closestOnBox(from, c, q, a.half);
            for (int strand = 0; strand < 2; strand++) {
                tendril(vc, m, from, to, RandomSource.create(now / 2 * 7 + strand), (now + pt) * 0.5f + strand * 2.1f, col, 0.7f * k);
            }
        }
    }

    /** Ponto entre as mãos esticadas (com cajado, mais longe), de onde sai o fio. */
    static Vec3 hands(LivingEntity e, float pt) {
        Vec3 eye = e.getEyePosition(pt);
        Vec3 look = e.getViewVector(pt).normalize();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        Vec3 up = right.normalize().cross(look).normalize();
        double reach = MagicCircles.holdingStaff(e) ? 1.6 : 0.95;
        return eye.add(look.scale(reach)).add(up.scale(-0.3));
    }

    private static float[] light(float[] col, float w) {
        return new float[]{col[0] + (1 - col[0]) * w, col[1] + (1 - col[1]) * w, col[2] + (1 - col[2]) * w};
    }

    private static void set(Vector3f p, int axis, float t, float u, float v, Vector3f h) {
        if (axis == 0) p.set(t * h.x, u * h.y, v * h.z);
        else if (axis == 1) p.set(u * h.x, t * h.y, v * h.z);
        else p.set(u * h.x, v * h.y, t * h.z);
    }

    /** Ponto sorteado na superfície da caixa (sorteando a face pelo tamanho), um pouco para fora. */
    private static Vector3f surfacePoint(Vector3f h, RandomSource r, float out) {
        float ax = h.y * h.z, ay = h.x * h.z, az = h.x * h.y, tot = ax + ay + az;
        float pick = r.nextFloat() * tot;
        float sgn = r.nextBoolean() ? 1 : -1;
        float u = r.nextFloat() * 2 - 1, v = r.nextFloat() * 2 - 1;
        if (pick < ax) return new Vector3f(sgn * (h.x + out), u * h.y, v * h.z);
        if (pick < ax + ay) return new Vector3f(u * h.x, sgn * (h.y + out), v * h.z);
        return new Vector3f(u * h.x, v * h.y, sgn * (h.z + out));
    }

    /** Leva o ponto para a casca da caixa (mantém os arcos colados na superfície). */
    private static void clampToSurface(Vector3f p, Vector3f h, float out) {
        p.x = Math.max(-h.x - out, Math.min(h.x + out, p.x));
        p.y = Math.max(-h.y - out, Math.min(h.y + out, p.y));
        p.z = Math.max(-h.z - out, Math.min(h.z + out, p.z));
        float dx = (h.x + out) - Math.abs(p.x), dy = (h.y + out) - Math.abs(p.y), dz = (h.z + out) - Math.abs(p.z);
        if (dx <= dy && dx <= dz) p.x = Math.copySign(h.x + out, p.x);
        else if (dy <= dz) p.y = Math.copySign(h.y + out, p.y);
        else p.z = Math.copySign(h.z + out, p.z);
    }

    private static Vector3f closestOnBox(Vector3f world, Vector3f c, Quaternionf q, Vector3f h) {
        Vector3f local = new Quaternionf(q).conjugate().transform(new Vector3f(world).sub(c));
        local.set(Math.max(-h.x, Math.min(h.x, local.x)), Math.max(-h.y, Math.min(h.y, local.y)), Math.max(-h.z, Math.min(h.z, local.z)));
        return q.transform(local).add(c);
    }

    /** Casca de caixa transparente (as 6 faces, nos dois sentidos). */
    private static void shell(VertexConsumer vc, Matrix4f m, Vector3f c, Quaternionf q, Vector3f h, float[] col, float alpha) {
        if (alpha <= 0.002f) return;
        Vector3f[] v = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            v[i] = q.transform(new Vector3f((i & 1) == 0 ? -h.x : h.x, (i & 2) == 0 ? -h.y : h.y, (i & 4) == 0 ? -h.z : h.z)).add(c);
        }
        int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        for (int[] f : faces) {
            for (int dir = 0; dir < 2; dir++) {
                for (int j = 0; j < 4; j++) {
                    Vector3f p = v[f[dir == 0 ? j : 3 - j]];
                    vc.addVertex(m, p.x, p.y, p.z).setColor(col[0], col[1], col[2], alpha);
                }
            }
        }
    }

    /** Linha em zigue-zague de a até b (um arco elétrico). */
    private static void jagged(VertexConsumer vc, Matrix4f m, Vector3f a, Vector3f b, RandomSource r, float amp, float w, float[] col, float alpha) {
        float len = a.distance(b);
        int segs = Math.max(2, (int) (len / 0.3f));
        Vector3f prev = a;
        for (int i = 1; i <= segs; i++) {
            Vector3f p = new Vector3f(a).lerp(b, i / (float) segs);
            if (i < segs) p.add((r.nextFloat() - 0.5f) * 2 * amp, (r.nextFloat() - 0.5f) * 2 * amp, (r.nextFloat() - 0.5f) * 2 * amp);
            ribbon(vc, m, prev, p, w, col, alpha);
            prev = p;
        }
    }

    /** Fio ondulado das mãos até a coisa: uma senoide que corre, com estalos. */
    private static void tendril(VertexConsumer vc, Matrix4f m, Vector3f a, Vector3f b, RandomSource r, float phase, float[] col, float alpha) {
        Vector3f d = new Vector3f(b).sub(a);
        float len = d.length();
        if (len < 0.2f) return;
        Vector3f n = new Vector3f(d).div(len);
        Vector3f s1 = new Vector3f(n).cross(0, 1, 0);
        if (s1.lengthSquared() < 1e-4f) s1.set(1, 0, 0);
        s1.normalize();
        Vector3f s2 = new Vector3f(n).cross(s1).normalize();
        int segs = Math.max(6, (int) (len * 3));
        Vector3f prev = a;
        for (int i = 1; i <= segs; i++) {
            float t = i / (float) segs;
            float env = (float) Math.sin(t * Math.PI); // preso nas duas pontas, solto no meio
            float w1 = (float) Math.sin(t * 7 + phase) * 0.18f * env, w2 = (float) Math.cos(t * 5 - phase * 1.3f) * 0.12f * env;
            Vector3f p = new Vector3f(a).lerp(b, t).add(new Vector3f(s1).mul(w1)).add(new Vector3f(s2).mul(w2));
            if (i < segs) p.add((r.nextFloat() - 0.5f) * 0.08f, (r.nextFloat() - 0.5f) * 0.08f, (r.nextFloat() - 0.5f) * 0.08f);
            ribbon(vc, m, prev, p, 0.03f * (0.5f + env), col, alpha);
            prev = p;
        }
    }

    /** Fita de a até b virada para a câmera (que está na origem), com miolo claro; nos dois sentidos. */
    private static void ribbon(VertexConsumer vc, Matrix4f m, Vector3f a, Vector3f b, float w, float[] col, float alpha) {
        Vector3f d = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(d).cross(a);
        if (side.lengthSquared() < 1e-8f) return;
        side.normalize();
        for (int layer = 0; layer < 2; layer++) {
            float ww = layer == 0 ? w * 2.4f : w * 0.7f;
            float[] cc = layer == 0 ? col : light(col, 0.8f);
            float al = layer == 0 ? alpha * 0.35f : alpha;
            Vector3f o = new Vector3f(side).mul(ww);
            for (int dir = 0; dir < 2; dir++) {
                Vector3f[] quad = dir == 0
                        ? new Vector3f[]{new Vector3f(a).sub(o), new Vector3f(b).sub(o), new Vector3f(b).add(o), new Vector3f(a).add(o)}
                        : new Vector3f[]{new Vector3f(a).add(o), new Vector3f(b).add(o), new Vector3f(b).sub(o), new Vector3f(a).sub(o)};
                for (Vector3f p : quad) vc.addVertex(m, p.x, p.y, p.z).setColor(cc[0], cc[1], cc[2], al);
            }
        }
    }

    // ------------------------------------------------------------ mãos em primeira pessoa

    /**
     * Em primeira pessoa, enquanto levita: as duas mãos esticadas para a frente, um pouco para dentro, apontando
     * para a coisa (a mira está nela), tremendo de leve. Com cajado, ele vai na mão principal, apontado para a frente.
     */
    /** Quanto o item gira na mão em primeira pessoa para apontar na direção do braço. */
    static float STAFF_TILT = 90f;

    /**
     * Some com a barra laranja de conjuração do Iron's nas nossas magias: elas gastam mana enquanto você segura,
     * não têm tempo fixo para acabar (a duração é você quem escolhe).
     */
    @SubscribeEvent
    public static void onGuiLayer(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre event) {
        if (!CAST_BAR.equals(event.getName()) || !ClientMagicData.isCasting()) return;
        String id = ClientMagicData.getCastingSpellId();
        if (id != null && id.startsWith(AetherGolems.MODID + ":")) event.setCanceled(true);
    }

    private static final net.minecraft.resources.ResourceLocation CAST_BAR =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "cast_bar");

    // receiveCanceled: o Iron's cancela a mão enquanto conjura; a nossa precisa desenhar mesmo assim
    @SubscribeEvent(receiveCanceled = true)
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        // levitando, ou conjurando qualquer magia com o cajado: o braço do cajado aponta para a mira
        if (!ownHands(p)) return;
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        drawHands(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), event.getPartialTick());
    }

    /** Do espaço em que a mão é desenhada (meia volta: +z frente, +x esquerda, y cima) para o mundo, pelos eixos do olhar. */
    static net.minecraft.world.phys.Vec3 viewToWorld(Vector3f v) {
        net.minecraft.client.Camera c = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f f = c.getLookVector(), u = c.getUpVector(), l = c.getLeftVector();
        return new net.minecraft.world.phys.Vec3(
                f.x * v.z + u.x * v.y + l.x * v.x,
                f.y * v.z + u.y * v.y + l.y * v.x,
                f.z * v.z + u.z * v.y + l.z * v.x);
    }

    /**
     * O braço do jogador sempre reto, na pose de fábrica. Não usa o renderHand do jogo: o Player Animator inclina o
     * braço conforme a diferença entre cabeça e corpo, e aí a mão escorregava em volta do cajado ao virar a câmera.
     */
    private static void drawStraightArm(PlayerRenderer renderer, PoseStack ps, MultiBufferSource buf, int light, LocalPlayer p, boolean right) {
        net.minecraft.client.model.PlayerModel<net.minecraft.client.player.AbstractClientPlayer> m = renderer.getModel();
        net.minecraft.client.model.geom.ModelPart arm = right ? m.rightArm : m.leftArm;
        net.minecraft.client.model.geom.ModelPart sleeve = right ? m.rightSleeve : m.leftSleeve;
        arm.resetPose();
        arm.visible = true;
        sleeve.copyFrom(arm);
        sleeve.visible = p.isModelPartShown(right ? net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE
                : net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE);
        net.minecraft.resources.ResourceLocation skin = p.getSkin().texture();
        arm.render(ps, buf.getBuffer(net.minecraft.client.renderer.RenderType.entitySolid(skin)), light,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        if (sleeve.visible) sleeve.render(ps, buf.getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucent(skin)), light,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
    }

    /** Nós desenhamos as mãos em primeira pessoa? (levitando, ou conjurando qualquer magia com o cajado) */
    public static boolean ownHands(@org.jetbrains.annotations.Nullable LocalPlayer p) {
        return p != null && (levitating(p) || (MagicCircles.holdingStaff(p) && StaffPose.casting(p)));
    }

    /**
     * Desenha as mãos em primeira pessoa. Chamado também pelo mixin do GameRenderer: o Player Animator (que o Iron's
     * usa nas animações de conjurar) corta a mão do vanilla antes do evento, então entramos um passo antes dele.
     */
    public static void drawHands(PoseStack ps, MultiBufferSource buf, int light, float partial) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || !(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)) return;
        float time = p.tickCount + partial;
        HumanoidArm main = p.getMainArm();
        boolean staff = MagicCircles.holdingStaff(p);
        for (HumanoidArm arm : HumanoidArm.values()) {
            if (staff && arm != main) continue; // com cajado: só o braço do cajado, apontando para a frente
            boolean right = arm == HumanoidArm.RIGHT;
            float f = right ? 1 : -1;
            float shake = (float) Math.sin(time * 1.7f + f) * 0.006f;
            ps.pushPose();
            // o ombro fica fora da tela, embaixo e do lado; o braço aponta para a frente e um pouco para dentro
            // com cajado o ombro sobe um pouco: o punho segurando o cajado aparece no canto da tela
            ps.translate(f * 0.5f, (staff ? -0.64f : -0.78f) + shake, staff ? -0.62f : -0.7f); // ombro longe da câmera (perto, o braço fica gigante)
            // espaço do modelo do jogador (o desenho de entidade vira X e Y)
            ps.scale(-1, -1, 1);
            Vector3f dir = new Vector3f(f * 0.2f, -0.32f, -1f).normalize(); // para a frente, para dentro e subindo até a mira
            ps.mulPose(new Quaternionf().rotationTo(0, 1, 0, dir.x, dir.y, dir.z));
            ps.mulPose(Axis.YP.rotationDegrees(f * 90 + (float) Math.sin(time * 0.9f) * 1.5f));
            float px = right ? -5 / 16f : 5 / 16f;
            ps.translate(-px, -2 / 16f, 0);
            drawStraightArm(renderer, ps, buf, light, p, right);
            ItemStack stack = arm == main ? p.getMainHandItem() : p.getOffhandItem();
            if (!stack.isEmpty()) {
                // o item na mão, como o vanilla põe na mão do modelo (ItemInHandLayer)
                ps.translate(px, 2 / 16f, 0);
                org.joml.Matrix4f armSpace = new org.joml.Matrix4f(ps.last().pose());
                ps.mulPose(Axis.XP.rotationDegrees(-90));
                ps.mulPose(Axis.YP.rotationDegrees(180));
                ps.translate(f / 16f, 0.125f, -0.625f);
                ItemDisplayContext ctx = right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
                // o cajado continua o braço, passando pelo punho, e a ponta medida vira o lugar do círculo
                net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
                Vector3f fist = armSpace.transformPosition(StaffPose.fistLocal(right));
                Vector3f armDir = armSpace.transformPosition(new Vector3f(0, 1, 0)).sub(armSpace.transformPosition(new Vector3f()));
                boolean aimed = stack.getItem() instanceof io.redspace.ironsspellbooks.item.weapons.StaffItem
                        && StaffPose.align(p, stack, ctx, !right, ps, fist, armDir, new Vector3f(0, 1, 0), StaffPose.TILT_1P,
                        v -> cam.add(viewToWorld(v)),
                        LevitateClient::viewToWorld);
                // sem cajado legível: gira para seguir o braço (aponta para a frente)
                if (!aimed) ps.mulPose(Axis.XP.rotationDegrees(STAFF_TILT));
                mc.getEntityRenderDispatcher().getItemInHandRenderer().renderItem(p, stack,
                        right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND, !right, ps, buf, light);
            }
            ps.popPose();
        }
    }
}
