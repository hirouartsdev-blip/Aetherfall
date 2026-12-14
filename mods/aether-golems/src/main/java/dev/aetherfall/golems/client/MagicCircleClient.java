package dev.aetherfall.golems.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.net.MagicCircles;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Desenha os círculos mágicos: um anel de runas girando num sentido, o símbolo da escola girando no outro e um
 * segundo anel menor um pouco à frente (dá profundidade, como as camadas de círculos do anime). Abre com um "estalo"
 * (cresce passando um pouco do tamanho e volta) e fecha encolhendo. Tudo somando luz, sem iluminação do mundo.
 */
@EventBusSubscriber(modid = AetherGolems.MODID, value = Dist.CLIENT)
public final class MagicCircleClient {
    private MagicCircleClient() {}

    private static final int OPEN = 6, CLOSE = 7, FLASH = 12;
    private static final ResourceLocation[] RINGS = {tex("anel_0"), tex("anel_1"), tex("anel_2")};

    private static ResourceLocation tex(String n) {
        return ResourceLocation.fromNamespaceAndPath(AetherGolems.MODID, "textures/magic_circle/" + n + ".png");
    }

    /** Escola do Iron's → símbolo e cor (RGB 0..1). */
    private record Style(ResourceLocation motif, float r, float g, float b) {}

    private static final Map<String, Style> STYLES = new HashMap<>();
    static {
        STYLES.put("fire", new Style(tex("fogo"), 1f, 0.5f, 0.15f));
        STYLES.put("ice", new Style(tex("gelo"), 0.5f, 0.88f, 1f));
        STYLES.put("lightning", new Style(tex("raio"), 1f, 0.95f, 0.45f));
        STYLES.put("holy", new Style(tex("sagrado"), 1f, 0.82f, 0.4f));
        STYLES.put("ender", new Style(tex("ender"), 0.78f, 0.35f, 1f));
        STYLES.put("blood", new Style(tex("sangue"), 1f, 0.15f, 0.2f));
        STYLES.put("nature", new Style(tex("natureza"), 0.45f, 1f, 0.4f));
        STYLES.put("eldritch", new Style(tex("eldritch"), 0.25f, 0.9f, 0.78f));
        STYLES.put("evocation", new Style(tex("arcano"), 0.86f, 0.78f, 1f));
    }
    private static final Style DEFAULT = new Style(tex("arcano"), 0.86f, 0.78f, 1f);

    /** Um círculo vivo na tela. */
    private static final class Circle {
        final int entity;
        Style style;
        String spell;
        long start, end = -1; // end: quando começou a fechar
        boolean held;         // magia de segurar (some quando o jogador para de conjurar)
        int ring;

        Circle(int entity) { this.entity = entity; }
    }

    private static final Map<Integer, Circle> CIRCLES = new HashMap<>();

