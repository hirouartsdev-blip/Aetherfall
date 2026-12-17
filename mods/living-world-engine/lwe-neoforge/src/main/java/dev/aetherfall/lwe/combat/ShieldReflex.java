package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.combat.CombatStyle;
import dev.aetherfall.lwe.sim.combat.Formation;
import dev.aetherfall.lwe.sim.combat.ShieldSense;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.util.BrainUtils;

/**
 * Escudo como o do jogador (pedido do dono: "detectar quando o inimigo tá mirando com a besta e bloquear com
 * escudo"). Usa o bloqueio do próprio Minecraft: o NPC "usa" o escudo da outra mão ({@code startUsingItem}) e, depois
 * de 5 ticks levantado, golpe e flecha de frente não machucam.
 *
 * <p>Levanta quando um inimigo mira nele (besta ou arco carregando e olhando para ele), quando uma flecha vem na
 * direção dele ou quando um inimigo de perto vai bater; vira o rosto para o perigo (o escudo só cobre a frente).
 * Baixa para contra-atacar quando pode bater e o alvo está ao alcance. Machado desliga o escudo por 5 segundos (ver
 * {@link CombatEvents#onShieldBlock}). A varredura em volta roda a cada 4 ticks por NPC com escudo.
 */
public final class ShieldReflex {
    static final double LOOK = 24, PROJECTILE_LOOK = 16, MELEE_CLOSE = 3.5;
    /** Quanto o escudo fica no alto depois de levantar (1,5 s). */
    static final int HOLD = 30;

    private ShieldReflex() {}

    public static void tick(CivilianBody b, CombatState st) {
        if (!(b.level() instanceof ServerLevel level)) return;
        boolean shield = CombatRoles.hasShield(b);
        if (!shield || b.retreating() || !b.isFighter()) {
            lower(b);
            return;
        }
        long now = level.getGameTime();
        if (b.tickCount % 4 == 0) look(b, st, level);
        LivingEntity t = b.getTarget();
        boolean canStrike = !BrainUtils.hasMemory(b, MemoryModuleType.ATTACK_COOLING_DOWN);
        boolean inReach = t != null && t.isAlive() && b.isWithinMeleeAttackRange(t);
        boolean disabled = now < st.shieldDisabledUntil;
        // O disciplinado (Villager) e quem está na parede de escudos seguram o escudo esperando o inimigo chegar.
        boolean defensive = CombatRoles.style(b) == CombatStyle.DISCIPLINED
                || st.inFormation(now) && st.role == Formation.Role.SHIELD && st.shape != Formation.WEDGE;
        // Na tartaruga, o escudo fica sempre no alto.
        boolean testudo = st.inFormation(now) && st.shape == Formation.TESTUDO && st.role == Formation.Role.SHIELD;
        boolean nearTarget = t != null && t.isAlive() && b.distanceToSqr(t) < 5 * 5;
        // Perigo de perto: alguém colado (3,5 blocos); o disciplinado conta também o alvo chegando (5 blocos); o
        // agressivo só quando o próprio golpe está recarregando.
        boolean close = testudo || st.sawMelee || (defensive ? nearTarget : inReach && !canStrike);
        var sense = new ShieldSense.Sense(st.sawAim, st.sawProjectile, close, canStrike, inReach, disabled);
        boolean raised = b.isUsingItem() && b.getUsedItemHand() == InteractionHand.OFF_HAND;
        boolean want = ShieldSense.raise(sense);
        // Levantou: segura no alto pelo menos {@link #HOLD} ticks (sem ficar subindo e descendo toda hora conforme o
        // arqueiro mira e desmira). Só desce antes para bater, ou se o machado desligou.
        if (want) st.shieldUntil = now + HOLD;
        else if (!disabled && now < st.shieldUntil && !(inReach && canStrike)) want = true;
        slow(b, want);
        if (want) {
            if (!raised) b.startUsingItem(InteractionHand.OFF_HAND);
            LivingEntity face = st.shieldFacing != null && st.shieldFacing.isAlive() ? st.shieldFacing : t;
            if (face != null) {
                // O escudo cobre o lado para onde a cabeça olha: vira para o perigo.
                b.getLookControl().setLookAt(face, 60f, 30f);
                double dx = face.getX() - b.getX(), dz = face.getZ() - b.getZ();
                float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
                b.setYHeadRot(yaw);
                if (!b.getNavigation().isInProgress()) b.setYBodyRot(yaw);
            }
        } else lower(b);
    }

