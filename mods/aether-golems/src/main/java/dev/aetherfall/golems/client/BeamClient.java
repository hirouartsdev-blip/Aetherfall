package dev.aetherfall.golems.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.net.ZoltraakBeam;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Iterator;

/**
 * Desenha o Zoltraak como o feixe do sinalizador, mas deitado na direção da mira: miolo branco listrado correndo,
 * halo violeta em volta. Mais grosso com mais carga; afina até sumir em meio segundo. Na carga cheia, arcos elétricos
 * (como o raio do Minecraft) estalam em volta do feixe.
 */
@EventBusSubscriber(modid = AetherGolems.MODID, value = Dist.CLIENT)
public final class BeamClient {
    private BeamClient() {}

    private static final int WHITE = 0xFFFFFFFF;
    private static final int VIOLET = 0xFFB48CFF;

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
        synchronized (ZoltraakBeam.ACTIVE) {
            for (Iterator<ZoltraakBeam.Beam> it = ZoltraakBeam.ACTIVE.iterator(); it.hasNext(); ) {
                ZoltraakBeam.Beam b = it.next();
                if (b.start < 0) b.start = now;
                float age = (now - b.start) + pt;
                float k = 1f - age / b.life();
                if (k <= 0 || now - b.start > 200) { it.remove(); continue; }
                draw(ps, buf, b, cam, event.getCamera().getLeftVector(), event.getCamera().getUpVector(), k, now, pt);
                any = true;
            }
        }
        if (any) {
            buf.endBatch(RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, false));
            buf.endBatch(RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, true));
            buf.endBatch(RenderType.lightning());
        }
    }

    private static void draw(PoseStack ps, MultiBufferSource buf, ZoltraakBeam.Beam b, Vec3 cam, Vector3f left, Vector3f up,
                             float k, long now, float pt) {
        Vec3 d = b.to.subtract(b.from);
        float len = (float) d.length();
        if (len < 0.1f) return;
        Vec3 n = d.scale(1 / len);
        // começa forte e afina: nos primeiros ticks um "estouro" um pouco mais largo
        float burst = k > 0.85f ? 1f + (k - 0.85f) * 2.5f : 1f;
        float w = b.radius() * (0.2f + 0.8f * k) * burst;
        int h = Math.max(1, (int) Math.ceil(len));

        // a ponta do feixe é um tubo aberto: olhando ao longo dele (da mão, do cajado) daria para ver o oco.
        // Um clarão sólido virado para a câmera tapa a boca do tubo na saída e no impacto.
        VertexConsumer glow = buf.getBuffer(RenderType.lightning());
        flare(ps, glow, b.from.subtract(cam), left, up, w * 1.25f, k);
        flare(ps, glow, b.to.subtract(cam), left, up, w * 1.6f, k);

        ps.pushPose();
        ps.translate(b.from.x - cam.x, b.from.y - cam.y, b.from.z - cam.z);
        ps.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) n.x, (float) n.y, (float) n.z));

        ps.pushPose();
        ps.scale(1, len / h, 1);
        ps.translate(-0.5, 0, -0.5);
        // miolo branco (opaco) com um brilho branco curto; depois o halo violeta largo (o miolo violeta fica escondido)
        BeaconRenderer.renderBeaconBeam(ps, buf, BeaconRenderer.BEAM_LOCATION, pt, 1f, now * 3, 0, h, WHITE, w * 0.5f, w * 0.8f);
        BeaconRenderer.renderBeaconBeam(ps, buf, BeaconRenderer.BEAM_LOCATION, pt, 1f, now * 2, 0, h, VIOLET, w * 0.45f, w * (1.6f + 0.6f * b.charge));
        ps.popPose();

        if (b.charge >= 0.99f) arcs(ps, buf.getBuffer(RenderType.lightning()), b, len, w, k, now);
        ps.popPose();
    }

    /**
     * Clarão redondo e sólido virado para a câmera: miolo branco cheio e um anel violeta em volta, que somem junto
     * com o feixe. Tapa a boca do tubo do feixe (sem ele, de frente, o feixe parece oco).
     */
    private static void flare(PoseStack ps, VertexConsumer vc, Vec3 at, Vector3f left, Vector3f up, float r, float k) {
        Matrix4f m = ps.last().pose();
        float cx = (float) at.x, cy = (float) at.y, cz = (float) at.z;
        // camadas de fora para dentro: halo violeta fraco, violeta, branco (somam luz)
        float[][] layers = {{2.2f, 0.70f, 0.55f, 1f, 0.25f}, {1.35f, 0.80f, 0.68f, 1f, 0.5f}, {0.8f, 1f, 1f, 1f, 0.95f}};
        int seg = 16;
        for (float[] L : layers) {
            float rad = r * L[0], a = L[4] * (0.3f + 0.7f * k);
            for (int i = 0; i < seg; i++) {
                double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
                float c0 = (float) Math.cos(a0) * rad, s0 = (float) Math.sin(a0) * rad;
                float c1 = (float) Math.cos(a1) * rad, s1 = (float) Math.sin(a1) * rad;
                float x0 = cx + left.x * c0 + up.x * s0, y0 = cy + left.y * c0 + up.y * s0, z0 = cz + left.z * c0 + up.z * s0;
                float x1 = cx + left.x * c1 + up.x * s1, y1 = cy + left.y * c1 + up.y * s1, z1 = cz + left.z * c1 + up.z * s1;
                // fatia triangular (quad com o centro repetido), nos dois sentidos
                vc.addVertex(m, cx, cy, cz).setColor(L[1], L[2], L[3], a);
                vc.addVertex(m, x0, y0, z0).setColor(L[1], L[2], L[3], a * 0.35f);
                vc.addVertex(m, x1, y1, z1).setColor(L[1], L[2], L[3], a * 0.35f);
                vc.addVertex(m, cx, cy, cz).setColor(L[1], L[2], L[3], a);
                vc.addVertex(m, cx, cy, cz).setColor(L[1], L[2], L[3], a);
                vc.addVertex(m, x1, y1, z1).setColor(L[1], L[2], L[3], a * 0.35f);
                vc.addVertex(m, x0, y0, z0).setColor(L[1], L[2], L[3], a * 0.35f);
                vc.addVertex(m, cx, cy, cz).setColor(L[1], L[2], L[3], a);
            }
        }
    }

    /** Arcos elétricos em zigue-zague em volta do feixe, sorteados de novo a cada 2 ticks. */
    private static void arcs(PoseStack ps, VertexConsumer vc, ZoltraakBeam.Beam b, float len, float w, float k, long now) {
        Matrix4f m = ps.last().pose();
        RandomSource r = RandomSource.create(b.seed + now / 2);
        int count = 3 + (int) (len / 6);
        float alpha = 0.35f + 0.4f * k;
        for (int a = 0; a < count; a++) {
            float y = r.nextFloat() * len;
            float ang = r.nextFloat() * (float) Math.PI * 2;
            float span = 1.5f + r.nextFloat() * 2.5f;
            int segs = 6;
            Vector3f prev = null;
            for (int s = 0; s <= segs; s++) {
                float t = s / (float) segs;
                // sai do feixe, abre e volta: a ponta do meio vai mais longe
                float rad = w * 0.6f + (float) Math.sin(t * Math.PI) * (0.4f + r.nextFloat() * 0.5f);
                float an = ang + (r.nextFloat() - 0.5f) * 0.9f;
                Vector3f p = new Vector3f((float) Math.cos(an) * rad, y + t * span, (float) Math.sin(an) * rad);
                if (prev != null) segment(vc, m, prev, p, 0.035f, alpha);
                prev = p;
            }
        }
    }

    /** Um traço do arco: duas fitas cruzadas (aparece de qualquer ângulo), cor violeta-clara do raio. */
    private static void segment(VertexConsumer vc, Matrix4f m, Vector3f a, Vector3f b, float t, float alpha) {
        float r = 0.85f, g = 0.78f, bl = 1f;
        for (int i = 0; i < 2; i++) {
            float ox = i == 0 ? t : 0, oz = i == 0 ? 0 : t;
            vc.addVertex(m, a.x - ox, a.y, a.z - oz).setColor(r, g, bl, alpha);
            vc.addVertex(m, b.x - ox, b.y, b.z - oz).setColor(r, g, bl, alpha);
            vc.addVertex(m, b.x + ox, b.y, b.z + oz).setColor(r, g, bl, alpha);
            vc.addVertex(m, a.x + ox, a.y, a.z + oz).setColor(r, g, bl, alpha);
            // o mesmo ao contrário (a fita aparece pelos dois lados)
            vc.addVertex(m, a.x + ox, a.y, a.z + oz).setColor(r, g, bl, alpha);
            vc.addVertex(m, b.x + ox, b.y, b.z + oz).setColor(r, g, bl, alpha);
            vc.addVertex(m, b.x - ox, b.y, b.z - oz).setColor(r, g, bl, alpha);
            vc.addVertex(m, a.x - ox, a.y, a.z - oz).setColor(r, g, bl, alpha);
        }
    }
}