    /** Tem círculo aberto para essa criatura (conjurando ou acabou de lançar)? */
    public static boolean active(int entity) { return CIRCLES.containsKey(entity); }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        update(mc, now);
        if (CIRCLES.isEmpty()) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        for (Circle c : CIRCLES.values()) {
            Entity e = mc.level.getEntity(c.entity);
            if (!(e instanceof LivingEntity le)) continue;
            draw(mc, ps, buf, c, le, cam, now, pt);
        }
        buf.endBatch();
    }

    /** Liga círculos de quem está conjurando, os piscas que chegaram do servidor, e fecha/remove os que acabaram. */
    private static void update(Minecraft mc, long now) {
        for (Player p : mc.level.players()) {
            SyncedSpellData d = ClientMagicData.getSyncedSpellData(p);
            Circle c = CIRCLES.get(p.getId());
            if (d != null && d.isCasting()) {
                if (c == null || c.end >= 0) {
                    c = new Circle(p.getId());
                    c.start = now;
                    CIRCLES.put(p.getId(), c);
                }
                c.held = true;
                c.spell = d.getCastingSpellId();
                c.style = styleOf(c.spell);
                c.ring = Math.floorMod(c.spell.hashCode(), RINGS.length);
            } else if (c != null && c.held && c.end < 0) {
                c.end = now; // parou de conjurar: fecha
            }
        }
        synchronized (MagicCircles.PENDING) {
            for (MagicCircles.Flash f : MagicCircles.PENDING) {
                Circle c = CIRCLES.get(f.entity());
                if (c != null && c.held && c.end < 0) continue; // já está aberto (magia de segurar)
                c = new Circle(f.entity());
                c.start = now;
                c.end = now + FLASH; // abre, fica um instante e fecha
                c.spell = f.spell();
                Style s = STYLES.get(f.school());
                c.style = s != null ? s : DEFAULT;
                c.ring = Math.floorMod(f.spell().hashCode(), RINGS.length);
                CIRCLES.put(f.entity(), c);
            }
            MagicCircles.PENDING.clear();
        }
        for (Iterator<Circle> it = CIRCLES.values().iterator(); it.hasNext(); ) {
            Circle c = it.next();
            if (c.end >= 0 && now > c.end + CLOSE) it.remove();
            else if (mc.level.getEntity(c.entity) == null) it.remove();
        }
    }

    private static Style styleOf(String spellId) {
        try {
            AbstractSpell s = SpellRegistry.getSpell(spellId);
            if (s != null && s.getSchoolType() != null) {
                Style st = STYLES.get(s.getSchoolType().getId().getPath());
                if (st != null) return st;
            }
        } catch (Exception ignored) {
        }
        return DEFAULT;
    }

    private static void draw(Minecraft mc, PoseStack ps, MultiBufferSource buf, Circle c, LivingEntity e, Vec3 cam, long now, float pt) {
        float age = (now - c.start) + pt;
        // abertura com "estalo": passa de 1 e volta
        float open = Math.min(1f, age / OPEN);
        float k = open < 1 ? (float) (Math.sin(open * Math.PI * 0.5) * 1.12) : 1f;
        if (open >= 1 && age < OPEN + 4) k = 1.12f - 0.12f * ((age - OPEN) / 4f);
        float alpha = 1f;
        if (c.end >= 0 && now + pt > c.end) {
            float t = Math.min(1f, ((now + pt) - c.end) / CLOSE);
            k *= 1f - t * 0.6f;
            alpha = 1f - t;
        }
        if (alpha <= 0 || k <= 0) return;

        boolean staff = MagicCircles.holdingStaff(e);
        float size = staff ? 0.75f : 0.55f;
        // Zoltraak: o círculo cresce enquanto carrega (até 3 s)
        if (c.held && "aethergolems:zoltraak".equals(c.spell)) size *= 0.75f + 0.55f * Math.min(1f, age / 60f);
        // em primeira pessoa o círculo do próprio jogador não pode tapar a mira
        boolean firstPerson = e == mc.player && mc.options.getCameraType().isFirstPerson();
        if (firstPerson) alpha *= 0.6f;

        Vec3 look = e.getViewVector(pt).normalize();
        // o círculo nasce logo à frente da ponta de verdade do cajado
        StaffPose.Tip tip = StaffPose.tip(e);
        // virado para onde o mago mira, um pouquinho à frente da cabeça do cajado
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(look).normalize();
        Vec3 pos;
        if (firstPerson && staff) {
            // primeira pessoa: a cabeça do cajado fica logo acima e à direita da mira; o círculo abre ali, um pouco à frente
            double side = e.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
            pos = e.getEyePosition(pt).add(look.scale(1.7)).add(right.scale(0.1 * side)).add(up.scale(0.17)).subtract(cam);
            size *= 0.6f;
        } else {
            pos = (tip != null ? tip.at().add(look.scale(0.2)) : MagicCircles.tip(e, pt)).subtract(cam);
        }

        Style s = c.style;
        float spin = (float) Math.toRadians(age * 2.2);
        Matrix4f m = ps.last().pose();
        // anel de runas, símbolo girando ao contrário, e um anel menor à frente
        quad(buf.getBuffer(RenderType.eyes(RINGS[c.ring])), m, pos, right, up, size * k, spin, s, alpha);
        quad(buf.getBuffer(RenderType.eyes(s.motif())), m, pos.add(look.scale(0.01)), right, up, size * k * 0.82f, -spin * 1.6f, s, alpha);
        quad(buf.getBuffer(RenderType.eyes(RINGS[(c.ring + 1) % RINGS.length])), m, pos.add(look.scale(0.28 * k)), right, up,
                size * k * 0.55f, spin * 2.4f, s, alpha * 0.75f);
    }

    /** Um quadrado com a textura do círculo, no plano (right, up), girado {@code ang}, dos dois lados. */
    private static void quad(VertexConsumer vc, Matrix4f m, Vec3 c, Vec3 right, Vec3 up, float r, float ang, Style s, float a) {
        float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
        Vec3 u = right.scale(cos).add(up.scale(sin)).scale(r);
        Vec3 v = up.scale(cos).subtract(right.scale(sin)).scale(r);
        Vec3 p0 = c.subtract(u).subtract(v), p1 = c.add(u).subtract(v), p2 = c.add(u).add(v), p3 = c.subtract(u).add(v);
        float cr = s.r() * a, cg = s.g() * a, cb = s.b() * a; // aditivo: apagar = escurecer a cor
        vert(vc, m, p0, 0, 1, cr, cg, cb); vert(vc, m, p1, 1, 1, cr, cg, cb); vert(vc, m, p2, 1, 0, cr, cg, cb); vert(vc, m, p3, 0, 0, cr, cg, cb);
        vert(vc, m, p3, 0, 0, cr, cg, cb); vert(vc, m, p2, 1, 0, cr, cg, cb); vert(vc, m, p1, 1, 1, cr, cg, cb); vert(vc, m, p0, 0, 1, cr, cg, cb);
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float v, float r, float g, float b) {
        vc.addVertex(m, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, 1f).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 0, 1);
    }
}
