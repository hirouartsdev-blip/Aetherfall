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
    /** Escudo no alto pelo menos até aqui (não fica subindo e descendo). */
    long shieldUntil;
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
    /** Vai pelo flanco (Pillager); {@link #flankDone}: já chegou e luta solto. */
    public boolean flank, flankDone;
    /** Lutou há pouco (até este tick): não esquece o inimigo a 40 blocos e vai atrás de quem sobrou. */
    public long battleUntil;
    /**
     * Postura mandada (encenação: "esta vila defende, aquele bando ataca"). Sem ela, o grupo decide pelo lugar: em
     * casa defende, na terra do inimigo ataca, longe de tudo é encontro.
     */
    @Nullable public dev.aetherfall.lwe.sim.combat.Posture postureOrder;

    // ---- besteiro do grupo
    int charge, recover;

    // ---- lugar alto (atirador e mago)
    /** Lugar alto escolhido para atirar de cima (nulo: nenhum). */
    @Nullable public Vec3 highSpot;
    long nextHighSearch;

    // ---- portão (ver GateWar)
    /** Tem ordem do portão (defesa ou ataque) até este tick: fica fora das formações comuns. */
    public long gateUntil;
    /** Portão que o atirador/mago defende (procura lugar de tiro perto dele). */
    @Nullable public net.minecraft.core.BlockPos gateFocus;
    /** Quem o mago deve curar (defensor do portão ferido). */
    @Nullable public LivingEntity supportTarget;
    long nextGateHit;

    // ---- Goblin
    int bandPeak;
    long fleeUntil;
    long lastTaunt;
    @Nullable public net.minecraft.world.entity.item.ItemEntity lootTarget;
    public boolean carriesLoot;

    // ---- mago contra golem: número do tiro (pernas, braços, núcleo)
    public int golemShot;
    /** Tiro do mago: parte do golem escolhida, erro da mira, ticks de carga e quanto carregar (-1: magia comum). */
    @Nullable public String aimPart;
    public Vec3 aimError = Vec3.ZERO;
    public int castTicks, chargeWanted = -1;
    /** Mago: última bênção/cura em aliado; aliado escolhido para o reforço desta magia. */
    public long lastSupport = -10_000;
    @Nullable public LivingEntity supportAim;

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
        flank = false;
        shape = Formation.NONE;
        leader = false;
    }
}
