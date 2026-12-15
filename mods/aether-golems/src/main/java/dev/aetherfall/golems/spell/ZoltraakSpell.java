package dev.aetherfall.golems.spell;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.golem.GolemBody;
import dev.aetherfall.golems.golem.GolemCombat;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import io.redspace.ironsspellbooks.damage.DamageSources;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Zoltraak: a magia ofensiva "comum", um feixe branco-violeta que sai de um círculo mágico na frente da mão.
 * <p>
 * Funciona como um arco: <b>segurando</b> o botão a magia carrega (gasta mana a cada meio segundo, o círculo cresce e
 * as partículas convergem para ele); <b>soltando</b>, dispara com a força acumulada. Um toque é um feixe fino que mal
 * arranha o golem; a carga cheia é um feixe grosso que atravessa o corpo.
 * <p>
 * Atravessa criaturas (fere todas na linha) e, num golem, não quebra: APAGA a matéria numa linha (os blocos somem, não
 * caem) e deixa a magia corroendo o corpo, que quase não se regenera por um tempo. Com pelo menos metade da carga, se
 * o feixe passar por uma <b>junta</b> (pescoço, ombro, cotovelo, quadril, joelho) o membro inteiro é decepado e cai.
 * Passar pelo núcleo fere o núcleo.
 */
public class ZoltraakSpell extends AbstractSpell {
    private static final ResourceLocation ID = AetherGolems.id("zoltraak");
    private static final double RANGE = 48.0;
    /** Carga máxima em 3 s: um pulso de carga a cada 10 ticks (o Iron's cobra a mana em cada um). */
    public static final int CHARGE_TICKS = 60;
    private static final int PULSES = CHARGE_TICKS / 10;
    /** Carga mínima para decepar um membro numa junta. */
    public static final double SEVER_CHARGE = 0.5;

    private final DefaultConfig config = new DefaultConfig()
            .setMinRarity(SpellRarity.UNCOMMON)
            .setSchoolResource(SchoolRegistry.EVOCATION_RESOURCE)
            .setMaxLevel(5)
            .setCooldownSeconds(1.5)
            .build();

    public ZoltraakSpell() {
        // custo de cada meio segundo carregando: um toque custa pouco, a carga cheia custa 6x isso
        this.baseManaCost = 6;
        this.manaCostPerLevel = 2;
        this.baseSpellPower = 6;
        this.spellPowerPerLevel = 2;
        this.castTime = CHARGE_TICKS;
    }

    @Override
    public ResourceLocation getSpellResource() { return ID; }

    @Override
    public DefaultConfig getDefaultConfig() { return config; }

    @Override
    public CastType getCastType() { return CastType.CONTINUOUS; }

    @Override
    public Optional<SoundEvent> getCastStartSound() { return Optional.empty(); }

    @Override
    public Optional<SoundEvent> getCastFinishSound() { return Optional.empty(); }

    /** Pose do anime: braço esticado apontando o cajado (ou a mão) enquanto carrega... */
    @Override
    public io.redspace.ironsspellbooks.api.util.AnimationHolder getCastStartAnimation() {
        return io.redspace.ironsspellbooks.api.spells.SpellAnimations.ONE_HANDED_RAY_CHARGE;
    }

