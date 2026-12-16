package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.combat.site.DefenseSites;
import dev.aetherfall.lwe.combat.site.DefenseSite;
import dev.aetherfall.lwe.combat.site.GateInfo;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.magic.MageCombat;
import dev.aetherfall.lwe.sim.combat.CombatStyle;
import dev.aetherfall.lwe.sim.combat.Formation;
import dev.aetherfall.lwe.sim.combat.GateTactics;
import dev.aetherfall.lwe.sim.combat.GateTactics.State;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Luta no portão (pedido do dono). Defesa: os guardas de corpo a corpo esperam atrás do portão fechado; com o portão
 * aberto, quebrado ou sem portão, fazem parede de escudos na abertura; atiradores e magos sobem no muro perto do
 * portão; o mago ataca quem está quebrando o portão e cura quem o segura. Ataque: com a vila fechada, os inimigos batem
 * no portão até quebrar (o Ogro bate mais forte); os Goblins procuram outra entrada; os atiradores inimigos miram em
 * quem está no muro. Só os blocos registrados como portão quebram; a vila repõe pela obra normal.
 */
public final class GateWar {
    /** Inimigo a até quantos blocos do portão põe a defesa em alerta. */
    static final double ALERT = 40;
    /** Quanto tempo vale cada ordem do portão (ticks); renovada a cada {@link #PERIOD}. */
    static final int ORDER = 30, PERIOD = 10;

    /** Dano acumulado em cada portão (não vai no save: o portão "descansa" ao reiniciar). */
    private static final Map<ServerLevel, Map<String, Integer>> DAMAGE = new WeakHashMap<>();
    /** Quem bateu no portão por último (o mago mira neles). */
    private static final Map<ServerLevel, Map<String, Map<UUID, Long>>> BREAKERS = new WeakHashMap<>();

    private GateWar() {}

