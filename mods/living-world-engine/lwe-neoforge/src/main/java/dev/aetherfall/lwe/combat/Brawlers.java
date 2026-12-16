package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.LweEntities;
import dev.aetherfall.lwe.sim.combat.Tactics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Goblins e Ogros não fazem formação: "eles são mais desajeitados" (dono, 2026-12-14). Cada um luta do seu jeito.
 *
 * <p><b>Goblin (bando).</b> Valente só em bando: todos atacam o mesmo alvo, espalhados em volta dele (enxame). Quando o
 * bando perde 40% de quem começou, ou fica em menos gente que o inimigo, todos fogem gritando; voltam quando o bando se
 * junta de novo em mais gente. Provocam de longe (pulam, batem a arma, fazem careta) e, sem briga, pegam coisas do
 * chão (só o que não foi jogado por jogador; vai na mão livre e cai se o Goblin morrer).
 *
 * <p><b>Ogro (bruto).</b> Sozinho e sem ordem: escolhe o próprio alvo (o mais forte por perto), faz investida quando o
 * alvo está a meia distância (ronco e corrida) e o golpe pega também quem está em volta do alvo (ver
 * {@link CombatEvents}).
 */
public final class Brawlers {
    private static final ResourceLocation CHARGE = ResourceLocation.fromNamespaceAndPath(dev.aetherfall.lwe.LivingWorld.MOD_ID, "ogre_charge");

    private Brawlers() {}

    // ------------------------------------------------------------------ Goblin

