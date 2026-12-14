package dev.aetherfall.golems.spell.command;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import io.redspace.ironsspellbooks.capabilities.magic.TargetEntityCastData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;
import java.util.Optional;

/**
 * Atacar: mirando numa criatura (ou jogador), ela ganha o contorno de alvo e os golens vão até ela e socam.
 * Mirando no chão, eles andam até lá e golpeiam o chão.
 */
public class CommandAttackSpell extends CommandSpell {
    private static final ResourceLocation ID = AetherGolems.id("command_attack");

    public CommandAttackSpell() {
        this.castTime = 8; // conjuração curta, para o contorno do alvo aparecer
    }

    @Override
    public ResourceLocation getSpellResource() { return ID; }

    @Override
    public CastType getCastType() { return CastType.LONG; }

    @Override
    public Vector3f getTargetingColor() { return new Vector3f(1.0f, 0.75f, 0.2f); }

    @Override
    public Optional<SoundEvent> getCastFinishSound() { return Optional.of(SoundEvents.EVOKER_CAST_SPELL); }

    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity caster, MagicData md) {
        int range = GolemConfig.COMMAND_RANGE.get().intValue();
        // mirando no corpo de um golem (que não é só seu): esse é o alvo — o contorno de criatura não pega golens
        if (level instanceof ServerLevel sl && aimedEnemyGolem(sl, caster) != null) return true;
        // tenta pegar uma criatura (mostra o contorno); se não achar, vale o chão
        Utils.preCastTargetHelper(level, caster, md, this, range, 0.35f, false,
                e -> !(e instanceof GolemCoreEntity) && SummonManager.getOwner(e) != caster);
        return true;
    }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity caster, CastSource source, MagicData md) {
        if (level instanceof ServerLevel server) {
            List<GolemCoreEntity> golems = GolemCommands.owned(server, caster).stream()
                    .filter(c -> c.getBody().isAwake()).toList();
            if (golems.isEmpty()) {
                if (caster instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable("message.aethergolems.no_golem"), true);
            } else if (attackGolem(server, caster, golems)) {
                // golem contra golem
            } else if (md.getAdditionalCastData() instanceof TargetEntityCastData data && data.getTarget(server) != null) {
                LivingEntity target = data.getTarget(server);
                for (GolemCoreEntity g : golems) g.brain().attack(target);
                server.sendParticles(ParticleTypes.ANGRY_VILLAGER, target.getX(), target.getY() + target.getBbHeight() + 0.3, target.getZ(), 4, 0.3, 0.2, 0.3, 0);
            } else {
                Vec3 eye = caster.getEyePosition();
                Vec3 end = eye.add(caster.getLookAngle().scale(GolemConfig.COMMAND_RANGE.get()));
                BlockHitResult hit = dev.aetherfall.golems.golem.GolemCombat.clipWorld(level, new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
                if (hit.getType() == HitResult.Type.BLOCK) {
                    Vec3 at = hit.getLocation();
                    GolemCoreEntity g = GolemCommands.lookedAt(server, caster);
                    // golpe no chão: o mais perto do ponto vai (ou o que o mago escolheu)
                    if (g == null) {
                        g = golems.stream().min((a, b) -> Double.compare(a.distanceToSqr(at), b.distanceToSqr(at))).get();
                    }
                    // mirou no chão (na altura dos pés dele): martelada no chão; mirou num bloco acima do chão
                    // (pilar, parede, topo de algo) ou na lateral de um bloco: soco exatamente naquele bloco
                    int ground = dev.aetherfall.golems.golem.Ground.top(level, g.getX(), g.getZ(), g.getBody().root().y);
                    boolean high = hit.getDirection() != net.minecraft.core.Direction.UP || at.y > ground + 1.5;
                    if (high) g.brain().strikeAt(at.subtract(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.3)));
                    else g.brain().slam(at);
                    server.sendParticles(ParticleTypes.ENCHANTED_HIT, at.x, at.y + 0.2, at.z, 20, 0.6, 0.1, 0.6, 0.1);
                }
            }
        }
        super.onCast(level, spellLevel, caster, source, md);
    }

    /**
     * O golem cujo corpo o mago está mirando, se for um alvo válido: de outro dono (ou sem dono), ou um dos seus
     * se o mago estiver agachado (para mandar os outros brigarem com ele).
     */
    static @org.jetbrains.annotations.Nullable GolemCoreEntity aimedEnemyGolem(ServerLevel level, LivingEntity caster) {
        double range = GolemConfig.COMMAND_RANGE.get();
        Vec3 eye = caster.getEyePosition(), look = caster.getLookAngle();
        // a parede mais perto corta a mira
        BlockHitResult wall = dev.aetherfall.golems.golem.GolemCombat.clipWorld(level, new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        double max = wall.getType() == HitResult.Type.BLOCK ? wall.getLocation().distanceTo(eye) + 1.5 : range;
        GolemCoreEntity g = dev.aetherfall.golems.golem.GolemCombat.aimedGolem(level, eye, look, max, null, null);
        if (g == null) return null;
        boolean mine = SummonManager.getOwner(g) == caster;
        return !mine || caster.isShiftKeyDown() ? g : null;
    }

    /** Manda os golens do mago (menos o alvo) atacarem o golem mirado. */
    private static boolean attackGolem(ServerLevel server, LivingEntity caster, List<GolemCoreEntity> golems) {
        GolemCoreEntity enemy = aimedEnemyGolem(server, caster);
        if (enemy == null) return false;
        int n = 0;
        for (GolemCoreEntity g : golems) {
            if (g == enemy) continue;
            g.brain().attack(enemy);
            n++;
        }
        if (n == 0) return false;
        var c = enemy.getBody().coreWorld(server);
        server.sendParticles(ParticleTypes.ANGRY_VILLAGER, c.x, c.y + 8, c.z, 8, 1.5, 0.5, 1.5, 0);
        server.sendParticles(ParticleTypes.ENCHANTED_HIT, c.x, c.y, c.z, 40, 2.0, 3.0, 2.0, 0.2);
        if (caster instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable("message.aethergolems.attack_golem", n), true);
        dev.aetherfall.golems.AetherGolems.LOGGER.info("[golem] comando: {} golem(ns) atacando outro golem", n);
        return true;
    }
}
