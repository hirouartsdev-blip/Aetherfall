package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.magic.Circle;
import dev.aetherfall.lwe.sim.magic.MagicService;
import dev.aetherfall.lwe.sim.magic.SpellInfo;
import dev.aetherfall.lwe.sim.magic.SpellInfo.Role;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * O mago em luta. Fica a meia distância (6 a 14 blocos), olha o alvo e lança as magias que sabe:
 * <ul>
 *   <li>vida abaixo da metade: cura ou proteção, se souber;</li>
 *   <li>sem ajudantes invocados há um tempo: invoca, se souber (nunca a bordo: o ajudante cairia da nave);</li>
 *   <li>o resto do tempo: ataque.</li>
 * </ul>
 * Entre uma magia e outra espera um pouco (menos quanto maior o grau), e cada magia tem o seu tempo de espera.
 * Cada magia lançada em luta dá experiência ao mago ({@link MagicService#practice}).
 *
 * <p><b>A bordo de uma nave</b>: não usa magias de mover nem de invocar, e só lança se a linha até o alvo não passa
 * por um bloco da própria nave. Aliados nunca são feridos: o Iron's e o Living World conferem a facção no dano.
 */
public final class MageCombat {
    static final double NEAR = 6, FAR = 14;
    /** Até onde o mago lança no plano (a vantagem de altura aumenta). */
    public static final double CAST_RANGE = FAR + 6;
    /** Alcance a bordo de nave: o de rodear de costado (50 blocos entre os cascos) com folga. */
    public static final double ABOARD_RANGE = 56;
    /** Espera entre magias por grau (Aprendiz ... Arquimago). */
    static final int[] GAP = {50, 40, 30, 24, 18};

    private MageCombat() {}

    /** Estado do mago em luta (não é salvo). */
    public static final class State {
        final Map<String, Long> ready = new HashMap<>();
        long next;
        long summonedAt = -100000;
        boolean casting;
        @Nullable LivingEntity castTarget;
        /** Mana do mago (9.1): cada magia gasta; sem mana, recua e descansa. */
        public final dev.aetherfall.lwe.sim.magic.ManaPool mana = new dev.aetherfall.lwe.sim.magic.ManaPool();
    }

    public static boolean isMage(CivilianBody b) {
        return MagicService.isMage(b.profession());
    }

    /** Uma vez por tick, no servidor, para quem é mago. */
    public static void tick(CivilianBody b, ServerLevel level, WorldSim sim) {
        State st = b.mageState();
        Spellcaster caster = Spellcaster.get();
        LivingEntity target = b.getTarget();
        if (b.tickCount % 20 == 0) regen(b, st, sim);
        // Em qualquer luta (não só no portão): o aliado lutador mais ferido por perto é quem o mago cura primeiro.
        if (b.tickCount % 20 == 5 && b.combat.gateUntil <= level.getGameTime()) b.combat.supportTarget = mostHurtAlly(b, level);
        // Esgotado: larga a luta, recua para longe do inimigo e só volta com metade da mana.
        if (st.mana.exhausted() && !st.casting) {
            if (target != null) {
                if (b.tickCount % 10 == 0 && !b.onDuty()) {
                    Vec3 away = b.position().subtract(target.position()).multiply(1, 0, 1);
                    if (away.lengthSqr() < 1e-3) away = new Vec3(1, 0, 0);
                    away = away.normalize().scale(10);
                    b.getNavigation().moveTo(b.getX() + away.x, b.getY(), b.getZ() + away.z, 1.15);
                }
                b.dropTarget();
            }
            return;
        }
        // Golem inimigo por perto: é o alvo do mago (o maior perigo); o raio mira nas juntas dele (combate tático).
        if (b.tickCount % 20 == 7 && !st.casting && (target == null || !dev.aetherfall.lwe.combat.GolemSupport.isGolem(target))) {
            for (LivingEntity g : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(40, 24, 40),
                    dev.aetherfall.lwe.combat.GolemSupport::isGolem)) {
                if (dev.aetherfall.lwe.combat.GolemSupport.hostile(b, g)) {
                    b.engage(g);
                    target = g;
                    break;
                }
            }
        }
        if (st.casting) {
            if (target != null && !target.isAlive()) target = null;
            if (target != null && dev.aetherfall.lwe.combat.GolemSupport.isGolem(target))
                dev.aetherfall.lwe.combat.GolemSupport.aimAtPart(b, target);
            // Zoltraak: solta o raio quando chega na força que o mago escolheu para este tiro.
            if (dev.aetherfall.lwe.combat.GolemSupport.release(b)) {
                caster.cancel(b, level);
                st.casting = false;
                b.combat.chargeWanted = -1;
                return;
            }
            st.casting = caster.tick(b, level, st.castTarget == b ? b : target);
            if (st.casting && st.castTarget != b && target == null) {
                caster.cancel(b, level);
                st.casting = false;
            }
            // Raio contínuo e um aliado entrou na frente: corta o raio (combate tático: cuidado com os aliados).
            if (st.casting && st.castTarget != b && target != null && dev.aetherfall.lwe.combat.FireLine.allyInTheWay(b, target)) {
                caster.cancel(b, level);
                st.casting = false;
                dev.aetherfall.lwe.combat.FireLine.sidestep(b, target);
            }
            if (st.casting) {
                b.getNavigation().stop();
                return;
            }
        }
        // Mago golemante: desperta o Golem da Natureza (Aether Golems) e manda o golem atacar.
        if (!st.casting && Golemancy.tick(b, level, sim)) return;
        if (target == null || !target.isAlive() || b.retreating()) return;
        Persona p = b.persona().orElse(null);
        if (p == null) return;
        double d = Math.sqrt(b.distanceToSqr(target));
        UUID ship = ShipLine.shipOf(b);
        // Vantagem de altura: no muro, na torre ou no morro o mago alcança mais longe (e embaixo, menos).
        double hf = dev.aetherfall.lwe.sim.combat.HighGround.factor(b.getY() - target.getY(), dev.aetherfall.lwe.core.LweConfig.highGround());
        // Todos os magos mantêm distância (combate tático); a bordo, ou segurando um lugar alto/posto, o jeito antigo
        // (o espaçamento tirava o mago de cima do muro).
        if (ship != null || dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(b) || !dev.aetherfall.lwe.combat.MageSpacing.position(b, target))
            position(b, target, d, ship != null, hf);
        b.getLookControl().setLookAt(target, 30f, 30f);
        long now = level.getGameTime();
        // A bordo de nave a luta é de longe (de amurada a amurada): até 56 blocos.
        // Alcance pelo chão (o núcleo do golem fica no alto); com o combate tático o mago fica a 14–20 e lança até 26.
        double flat = Math.sqrt(Math.pow(target.getX() - b.getX(), 2) + Math.pow(target.getZ() - b.getZ(), 2));
        double reach = (dev.aetherfall.lwe.core.LweConfig.COMBAT_TACTICS.get() ? dev.aetherfall.lwe.combat.MageSpacing.MAX + 6 : FAR + 6) * hf;
        // O núcleo do golem fica dentro do corpo dele: contra golem basta enxergar o golem (não o núcleo).
        boolean sees = b.hasLineOfSight(target) || dev.aetherfall.lwe.combat.GolemSupport.isGolem(target);
        if (now < st.next || (ship != null ? d > ABOARD_RANGE : flat > reach) || !sees) return;

        MagicService magic = sim.magic();
        Circle circle = magic.circle(p);
        List<SpellInfo> known = new ArrayList<>(magic.usable(p));
        boolean builtin = magic.catalog().isEmpty();
        if (builtin) known.addAll(PotionCaster.builtin());
        // Só o que cabe na mana. Nada cabe: esgotou.
        Circle c0 = circle;
        List<SpellInfo> affordable = new ArrayList<>();
        for (SpellInfo s : known) {
            int l = builtin ? 1 + circle.ordinal() / 2 : magic.levelOf(p, s);
            if (st.mana.canPay(c0, caster.manaCost(s, l))) affordable.add(s);
        }
        if (affordable.isEmpty() && !known.isEmpty()) {
            if (st.mana.exhaust()) exhausted(b, level);
            return;
        }
        // Combate tático: escolha pela forma de cada magia, sem ferir aliados (SpellTactics); a bordo e com poções, a antiga.
        boolean tactics = !builtin && ship == null && dev.aetherfall.lwe.combat.SpellTactics.enabled();
        SpellInfo pick = tactics ? dev.aetherfall.lwe.combat.SpellTactics.choose(b, affordable, target,
                id -> st.ready.getOrDefault(id, 0L) <= now, now - st.summonedAt <= 600) : choose(b, st, affordable, target, now, ship != null);
        if (pick == null) return;
        if (pick.role() == Role.ATTACK && ship != null
                && ShipLine.blockedByOwn(level, b.getEyePosition(), target.getEyePosition(), ship)) return;
        // Companheiro na linha de tiro: não dispara; passo de lado e tenta de novo (combate tático).
        if (pick.role() == Role.ATTACK && dev.aetherfall.lwe.combat.FireLine.allyInTheWay(b, target)) {
            dev.aetherfall.lwe.combat.FireLine.sidestep(b, target);
            st.next = now + 15;
            return;
        }
        // Contra golem: o raio sai para onde o mago olha; mira na parte da vez (pernas, braços, núcleo).
        if (pick.role() == Role.ATTACK) {
            boolean zoltraak = pick.id().equals("aethergolems:zoltraak");
            String part = dev.aetherfall.lwe.combat.GolemSupport.newShot(b, target, zoltraak);
            dev.aetherfall.lwe.combat.GolemSupport.aimAtPart(b, target);
            if (zoltraak) dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} carrega o Zoltraak ({}%) mirando em {}",
                    b.getName().getString(), b.combat.chargeWanted * 100 / 60, dev.aetherfall.lwe.combat.GolemSupport.isGolem(target) ? part : target.getName().getString());
        } else b.combat.chargeWanted = -1;
        int lvl = builtin ? 1 + circle.ordinal() / 2 : magic.levelOf(p, pick);
        LivingEntity helped = pick.role() == Role.SUPPORT ? ally(b) : null;
        LivingEntity aim = helped != null ? helped
                : tactics ? dev.aetherfall.lwe.combat.SpellTactics.aim(b, pick, target) : pick.role() == Role.ATTACK ? target : b;
        if (!caster.begin(b, level, pick, lvl, aim)) {
            st.ready.put(pick.id(), now + 40); // não deu agora (alvo fora do alcance da magia): tenta outra
            return;
        }
        st.mana.pay(circle, caster.manaCost(pick, lvl));
        if (tactics) dev.aetherfall.lwe.combat.SpellTactics.onCast(b, pick, aim, target, 40);
        // Círculo mágico do Aether Golems no NPC, como no jogador (combate tático).
        if (!builtin) dev.aetherfall.lwe.combat.SpellVisuals.cast(b, pick.id(), pick.school());
        if (dev.aetherfall.lwe.combat.CombatStage.active())
            dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} lança {} em {} a {} blocos", b.getName().getString(), pick.id(),
                    aim.getName().getString(), Math.round(d));
        else dev.aetherfall.lwe.LivingWorld.LOG.debug("Living World: {} lança {} em {} a {} blocos{}", b.getName().getString(), pick.id(),
                aim.getName().getString(), Math.round(d), ship != null ? " (a bordo)" : "");
        st.casting = !builtin && dev.aetherfall.lwe.magic.Spellcaster.get() != null && b.isCastingSpell();
        st.castTarget = aim;
        st.ready.put(pick.id(), now + caster.cooldown(pick, lvl));
        st.next = now + GAP[Math.min(GAP.length - 1, circle.ordinal())];
        if (pick.role() == Role.SUMMON) st.summonedAt = now;
        magic.practice(p);
    }

    /** A mana volta a cada segundo: devagar em luta, mais rápido em paz, mais ainda dormindo. */
    static void regen(CivilianBody b, State st, WorldSim sim) {
        Persona p = b.persona().orElse(null);
        if (p == null) return;
        var rest = b.getTarget() != null || st.casting ? dev.aetherfall.lwe.sim.magic.ManaPool.Rest.FIGHTING
                : b.activity().filter(a -> a == dev.aetherfall.lwe.sim.life.Activity.SLEEP).isPresent()
                ? dev.aetherfall.lwe.sim.magic.ManaPool.Rest.SLEEPING : dev.aetherfall.lwe.sim.magic.ManaPool.Rest.AWAKE;
        boolean was = st.mana.exhausted();
        st.mana.tick(sim.magic().circle(p), rest, 1f);
        if (was && !st.mana.exhausted())
            dev.aetherfall.lwe.LivingWorld.LOG.debug("Living World: {} recuperou a mana", b.getName().getString());
    }

    /** Sinal de cansaço: fumacinha e respiração pesada. */
    static void exhausted(CivilianBody b, ServerLevel level) {
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, b.getX(), b.getEyeY(), b.getZ(), 12, 0.3, 0.3, 0.3, 0.01);
        level.playSound(null, b.getX(), b.getY(), b.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_BREATH,
                b.getSoundSource(), 1f, 0.8f);
        b.dropTarget();
        dev.aetherfall.lwe.LivingWorld.LOG.debug("Living World: {} ficou sem mana e recua", b.getName().getString());
    }

    @Nullable
    static SpellInfo choose(CivilianBody b, State st, List<SpellInfo> known, LivingEntity target, long now, boolean aboard) {
        float hp = b.getHealth() / b.getMaxHealth();
        List<Role> wanted = new ArrayList<>();
        // Defensor do portão ferido: cura ele primeiro (ver GateWar).
        if (ally(b) != null) wanted.add(Role.SUPPORT);
        if (hp < 0.5f) {
            wanted.add(Role.SUPPORT);
            wanted.add(Role.DEFENSE);
        }
        if (!aboard && now - st.summonedAt > 600) wanted.add(Role.SUMMON);
        wanted.add(Role.ATTACK);
        boolean allyNearTarget = allyNear(b, target);
        for (Role role : wanted) {
            List<SpellInfo> options = new ArrayList<>();
            for (SpellInfo s : known) {
                if (s.role() != role || st.ready.getOrDefault(s.id(), 0L) > now) continue;
                // Poção de veneno ou lentidão pega em quem está do lado do alvo: com aliado perto, só a de dano.
                if (allyNearTarget && (s == PotionCaster.POISON || s == PotionCaster.SLOW)) continue;
                // Morto-vivo (zumbi, esqueleto) não sente veneno: o mago sabe e não gasta a poção.
                if (s == PotionCaster.POISON && target != null && target.isInvertedHealAndHarm()) continue;
                options.add(s);
            }
            if (role == Role.ATTACK && target != null) options = againstDragon(options, target);
            if (!options.isEmpty()) return options.get(b.getRandom().nextInt(options.size()));
        }
        return null;
    }

    /**
     * Contra dragão do Ice and Fire (9.9): tira as magias do mesmo elemento dele (não sente) e, se houver, fica só com as
     * do elemento contrário (gelo contra o de fogo, fogo contra o de gelo).
     */
    static List<SpellInfo> againstDragon(List<SpellInfo> options, LivingEntity target) {
        if (!dev.aetherfall.lwe.beast.Beasts.isDragon(target)) return options;
        String dragon = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).getPath();
        List<SpellInfo> ok = new ArrayList<>(), strong = new ArrayList<>();
        for (SpellInfo s : options) {
            if (dev.aetherfall.lwe.sim.magic.DragonMagic.immune(dragon, s.school())) continue;
            ok.add(s);
            if (dev.aetherfall.lwe.sim.magic.DragonMagic.strongAgainst(dragon, s.school())) strong.add(s);
        }
        return !strong.isEmpty() ? strong : ok;
    }

    /** O aliado lutador mais ferido (abaixo de 60%) a até 16 blocos e à vista, ou nulo. */
    @Nullable
    static LivingEntity mostHurtAlly(CivilianBody b, ServerLevel level) {
        CivilianBody best = null;
        float worst = 0.6f;
        for (CivilianBody o : level.getEntitiesOfClass(CivilianBody.class, b.getBoundingBox().inflate(16, 6, 16),
                o -> o != b && o.isAlive() && o.isAlly(b) && o.isFighter())) {
            float f = o.getHealth() / o.getMaxHealth();
            if (f < worst && b.hasLineOfSight(o)) {
                worst = f;
                best = o;
            }
        }
        return best;
    }

    /** Aliado que o mago deve curar agora (defensor do portão ferido, a até 16 blocos e à vista), ou nulo. */
    @Nullable
    static LivingEntity ally(CivilianBody b) {
        LivingEntity a = b.combat.supportTarget;
        if (a == null || !a.isAlive() || a == b || a.getHealth() >= a.getMaxHealth() * 0.6f || a.distanceToSqr(b) > 16 * 16
                || !b.hasLineOfSight(a)) return null;
        return a;
    }

    private static boolean allyNear(CivilianBody b, LivingEntity target) {
        return !b.level().getEntitiesOfClass(CivilianBody.class, target.getBoundingBox().inflate(3),
                o -> o != b && o.isAlly(b)).isEmpty();
    }

    /** Meia distância: chega perto se está longe ou sem ver o alvo; recua se o alvo está perto. A bordo, fica onde está. */
    private static void position(CivilianBody b, LivingEntity target, double d, boolean aboard, double heightFactor) {
        if (aboard || b.onDuty()) return;
        // Subindo para um lugar alto (muro, torre, morro): quem anda é o combate tático.
        if (b.combat.highSpot != null) return;
        // No alto (muro, torre, morro) com o alvo ao alcance e à vista: fica lá em cima, não desce para chegar perto.
        if (dev.aetherfall.lwe.sim.combat.HighGround.above(b.getY() - target.getY()) && d <= FAR * heightFactor && b.hasLineOfSight(target)) {
            if (b.getNavigation().isInProgress() && b.tickCount % 10 == 0) b.getNavigation().stop();
            return;
        }
        if (d > FAR || !b.hasLineOfSight(target)) {
            if (b.tickCount % 10 == 0) b.getNavigation().moveTo(target, 1.0);
        } else if (d < NEAR) {
            if (b.tickCount % 10 == 0) {
                Vec3 away = b.position().subtract(target.position()).normalize().scale(6);
                b.getNavigation().moveTo(b.getX() + away.x, b.getY(), b.getZ() + away.z, 1.15);
            }
        } else if (b.getNavigation().isInProgress() && b.tickCount % 10 == 0) {
            b.getNavigation().stop();
        }
    }
}