    /** ...e o tranco do disparo. */
    @Override
    public io.redspace.ironsspellbooks.api.util.AnimationHolder getCastFinishAnimation() {
        return io.redspace.ironsspellbooks.api.spells.SpellAnimations.ONE_HANDED_RAY_SHOOT;
    }

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        return List.of(
                Component.translatable("ui.irons_spellbooks.damage", String.format("%.1f", getSpellPower(spellLevel, caster))),
                Component.translatable("ui.aethergolems.zoltraak_depth", (int) depth(spellLevel, 1.0)),
                Component.translatable("ui.aethergolems.zoltraak_suppress", suppressTicks(spellLevel, 1.0) / 20),
                Component.translatable("ui.aethergolems.zoltraak_charge", CHARGE_TICKS / 20, (int) (SEVER_CHARGE * 100)));
    }

    /** Quantos blocos de corpo de golem o feixe atravessa (apagando), pela carga 0..1. */
    private static double depth(int spellLevel, double f) {
        double weak = 1.0 + 0.3 * spellLevel, full = 3.5 + spellLevel;
        return weak + (full - weak) * f;
    }

    /** Espessura do feixe (raio, em blocos) dentro do golem. */
    private static double radius(double f) { return 0.6 + 0.75 * f; }

    /** Por quanto tempo a regeneração do golem fica travada. */
    private static int suppressTicks(int spellLevel, double f) {
        return (int) (40 + (160 + 40 * spellLevel) * f);
    }

    // ---------------------------------------------------------------- carga

    private static final class Charge { int pulses; boolean fullAnnounced; }

    private static final Map<UUID, Charge> CHARGES = new HashMap<>();

    private static double chargeOf(int pulses) {
        return Math.min(1.0, pulses / (double) PULSES);
    }

    /** Cada pulso segurando o botão (mana já cobrada): a carga sobe e o círculo na mão cresce. */
    @Override
    public void onCast(Level level, int spellLevel, LivingEntity caster, CastSource source, MagicData md) {
        if (level instanceof ServerLevel server) {
            Charge c = CHARGES.computeIfAbsent(caster.getUUID(), k -> new Charge());
            c.pulses++;
            double f = chargeOf(c.pulses);
            chargeEffects(server, caster, f, c);
            if (caster instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable(f >= 1 ? "message.aethergolems.zoltraak_full" : "message.aethergolems.zoltraak_charging",
                        (int) Math.round(f * 100)), true);
            }
        }
        super.onCast(level, spellLevel, caster, source, md);
    }

    /** Soltou o botão (ou carregou até o fim, ou a mana acabou): dispara com a força acumulada. */
    @Override
    public void onServerCastComplete(Level level, int spellLevel, LivingEntity caster, MagicData md, boolean cancelled) {
        Charge c = CHARGES.remove(caster.getUUID());
        if (level instanceof ServerLevel server && c != null && c.pulses > 0) fire(server, spellLevel, caster, chargeOf(c.pulses));
        super.onServerCastComplete(level, spellLevel, caster, md, cancelled);
    }

    /** O círculo mágico cresce na frente da mão e partículas convergem para ele; o som sobe de tom com a carga. */
    private static void chargeEffects(ServerLevel level, LivingEntity caster, double f, Charge c) {
        Vec3 look = caster.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(look).normalize();
        // o círculo em si é desenhado no cliente (MagicCircleClient) na ponta do cajado/mão
        Vec3 origin = dev.aetherfall.golems.net.MagicCircles.tip(caster, 1f);
        // partículas vindo de fora para o centro do círculo (a magia juntando força)
        for (int i = 0; i < 4 + 8 * f; i++) {
            double a = level.random.nextDouble() * Math.PI * 2;
            Vec3 from = origin.add(right.scale(Math.cos(a) * 2.2)).add(up.scale(Math.sin(a) * 2.2)).subtract(look.scale(0.4));
            Vec3 v = origin.subtract(from).scale(0.12);
            for (ServerPlayer sp : level.players()) {
                if (sp.distanceToSqr(from) > 64 * 64) continue;
                level.sendParticles(sp, ParticleTypes.END_ROD, true, from.x, from.y, from.z, 0, v.x, v.y, v.z, 1.0);
            }
        }
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                0.8f, (float) (0.7 + 1.1 * f));
        if (f >= 1 && !c.fullAnnounced) {
            c.fullAnnounced = true;
            send(level, ParticleTypes.FLASH, origin, 1, 0);
            level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.0f, 1.8f);
        }
    }

    // ---------------------------------------------------------------- disparo

    private void fire(ServerLevel level, int spellLevel, LivingEntity caster, double f) {
        Vec3 eye = caster.getEyePosition();
        Vec3 look = caster.getLookAngle().normalize();
        // o feixe nasce do círculo mágico, um pouco à frente e abaixo dos olhos (na altura da mão)
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 origin = dev.aetherfall.golems.net.MagicCircles.tip(caster, 1f); // o centro do círculo mágico

        BlockHitResult wall = GolemCombat.clipWorld(level, new ClipContext(eye, eye.add(look.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        double wallT = Math.min(RANGE, wall.getType() == HitResult.Type.BLOCK ? wall.getLocation().distanceTo(eye) : RANGE);

        double[] tg = new double[1];
        GolemCoreEntity golem = GolemCombat.aimedGolem(level, eye, look, wallT + 1.5, null, tg);
        double end = wallT;
        int erased = 0, severed = 0;
        if (golem != null) {
            GolemBody body = golem.getBody();
            double from = tg[0], to = tg[0] + depth(spellLevel, f);
            // juntas primeiro (antes de apagar os blocos, que mexem no corpo): com carga suficiente, decepa
            if (f >= SEVER_CHARGE) severed = severJoints(level, golem, body, eye, look, from - 1, to + 1, f);
            erased = body.eraseAlongRay(level, eye, look, from, to, radius(f));
            body.suppressRegen(suppressTicks(spellLevel, f));
            // passou pelo núcleo? (o feixe é fino: precisa acertar o peito)
            Vector3d c = body.coreWorld(level);
            Vec3 cv = new Vec3(c.x, c.y, c.z).subtract(eye);
            double along = cv.dot(look);
            if (along > 0 && along < to + 1 && cv.subtract(look.scale(along)).length() < 1.4 + radius(f)) {
                DamageSources.applyDamage(golem, (float) (getSpellPower(spellLevel, caster) * (0.6 + 2.4 * f)), getDamageSource(caster));
                level.playSound(null, c.x, c.y, c.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 2.0f, 1.6f);
            }
            end = to; // (a "parede" do raio pode ser o próprio corpo do golem: o feixe atravessa o furo)
            AetherGolems.LOGGER.info("[zoltraak] carga {}%: {} blocos apagados, {} membro(s) decepado(s), regeneração travada {} s",
                    (int) Math.round(f * 100), erased, severed, suppressTicks(spellLevel, f) / 20);
        }

        // criaturas na linha: o feixe atravessa todas até a parede (ou até o fim do furo no golem)
        float dmg = (float) (getSpellPower(spellLevel, caster) * (0.35 + 0.65 * f));
        Vec3 stop = eye.add(look.scale(end));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, stop).inflate(1.5))) {
            if (e == caster || e instanceof GolemCoreEntity || !e.isAlive()) continue;
            if (e.getBoundingBox().inflate(0.2 + 0.3 * f).clip(eye, stop).isEmpty()) continue;
            DamageSources.applyDamage(e, dmg, getDamageSource(caster));
        }

        effects(level, origin, look, right, eye.add(look.scale(end)), golem != null || wall.getType() == HitResult.Type.BLOCK, f);
    }

    /**
     * Decepa os membros cujas juntas o feixe atravessa. A folga para "acertar a junta" cresce com a espessura do feixe
     * e com o tamanho do golem. Devolve quantos membros caíram.
     */
    private static int severJoints(ServerLevel level, GolemCoreEntity golem, GolemBody body, Vec3 eye, Vec3 look,
                                   double from, double to, double f) {
        double tol = 0.9 * Math.max(0.6, body.scale()) + 0.6 * radius(f);
        int n = 0;
        java.util.Set<dev.aetherfall.golems.golem.GolemBlueprint.Part> gone = java.util.EnumSet.noneOf(dev.aetherfall.golems.golem.GolemBlueprint.Part.class);
        for (GolemBody.Joint j : body.joints(level)) {
            if (gone.contains(j.part())) continue;
            Vec3 rel = new Vec3(j.at().x, j.at().y, j.at().z).subtract(eye);
            double t = rel.dot(look);
            if (GolemCombat.DEBUG_AIM) AetherGolems.LOGGER.info("[zoltraak] junta {} em ({}, {}, {}): ao longo {} (faixa {}..{}), longe do feixe {} (tolerância {})",
                    j.part(), String.format("%.1f", j.at().x), String.format("%.1f", j.at().y), String.format("%.1f", j.at().z),
                    String.format("%.1f", t), String.format("%.1f", from), String.format("%.1f", to),
                    String.format("%.2f", rel.subtract(look.scale(t)).length()), String.format("%.2f", tol));
            if (t < from || t > to) continue;
            if (rel.subtract(look.scale(t)).length() > tol) continue;
            Vector3d kick = new Vector3d(look.x, look.y + 0.4, look.z).mul(4 + 6 * f);
            List<GolemBody.Detached> cut = body.sever(level, j.part(), kick);
            for (GolemBody.Detached d : cut) golem.brain().severed(d);
            if (cut.isEmpty()) continue;
            n++;
            switch (j.part()) { // o membro de baixo já foi junto com o de cima
                case UPPER_ARM_LEFT -> gone.add(dev.aetherfall.golems.golem.GolemBlueprint.Part.FOREARM_LEFT);
                case UPPER_ARM_RIGHT -> gone.add(dev.aetherfall.golems.golem.GolemBlueprint.Part.FOREARM_RIGHT);
                case THIGH_LEFT -> gone.add(dev.aetherfall.golems.golem.GolemBlueprint.Part.SHIN_LEFT);
                case THIGH_RIGHT -> gone.add(dev.aetherfall.golems.golem.GolemBlueprint.Part.SHIN_RIGHT);
                default -> {}
            }
            Vector3d p = j.at();
            send(level, ParticleTypes.FLASH, new Vec3(p.x, p.y, p.z), 1, 0);
            send(level, GLOW, new Vec3(p.x, p.y, p.z), 40, 0.8);
            send(level, ParticleTypes.SONIC_BOOM, new Vec3(p.x, p.y, p.z), 1, 0);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 2.0f, 0.6f);
            level.playSound(null, p.x, p.y, p.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.2f, 0.5f);
            AetherGolems.LOGGER.info("[zoltraak] junta acertada: {} decepado", j.part());
        }
        return n;
    }

    private static final DustParticleOptions CORE = new DustParticleOptions(new Vector3f(1f, 0.97f, 1f), 0.9f);
    private static final DustParticleOptions GLOW = new DustParticleOptions(new Vector3f(0.72f, 0.55f, 1f), 1.7f);
    private static final DustParticleOptions RING = new DustParticleOptions(new Vector3f(0.85f, 0.8f, 1f), 0.7f);

    /** Círculo mágico na mão, feixe (miolo branco, brilho violeta; mais grosso com mais carga) e um clarão no fim. */
    private static void effects(ServerLevel level, Vec3 origin, Vec3 look, Vec3 right, Vec3 end, boolean impact, double f) {
        // o feixe em si é desenhado no cliente, como o do sinalizador (ZoltraakBeam / BeamClient);
        // aqui só umas faíscas violeta soltas ao longo dele, que ficam no ar depois que ele some
        dev.aetherfall.golems.net.ZoltraakBeam.send(level, origin, end, (float) f);
        double len = end.distanceTo(origin);
        Vec3 d = end.subtract(origin).normalize();
        double step = 1.6 - 0.8 * f;
        for (double s = 0.5; s < len; s += step) send(level, GLOW, origin.add(d.scale(s)), 1, 0.1 + 0.25 * f);
        if (f >= 1) level.playSound(null, end.x, end.y, end.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.2f, 1.4f);
        if (impact) {
            send(level, ParticleTypes.FLASH, end, 1, 0);
            send(level, GLOW, end, (int) (10 + 30 * f), 0.3 + 0.5 * f);
            send(level, ParticleTypes.END_ROD, end, (int) (6 + 12 * f), 0.3);
            level.playSound(null, end.x, end.y, end.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1.6f, 0.6f);
            level.playSound(null, end.x, end.y, end.z, SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.PLAYERS, 0.5f, 2.0f);
        }
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 1.2f, (float) (2.0 - 0.6 * f));
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.9f, 2.0f);
        if (f >= 1) {
            level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.8f, 1.6f);
            dev.aetherfall.golems.net.CameraShake.send(level, origin.x, origin.y, origin.z, 0.5f, 12f);
        }
    }

    /** Partícula vista de longe (o feixe tem até 48 blocos). */
    private static void send(ServerLevel level, ParticleOptions o, Vec3 p, int count, double spread) {
        for (ServerPlayer sp : level.players()) {
            if (sp.distanceToSqr(p) > 96 * 96) continue;
            level.sendParticles(sp, o, true, p.x, p.y, p.z, count, spread, spread, spread, spread > 0 ? 0.02 : 0);
        }
    }
}