    /** Último tick com inimigo perto de algum portão de cada povoado (para pedir fechar e depois deixar abrir). */
    private static final Map<UUID, Long> ALERT_SINCE = new java.util.concurrent.ConcurrentHashMap<>();
    /** Tempo sem inimigo até deixar abrir os portões de novo (ticks). */
    static final int CALM = 200;

    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % PERIOD != 0 || !LweConfig.COMBAT_TACTICS.get()) return;
        for (DefenseSite site : DefenseSites.sites(level)) {
            for (GateInfo g : site.gates()) {
                if (!level.hasChunkAt(g.center())) continue; // nunca carrega chunk
                handle(level, site, g, now);
            }
            Long last = ALERT_SINCE.get(site.settlement());
            if (last != null && now - last > CALM) {
                ALERT_SINCE.remove(site.settlement());
                DefenseSites.requestClose(site.settlement(), false); // passou o perigo: pode abrir
            }
        }
    }

    /** Estado do portão para a luta: o do registro, ou quebrado se os inimigos quebraram um portão do Create. */
    static State state(ServerLevel level, GateInfo g) {
        State s = DefenseSites.state(level, g);
        if (g.create() && s == State.CLOSED && BROKEN_CREATE.getOrDefault(g.id(), Long.MIN_VALUE) + 6000 > level.getGameTime()) return State.BROKEN;
        return s;
    }

    /** Portões do Create quebrados (os blocos não somem; vale até quem constrói atualizar, no máximo 5 minutos). */
    private static final Map<String, Long> BROKEN_CREATE = new java.util.concurrent.ConcurrentHashMap<>();

    static void handle(ServerLevel level, DefenseSite site, GateInfo g, long now) {
        Vec3 c = Vec3.atBottomCenterOf(g.center());
        AABB area = new AABB(c, c).inflate(ALERT, 12, ALERT);
        List<CivilianBody> defenders = new ArrayList<>();
        List<CivilianBody> others = new ArrayList<>();
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, area, CivilianBody::isAlive)) {
            if (b.isFighter() && b.persona().flatMap(p -> p.home()).map(site.settlement()::equals).orElse(false)) defenders.add(b);
            else others.add(b);
        }
        if (defenders.isEmpty()) return;
        CivilianBody ref = defenders.get(0);
        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class, area, e -> e.isAlive() && ref.isThreat(e));
        if (enemies.isEmpty()) return;
        // Inimigo chegando: pede para fechar os portões (uma vez por ataque).
        if (ALERT_SINCE.put(site.settlement(), now) == null) DefenseSites.requestClose(site.settlement(), true);
        State state = state(level, g);
        defend(level, g, state, c, defenders, enemies, now);
        if (state == State.CLOSED) assault(level, site, g, c, defenders, enemies, now);
    }

    // ------------------------------------------------------------------ defesa

    static void defend(ServerLevel level, GateInfo g, State state, Vec3 c, List<CivilianBody> defenders, List<LivingEntity> enemies, long now) {
        List<CivilianBody> melee = new ArrayList<>();
        List<CivilianBody> holders = new ArrayList<>();
        for (CivilianBody b : defenders) {
            if (b.isLookout() || b.onDuty() || b.retreating()) continue;
            if (CombatRoles.ranged(b) || MageCombat.isMage(b)) {
                // Atirador e mago: sobem no muro perto do portão (lugar de tiro registrado, ver HighGroundSeeker).
                b.combat.gateFocus = g.center();
                b.combat.gateUntil = now + ORDER;
                if (b.getTarget() == null) engageNearest(b, enemies);
                continue;
            }
            if (b.distanceToSqr(c) > 48 * 48) continue;
            melee.add(b);
        }
        melee.sort(Comparator.comparingDouble(b -> b.distanceToSqr(c)));
        if (melee.size() > 12) melee = melee.subList(0, 12);
        var posts = GateTactics.posts(state, !g.blocks().isEmpty(), g.width(), melee.size());
        Direction out = g.outward();
        Direction along = out.getClockWise();
        float face = out.toYRot();
        List<CivilianBody> free = new ArrayList<>(melee);
        Vec3[] spots = new Vec3[posts.size()];
        for (int i = 0; i < posts.size(); i++) {
            var post = posts.get(i);
            spots[i] = c.add(along.getStepX() * post.along() + out.getStepX() * post.depth(), 0,
                    along.getStepZ() * post.along() + out.getStepZ() * post.depth());
        }
        // Quem já tem lugar neste portão fica com ele (senão a troca a cada meio segundo não deixava ninguém parar).
        CivilianBody[] who = new CivilianBody[posts.size()];
        for (CivilianBody b : melee) {
            CombatState st = b.combat;
            if (st.slot == null || st.gateUntil < now - PERIOD) continue;
            for (int i = 0; i < spots.length; i++)
                if (who[i] == null && Math.abs(spots[i].x - st.slot.x) < 0.3 && Math.abs(spots[i].z - st.slot.z) < 0.3) {
                    who[i] = b;
                    free.remove(b);
                    break;
                }
        }
        // O resto: escudos primeiro (a primeira fila, a do vão ou a de trás do portão), cada lugar com o mais perto.
        free.sort(Comparator.comparing((CivilianBody b) -> !CombatRoles.hasShield(b)).thenComparingDouble(b -> b.distanceToSqr(c)));
        for (int i = 0; i < spots.length && !free.isEmpty(); i++) {
            if (who[i] != null) continue;
            Vec3 p = spots[i];
            CivilianBody b = free.stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElseThrow();
            free.remove(b);
            who[i] = b;
        }
        for (int i = 0; i < spots.length; i++) {
            CivilianBody b = who[i];
            if (b == null) continue;
            Vec3 p = spots[i];
            Double y = ground(level, p);
            CombatState st = b.combat;
            st.slot = new Vec3(p.x, y == null ? p.y : y, p.z);
            st.slotFace = face;
            st.shape = Formation.LINE;
            st.role = CombatRoles.hasShield(b) ? Formation.Role.SHIELD : Formation.Role.MELEE;
            st.leader = false;
            st.flank = false;
            st.orderUntil = now + ORDER;
            st.gateUntil = now + ORDER;
            holders.add(b);
            if (b.getTarget() == null) engageNearest(b, enemies);
        }
        // O mago: ataca quem está quebrando o portão e cura quem segura o portão.
        Map<UUID, Long> breakers = BREAKERS.computeIfAbsent(level, l -> new HashMap<>()).getOrDefault(g.id(), Map.of());
        LivingEntity hurt = holders.stream().filter(b -> b.getHealth() < b.getMaxHealth() * 0.6f)
                .min(Comparator.comparingDouble(b -> b.getHealth() / b.getMaxHealth())).orElse(null);
        for (CivilianBody m : defenders) {
            if (!MageCombat.isMage(m)) continue;
            m.combat.supportTarget = hurt;
            LivingEntity breaker = null;
            double best = Double.MAX_VALUE;
            for (LivingEntity e : enemies) {
                Long at = breakers.get(e.getUUID());
                if (at == null || now - at > 60) continue;
                double d = e.distanceToSqr(m);
                if (d < best) {
                    best = d;
                    breaker = e;
                }
            }
            if (breaker != null && m.getTarget() != breaker) m.engage(breaker);
        }
    }

    static void engageNearest(CivilianBody b, List<LivingEntity> enemies) {
        enemies.stream().min(Comparator.comparingDouble(b::distanceToSqr)).ifPresent(b::engage);
    }

    /** Chão perto da altura de {@code p} (até 3 blocos para cima ou para baixo), ou nulo. */
    @Nullable
    static Double ground(ServerLevel level, Vec3 p) {
        BlockPos base = BlockPos.containing(p);
        for (int dy = 0; dy <= 3; dy++) {
            for (int s : new int[] {dy, -dy}) {
                BlockPos q = base.above(s);
                if (HighGroundSeeker.standable(level, q)) return (double) q.getY();
                if (dy == 0) break;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ ataque

    static void assault(ServerLevel level, DefenseSite site, GateInfo g, Vec3 c, List<CivilianBody> defenders,
                        List<LivingEntity> enemies, long now) {
        Direction out = g.outward();
        Direction along = out.getClockWise();
        int breakerIndex = 0;
        for (LivingEntity e : enemies) {
            if (!(e instanceof CivilianBody a) || !a.isFighter() || a.retreating()) continue;
            double depth = (a.getX() - c.x) * out.getStepX() + (a.getZ() - c.z) * out.getStepZ();
            if (!GateTactics.outside(depth) || a.distanceToSqr(c) > 32 * 32) continue;
            CombatState st = a.combat;
            if (CombatRoles.ranged(a) || MageCombat.isMage(a)) {
                // Atirador inimigo: mira em quem está no muro.
                CivilianBody onWall = defenders.stream().filter(d -> d.getY() >= g.center().getY() + 2 && a.hasLineOfSight(d))
                        .min(Comparator.comparingDouble(a::distanceToSqr)).orElse(null);
                if (onWall != null && (a.getTarget() == null || a.getTarget().getY() < g.center().getY() + 2)) a.engage(onWall);
                continue;
            }
            // Sem alvo à vista (os defensores estão atrás do muro): mira no defensor mais perto, para entrar em luta.
            if (a.getTarget() == null || !a.getTarget().isAlive())
                defenders.stream().min(Comparator.comparingDouble(a::distanceToSqr)).ifPresent(a::engage);
            CombatStyle style = CombatRoles.style(a);
            if (!GateTactics.breaksGates(style)) {
                goblinWay(level, site, g, a, c, now);
                continue;
            }
            // Quem quebra: vai até a frente do portão, espalhado pela largura, e bate.
            double off = (breakerIndex++ % Math.max(1, g.width())) - (g.width() - 1) / 2.0;
            Vec3 breach = c.add(out.getStepX() * 1.6 + along.getStepX() * off, 0, out.getStepZ() * 1.6 + along.getStepZ() * off);
            Double y = ground(level, breach);
            st.slot = new Vec3(breach.x, y == null ? breach.y : y, breach.z);
            st.slotFace = out.getOpposite().toYRot();
            st.shape = Formation.LINE;
            st.role = Formation.Role.MELEE;
            st.leader = false;
            st.flank = false;
            st.orderUntil = now + ORDER;
            st.gateUntil = now + ORDER;
            if (a.distanceToSqr(st.slot) < 2.4 * 2.4 && now >= st.nextGateHit) hit(level, site, g, a, style, c, now);
        }
    }

    /** O Goblin não bate em portão: vai para outra entrada (portão aberto ou quebrado) ou espera de longe provocando. */
    static void goblinWay(ServerLevel level, DefenseSite site, GateInfo g, CivilianBody a, Vec3 c, long now) {
        GateInfo other = null;
        for (GateInfo o : site.gates())
            if (o != g && state(level, o) != State.CLOSED
                    && (other == null || a.distanceToSqr(Vec3.atBottomCenterOf(o.center())) < a.distanceToSqr(Vec3.atBottomCenterOf(other.center()))))
                other = o;
        CombatState st = a.combat;
        Vec3 to;
        if (other != null) {
            Vec3 oc = Vec3.atBottomCenterOf(other.center());
            // Perto da outra entrada: atravessa (vai até 3 blocos para dentro); lá dentro a ordem acaba e luta solto.
            double side = a.distanceToSqr(oc) < 4 * 4 ? -3 : 2;
            to = oc.add(other.outward().getStepX() * side, 0, other.outward().getStepZ() * side);
        } else {
            // Nenhuma entrada: espera a uns 8 blocos do portão (o Ogro que quebre).
            Vec3 away = a.position().subtract(c).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-3) away = new Vec3(g.outward().getStepX(), 0, g.outward().getStepZ());
            to = c.add(away.normalize().scale(8));
        }
        Double y = ground(level, to);
        st.slot = new Vec3(to.x, y == null ? to.y : y, to.z);
        st.slotFace = a.getYRot();
        st.shape = Formation.WEDGE;
        st.role = Formation.Role.MELEE;
        st.orderUntil = now + ORDER;
        st.gateUntil = now + ORDER;
    }

    static void hit(ServerLevel level, DefenseSite site, GateInfo g, CivilianBody a, CombatStyle style, Vec3 c, long now) {
        boolean ogre = style == CombatStyle.BRUTE;
        int power = GateTactics.hitPower(ogre, a.getMainHandItem().getItem() instanceof AxeItem);
        a.combat.nextGateHit = now + (ogre ? 30 : 20);
        a.getLookControl().setLookAt(c.x, c.y + 1, c.z);
        a.swing(InteractionHand.MAIN_HAND);
        BlockPos face = g.blocks().isEmpty() ? g.center() : g.blocks().get(0);
        level.playSound(null, face, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, a.getSoundSource(), ogre ? 1.4f : 0.9f, ogre ? 0.7f : 1f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(face)), c.x, c.y + 1.2, c.z, 8, 0.6, 0.5, 0.6, 0.1);
        BREAKERS.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(g.id(), k -> new HashMap<>()).put(a.getUUID(), now);
        Map<String, Integer> dmg = DAMAGE.computeIfAbsent(level, l -> new HashMap<>());
        int total = dmg.merge(g.id(), power, Integer::sum);
        if (total < GateTactics.hp(g.blocks().size()) || !LweConfig.GATE_BREAKING.get()) return;
        dmg.remove(g.id());
        if (g.create()) BROKEN_CREATE.put(g.id(), now); // portão do Create: os blocos ficam, quem constrói decide
        else for (BlockPos p : g.blocks()) if (!level.getBlockState(p).isAir()) level.destroyBlock(p, false, a);
        DefenseSites.notifyBroken(site.settlement(), g.id());
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: o portão {} foi quebrado por {}", g.id(), a.getName().getString());
    }

    /** Dano no portão agora (para os testes e o diagnóstico). */
    public static int damage(ServerLevel level, String gate) {
        return DAMAGE.getOrDefault(level, Map.of()).getOrDefault(gate, 0);
    }
}
