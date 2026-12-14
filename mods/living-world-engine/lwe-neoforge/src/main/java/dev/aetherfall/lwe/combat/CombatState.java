package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.sim.combat.Formation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * O que cada corpo lembra da luta em grupo (não vai no save: o corpo não é salvo, e a luta recomeça do zero).
 */
public final class CombatState {
    // ---- escudo
    /** Machado desligou o escudo até este tick. */
    long shieldDisabledUntil;
    /** Última vez que o reflexo olhou em volta (o resto do tempo usa o que viu). */
    boolean sawAim, sawProjectile, sawMelee;
    @Nullable LivingEntity shieldFacing;

    // ---- formação (ordem do líder, vale até {@link #orderUntil})
    @Nullable public Vec3 slot;
    public float slotFace;
    public Formation shape = Formation.NONE;
    public Formation.Role role = Formation.Role.MELEE;
    public long orderUntil;
    public boolean leader;

    // ---- besteiro do grupo
    int charge;

    // ---- Goblin
    int bandPeak;
    long fleeUntil;
    long lastTaunt;
    @Nullable public net.minecraft.world.entity.item.ItemEntity lootTarget;
    public boolean carriesLoot;

    // ---- Ogro
    long lastCharge = -10_000;
    int chargeTicks;

    // ---- Simply Swords
    long nextAbility;

    public long nextAbilityTick() { return nextAbility; }
    public void nextAbility(long tick) { nextAbility = tick; }

    /** Tem uma ordem de formação valendo agora. */
    public boolean inFormation(long now) {
        return slot != null && shape != Formation.NONE && now <= orderUntil;
    }

    /** O Goblin está fugindo (o bando perdeu a coragem). */
    public boolean fleeing(long now) {
        return now < fleeUntil;
    }

    public void clearOrder() {
        slot = null;
        shape = Formation.NONE;
        leader = false;
    }
}