    private static final net.minecraft.resources.ResourceLocation SHIELD_WALK =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(dev.aetherfall.lwe.LivingWorld.MOD_ID, "shield_walk");

    /** Escudo levantado: anda devagar, como o jogador defendendo. */
    static void slow(CivilianBody b, boolean raised) {
        var speed = b.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        boolean has = speed.hasModifier(SHIELD_WALK);
        if (raised && !has) speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(SHIELD_WALK,
                dev.aetherfall.lwe.sim.combat.Tactics.SHIELD_WALK - 1, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else if (!raised && has) speed.removeModifier(SHIELD_WALK);
    }

    static void lower(CivilianBody b) {
        slow(b, false);
        if (b.isUsingItem() && b.getUsedItemHand() == InteractionHand.OFF_HAND && b.getUseItem().is(net.minecraft.world.item.Items.SHIELD))
            b.stopUsingItem();
    }

    /** O NPC vai bater: o escudo desce (ninguém golpeia de escudo levantado). */
    public static void onStrike(CivilianBody b) {
        lower(b);
    }

    /** Machado acertou o escudo: desliga por 5 segundos, com o som do jogo. */
    static void disable(CivilianBody b) {
        b.combat.shieldDisabledUntil = b.level().getGameTime() + ShieldSense.AXE_DISABLE_TICKS;
        lower(b);
        b.level().playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.SHIELD_BREAK, b.getSoundSource(), 0.8f,
                0.8f + b.getRandom().nextFloat() * 0.4f);
    }

    private static void look(CivilianBody b, CombatState st, ServerLevel level) {
        st.sawAim = st.sawProjectile = st.sawMelee = false;
        st.shieldFacing = null;
        Vec3 eye = b.getEyePosition();
        double bestAim = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(LOOK, 8, LOOK),
                e -> e != b && e.isAlive() && hostile(b, e))) {
            double d = e.distanceToSqr(b);
            if (aiming(e) && aimsAt(e, eye) && d < bestAim) {
                bestAim = d;
                st.sawAim = true;
                st.shieldFacing = e;
            }
            if (d < MELEE_CLOSE * MELEE_CLOSE && !st.sawAim) {
                st.sawMelee = true;
                if (st.shieldFacing == null) st.shieldFacing = e;
            }
        }
        for (Projectile p : level.getEntitiesOfClass(Projectile.class, b.getBoundingBox().inflate(PROJECTILE_LOOK),
                p -> p.isAlive() && p.getDeltaMovement().lengthSqr() > 0.04)) {
            if (p.getOwner() instanceof CivilianBody c && (c == b || c.isAlly(b))) continue;
            Vec3 rel = p.position().subtract(b.getX(), b.getY(0.6), b.getZ()), v = p.getDeltaMovement();
            if (ShieldSense.incoming(rel.x, rel.y, rel.z, v.x, v.y, v.z, 1.3, 25)) {
                st.sawProjectile = true;
                if (p.getOwner() instanceof LivingEntity o) st.shieldFacing = o;
                break;
            }
        }
    }

    /** Inimigo para este NPC: ameaça para ele, ou já mirando/brigando com ele (jogador que atacou, mob com ele de alvo). */
    static boolean hostile(CivilianBody b, LivingEntity e) {
        if (e instanceof CivilianBody c && c.isAlly(b)) return false;
        if (b.isThreat(e)) return true;
        if (e instanceof Mob m && m.getTarget() == b) return true;
        return e == b.getTarget() || e == b.getLastHurtByMob();
    }

    /** Está carregando ou segurando pronta uma besta, ou puxando um arco. */
    static boolean aiming(LivingEntity e) {
        if (e instanceof CrossbowAttackMob && e instanceof net.minecraft.world.entity.monster.Pillager p && p.isChargingCrossbow()) return true;
        if (e instanceof CivilianBody c && c.combat.charge > 0) return true;
        if (e instanceof CivilianBody c && c.archer.charge() > 0) return true;
        ItemStack using = e.isUsingItem() ? e.getUseItem() : ItemStack.EMPTY;
        if (using.getItem() instanceof BowItem || using.getItem() instanceof CrossbowItem) return true;
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = e.getItemInHand(h);
            if (s.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(s)) return true;
        }
        return false;
    }

    /** A mira de {@code e} passa por {@code eye}. */
    static boolean aimsAt(LivingEntity e, Vec3 eye) {
        Vec3 look = e.getViewVector(1f), to = eye.subtract(e.getEyePosition());
        return ShieldSense.aimedAt(look.x, look.y, look.z, to.x, to.y, to.z);
    }
}