    static void goblin(CivilianBody b, CombatState st, ServerLevel level) {
        if (!b.isFighter()) return;
        long now = level.getGameTime();
        if (st.fleeing(now)) {
            if (b.tickCount % 10 == 0) keepFleeing(b, st, level, now);
            return;
        }
        LivingEntity t = b.getTarget();
        if (t == null || !t.isAlive()) {
            st.bandPeak = 0;
            if (b.tickCount % 20 == 7 && dev.aetherfall.lwe.core.LweConfig.GOBLIN_LOOT.get()) loot(b, st, level);
            return;
        }
        if (b.tickCount % 10 != 0) return;
        List<CivilianBody> band = band(b, level);
        int enemies = enemies(b, level);
        st.bandPeak = Math.max(st.bandPeak, band.size());
        if (Tactics.swarmBreaks(st.bandPeak, band.size(), enemies)) {
            // Perdeu a coragem: larga tudo e corre. O bando inteiro vê a mesma coisa e corre junto.
            st.fleeUntil = now + 140 + b.getRandom().nextInt(60);
            b.dropTarget();
            level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.PIGLIN_RETREAT, b.getSoundSource(), 1f, 1.5f);
            level.sendParticles(ParticleTypes.SPLASH, b.getX(), b.getY() + 2.0, b.getZ(), 6, 0.2, 0.1, 0.2, 0.05);
            runAway(b, level);
            dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} (Goblin) foge: bando {} de {}, inimigos {}", b.getName().getString(),
                    band.size(), st.bandPeak, enemies);
            return;
        }
        // Enxame: todos no mesmo alvo, o que mais Goblins do bando já atacam (empate: o mais ferido).
        LivingEntity focus = focus(band, t);
        if (focus != t && focus.distanceToSqr(b) < 16 * 16) b.engage(focus);
        // Provocação: de longe, pula, bate a arma e faz careta.
        double d = Math.sqrt(b.distanceToSqr(t));
        if (d > 3.5 && d < 10 && now - st.lastTaunt > 80 && b.getRandom().nextFloat() < 0.35f) {
            st.lastTaunt = now;
            if (b.onGround()) b.getJumpControl().jump();
            b.swing(InteractionHand.MAIN_HAND);
            b.getLookControl().setLookAt(t, 30f, 30f);
            level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.PIGLIN_JEALOUS, b.getSoundSource(), 1f, 1.6f);
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, b.getX(), b.getY() + 1.6, b.getZ(), 2, 0.3, 0.2, 0.3, 0);
        }
    }

    /** Goblins lutadores da mesma facção a até 16 blocos (inclui ele). */
    static List<CivilianBody> band(CivilianBody b, ServerLevel level) {
        return level.getEntitiesOfClass(CivilianBody.class, b.getBoundingBox().inflate(16, 6, 16),
                c -> c.isAlive() && c.isFighter() && (c == b || c.isAlly(b)) && c.getType() == LweEntities.GOBLIN.get()
                        && !c.combat.fleeing(level.getGameTime()));
    }

    static int enemies(CivilianBody b, ServerLevel level) {
        return level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(16, 6, 16),
                e -> e != b && e.isAlive() && ShieldReflex.hostile(b, e) && !(e instanceof net.minecraft.world.entity.player.Player p && (p.isCreative() || p.isSpectator()))).size();
    }

    static LivingEntity focus(List<CivilianBody> band, LivingEntity mine) {
        Map<LivingEntity, Integer> votes = new HashMap<>();
        for (CivilianBody g : band) {
            LivingEntity t = g.getTarget();
            if (t != null && t.isAlive()) votes.merge(t, 1, Integer::sum);
        }
        return votes.entrySet().stream()
                .max(Comparator.<Map.Entry<LivingEntity, Integer>>comparingInt(Map.Entry::getValue)
                        .thenComparingDouble(e -> -e.getKey().getHealth()))
                .map(Map.Entry::getKey).orElse(mine);
    }

    /** Lugar do Goblin no enxame: espalhado em volta do alvo, cada um de um lado. Já colado no alvo: luta normal. */
    @Nullable
    static Vec3 swarmGoal(CivilianBody b, LivingEntity t) {
        if (b.distanceToSqr(t) < 2.4 * 2.4 || !(b.level() instanceof ServerLevel level)) return null;
        List<CivilianBody> same = level.getEntitiesOfClass(CivilianBody.class, t.getBoundingBox().inflate(16, 6, 16),
                c -> c.isAlive() && c.getTarget() == t && c.getType() == LweEntities.GOBLIN.get() && (c == b || c.isAlly(b)));
        if (same.size() < 2) return null;
        same.sort(Comparator.comparing(net.minecraft.world.entity.Entity::getUUID));
        double cx = 0, cz = 0;
        for (CivilianBody c : same) {
            cx += c.getX();
            cz += c.getZ();
        }
        double base = Math.atan2(cz / same.size() - t.getZ(), cx / same.size() - t.getX());
        double a = Tactics.swarmAngle(same.indexOf(b), same.size(), base);
        return new Vec3(t.getX() + Math.cos(a) * 1.5, t.getY(), t.getZ() + Math.sin(a) * 1.5);
    }

    private static void keepFleeing(CivilianBody b, CombatState st, ServerLevel level, long now) {
        if (b.getTarget() != null) b.dropTarget();
        if (now + 10 >= st.fleeUntil) {
            // Acabou o fôlego: o bando se juntou de novo em mais gente? Volta. Senão, continua indo para casa.
            List<CivilianBody> band = level.getEntitiesOfClass(CivilianBody.class, b.getBoundingBox().inflate(10, 4, 10),
                    c -> c.isAlive() && c.isFighter() && (c == b || c.isAlly(b)) && c.getType() == LweEntities.GOBLIN.get());
            if (Tactics.swarmRallies(band.size(), enemies(b, level))) {
                st.fleeUntil = 0;
                st.bandPeak = band.size();
                level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.PIGLIN_ANGRY, b.getSoundSource(), 1f, 1.5f);
                return;
            }
            st.fleeUntil = now + 60;
        }
        if (!b.getNavigation().isInProgress()) runAway(b, level);
    }

    private static void runAway(CivilianBody b, ServerLevel level) {
        // Para casa, se a vila está perto; senão, para longe dos inimigos.
        Vec3 home = b.persona().flatMap(p -> b.sim().flatMap(s -> s.homeOf(p)))
                .map(h -> new Vec3(h.center().x(), b.getY(), h.center().z()))
                .filter(c -> c.distanceToSqr(b.position()) < 80 * 80 && c.distanceToSqr(b.position()) > 8 * 8).orElse(null);
        Vec3 to = home;
        if (to == null) {
            Vec3 threat = null;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(16, 6, 16),
                    e -> e != b && e.isAlive() && ShieldReflex.hostile(b, e))) {
                threat = threat == null ? e.position() : threat.add(e.position()).scale(0.5);
            }
            if (threat == null) return;
            to = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(b, 14, 6, threat);
            if (to == null) to = b.position().add(b.position().subtract(threat).multiply(1, 0, 1).normalize().scale(10));
        }
        b.walkExactlyTo(to, 1.4f);
    }

    /** Sem briga, o Goblin cata coisas do chão perto dele (só o que ninguém jogou: não rouba do jogador). */
    private static void loot(CivilianBody b, CombatState st, ServerLevel level) {
        if (!b.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
            st.lootTarget = null;
            return;
        }
        ItemEntity it = st.lootTarget;
        if (it == null || !it.isAlive()) {
            it = null;
            double best = 8 * 8;
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, b.getBoundingBox().inflate(8, 3, 8),
                    e -> e.isAlive() && e.getAge() > 40 && !e.hasPickUpDelay() && !thrown(e))) {
                double d = e.distanceToSqr(b);
                if (d < best && level.getNearestPlayer(e, 3) == null) {
                    best = d;
                    it = e;
                }
            }
            st.lootTarget = it;
        }
        if (it == null) return;
        if (b.distanceToSqr(it) < 1.8 * 1.8) {
            b.setItemSlot(EquipmentSlot.OFFHAND, it.getItem().copy());
            b.setDropChance(EquipmentSlot.OFFHAND, 2f); // cai inteiro se ele morrer
            st.carriesLoot = true;
            b.take(it, it.getItem().getCount());
            it.discard();
            st.lootTarget = null;
            level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.ITEM_PICKUP, b.getSoundSource(), 0.6f, 1.4f);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, b.getX(), b.getY() + 1.4, b.getZ(), 3, 0.2, 0.2, 0.2, 0);
        } else b.walkExactlyTo(it.position(), 1.0f);
    }

    /** Item jogado por alguém (jogador, mesmo desconectado): Goblin não pega. */
    static boolean thrown(ItemEntity e) {
        if (e.getOwner() != null) return true;
        var tag = new net.minecraft.nbt.CompoundTag();
        e.saveWithoutId(tag);
        return tag.contains("Thrower");
    }

    // ------------------------------------------------------------------ Ogro

    static void ogre(CivilianBody b, CombatState st, ServerLevel level) {
        if (!b.isFighter()) return;
        long now = level.getGameTime();
        var speed = b.getAttribute(Attributes.MOVEMENT_SPEED);
        if (st.chargeTicks > 0) {
            LivingEntity t = b.getTarget();
            st.chargeTicks--;
            if (t != null && t.isAlive() && b.distanceToSqr(t) < 2.6 * 2.6) {
                // Trombada: derruba e empurra longe.
                t.hurt(level.damageSources().mobAttack(b), (float) b.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.6f);
                Vec3 push = t.position().subtract(b.position()).multiply(1, 0, 1).normalize();
                t.knockback(1.6, -push.x, -push.z);
                level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.RAVAGER_ATTACK, b.getSoundSource(), 1f, 0.8f);
                level.sendParticles(ParticleTypes.EXPLOSION, t.getX(), t.getY() + 1, t.getZ(), 1, 0, 0, 0, 0);
                st.chargeTicks = 0;
            }
            if (st.chargeTicks == 0 && speed != null) speed.removeModifier(CHARGE);
            return;
        }
        if (b.tickCount % 10 != 0) return;
        // Sem ordem: troca para o inimigo mais forte por perto (o maior desafio).
        LivingEntity t = b.getTarget();
        if (t != null && b.getRandom().nextFloat() < 0.25f) {
            LivingEntity big = level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(10, 4, 10),
                            e -> e != b && e.isAlive() && b.isThreat(e))
                    .stream().max(Comparator.comparingDouble(LivingEntity::getMaxHealth)).orElse(t);
            if (big != t && big.getMaxHealth() > t.getMaxHealth() + 4) b.engage(t = big);
        }
        if (t == null || !t.isAlive() || b.retreating()) return;
        double d = Math.sqrt(b.distanceToSqr(t));
        if (Tactics.ogreCharges(d, now, st.lastCharge) && b.hasLineOfSight(t)) {
            st.lastCharge = now;
            st.chargeTicks = 40;
            if (speed != null && !speed.hasModifier(CHARGE))
                speed.addTransientModifier(new AttributeModifier(CHARGE, 0.8, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.RAVAGER_ROAR, b.getSoundSource(), 1.2f, 0.9f);
            level.sendParticles(ParticleTypes.CLOUD, b.getX(), b.getY() + 0.2, b.getZ(), 8, 0.4, 0.05, 0.4, 0.02);
        }
    }

    /** Golpe do Ogro: pega também quem está em volta do alvo (inimigos; aliados não). */
    static void splash(CivilianBody ogre, LivingEntity victim, float amount) {
        if (!(ogre.level() instanceof ServerLevel level)) return;
        double r = Tactics.OGRE_SPLASH_RADIUS;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, victim.getBoundingBox().inflate(r, 1, r),
                e -> e != ogre && e != victim && e.isAlive() && ogre.isThreat(e))) {
            e.hurt(level.damageSources().mobAttack(ogre), amount * Tactics.OGRE_SPLASH);
            Vec3 push = e.position().subtract(victim.position()).multiply(1, 0, 1);
            if (push.lengthSqr() > 1e-4) e.knockback(0.6, -push.normalize().x, -push.normalize().z);
        }
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, victim.getX(), victim.getY(0.5), victim.getZ(), 3, 0.8, 0.2, 0.8, 0);
    }
}
