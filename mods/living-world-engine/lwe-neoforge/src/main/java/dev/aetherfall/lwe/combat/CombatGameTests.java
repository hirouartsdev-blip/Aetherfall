package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.combat.Formation;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Combate tático dentro do jogo: escudo contra besta, flecha e machado; parede de escudos, roda e cerco; besteiro;
 * bando Goblin que foge; investida e golpe em área do Ogro. Arena 32x32 ({@code arena.nbt}, piso de pedra).
 */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CombatGameTests {
    private static final Key VILLAGER = Key.lwe("villager"), ILLAGER = Key.lwe("illager"), GOBLIN = Key.lwe("goblin"), OGRE = Key.lwe("ogre");

    private CombatGameTests() {}

    /** Cena: um acampamento por facção e os mobs extras; {@link #done} apaga tudo. */
    private record Scene(GameTestHelper h, List<net.minecraft.world.entity.Entity> extra) {
        static Scene of(GameTestHelper h) {
            return new Scene(h, new ArrayList<>());
        }

        Vec3 at(double x, double z) {
            return Vec3.atBottomCenterOf(h.absolutePos(new BlockPos((int) x, 2, (int) z)));
        }

        Settlement camp(Key faction) {
            return CombatStage.camp(h.getLevel(), faction, at(16, 16), "Teste de combate", SettlementTier.VILLAGE);
        }

        CivilianBody fighter(Settlement home, Key species, String job, double x, double z, Boolean crossbow) {
            return CombatStage.fighter(h.getLevel(), home, species, job, at(x, z), 0, crossbow);
        }

        <T extends Mob> T mob(EntityType<T> type, double x, double z, boolean ai) {
            T m = h.spawn(type, new BlockPos((int) x, 2, (int) z));
            m.setNoAi(!ai);
            m.setPersistenceRequired();
            extra.add(m);
            return m;
        }

        /** Zumbi parado e duro (500 de vida): alvo que não morre durante o teste. */
        Zombie dummy(double x, double z) {
            Zombie zb = mob(EntityType.ZOMBIE, x, z, false);
            zb.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            zb.setHealth(500);
            return zb;
        }

        void done() {
            extra.forEach(net.minecraft.world.entity.Entity::discard);
            CombatStage.clear(h.getLevel().getGameTime());
        }
    }

    static void face(net.minecraft.world.entity.LivingEntity e, net.minecraft.world.entity.Entity to) {
        double dx = to.getX() - e.getX(), dz = to.getZ() - e.getZ(), dy = to.getEyeY() - e.getEyeY();
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        e.setYRot(yaw);
        e.setYHeadRot(yaw);
        e.setYBodyRot(yaw);
        e.setXRot(pitch);
    }

    /** Pillager do jogo carregando a besta e mirando no guarda: o guarda levanta o escudo virado para ele. */
    @GameTest(template = "arena", timeoutTicks = 200, batch = "combat_shieldupwhenacrossbowisaimed")
    public static void shieldUpWhenACrossbowIsAimed(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        CivilianBody guard = sc.fighter(v, VILLAGER, "guard", 6, 16, false);
        var shooter = sc.mob(EntityType.PILLAGER, 20, 16, false);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CROSSBOW));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(CombatRoles.hasShield(guard), "o guarda ficou sem escudo: " + guard.getOffhandItem()))
                .thenExecute(() -> {
                    face(shooter, guard);
                    shooter.startUsingItem(InteractionHand.MAIN_HAND);
                })
                .thenWaitUntil(() -> {
                    face(shooter, guard);
                    if (!shooter.isUsingItem()) shooter.startUsingItem(InteractionHand.MAIN_HAND);
                    h.assertTrue(guard.isBlocking(), "o guarda não levantou o escudo contra a besta");
                    var look = guard.calculateViewVector(0, guard.getYHeadRot());
                    var to = shooter.position().subtract(guard.position());
                    h.assertTrue(look.x * to.x + look.z * to.z > 0, "o escudo não está virado para o besteiro");
                })
                .thenExecute(sc::done)
                .thenSucceed();
    }

    /** Flecha vindo em cima do guarda: ele levanta o escudo e a flecha não machuca. */
    @GameTest(template = "arena", timeoutTicks = 200, batch = "combat_shieldblocksanincomingarrow")
    public static void shieldBlocksAnIncomingArrow(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        CivilianBody guard = sc.fighter(v, VILLAGER, "guard", 6, 16, false);
        float[] hp = {0};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(CombatRoles.hasShield(guard), "o guarda ficou sem escudo"))
                .thenExecute(() -> {
                    hp[0] = guard.getHealth();
                    // Atirador invisível de mentira: um esqueleto parado é o dono da flecha (inimigo do guarda).
                    var sk = sc.mob(EntityType.SKELETON, 22, 16, false);
                    Arrow a = new Arrow(h.getLevel(), sk, new ItemStack(Items.ARROW), null);
                    a.setPos(guard.getX() + 14, guard.getY(0.6), guard.getZ());
                    a.shoot(-1, 0.02, 0, 1.6f, 0);
                    h.getLevel().addFreshEntity(a);
                    sc.extra().add(a);
                })
                .thenIdle(40)
                .thenExecute(() -> h.assertTrue(guard.getHealth() >= hp[0], "a flecha machucou o guarda de escudo levantado: "
                        + hp[0] + " -> " + guard.getHealth()))
                .thenExecute(sc::done)
                .thenSucceed();
    }

    /** Machado no escudo: desliga o escudo por 5 segundos (regra do jogador), com o golpe bloqueado. */
    @GameTest(template = "arena", timeoutTicks = 300, batch = "combat_anaxedisablestheshield")
    public static void anAxeDisablesTheShield(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        CivilianBody guard = sc.fighter(v, VILLAGER, "guard", 10, 16, false);
        var brute = sc.mob(EntityType.VINDICATOR, 12, 16, false);
        brute.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
        brute.setInvulnerable(true);
        float[] hp = {0};
        h.startSequence()
                .thenWaitUntil(() -> {
                    face(guard, brute);
                    h.assertTrue(guard.isBlocking(), "o guarda não levantou o escudo com o inimigo colado · outra mão " + guard.getOffhandItem()
                            + " · usando " + guard.isUsingItem() + " " + guard.getUseItem() + " · alvo " + guard.getTarget()
                            + " · viu golpe " + guard.combat.sawMelee + " · dist " + guard.distanceTo(brute) + " · lutador " + guard.isFighter()
                            + " · recuando " + guard.retreating());
                })
                .thenExecute(() -> {
                    hp[0] = guard.getHealth();
                    face(brute, guard);
                    brute.doHurtTarget(guard);
                })
                .thenWaitUntil(() -> {
                    h.assertTrue(guard.combat.shieldDisabledUntil > h.getLevel().getGameTime(), "o machado não desligou o escudo");
                    h.assertTrue(!guard.isBlocking(), "o escudo continua levantado depois do machado");
                    h.assertTrue(guard.getHealth() >= hp[0], "o golpe de machado de frente devia ser bloqueado");
                })
                .thenIdle(20)
                .thenExecute(() -> h.assertTrue(!guard.isBlocking(), "levantou o escudo desligado"))
                .thenExecute(sc::done)
                .thenSucceed();
    }

    /** 5 guardas Villager contra 3 zumbis do mesmo lado: parede de escudos de frente para eles. */
    @GameTest(template = "arena", timeoutTicks = 400, batch = "combat_villagersformashieldwall")
    public static void villagersFormAShieldWall(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        List<CivilianBody> guards = new ArrayList<>();
        for (int i = 0; i < 5; i++) guards.add(sc.fighter(v, VILLAGER, "guard", 4 + (i % 2) * 2, 10 + i * 3, i == 4));
        List<Zombie> zs = List.of(sc.dummy(26, 12), sc.dummy(26, 16), sc.dummy(26, 20));
        h.runAfterDelay(45, () -> guards.get(0).engage(zs.get(1)));
        h.succeedWhen(() -> {
            for (CivilianBody g : guards)
                h.assertTrue(g.combat.shape == Formation.LINE, g.getName().getString() + " fora da parede: " + g.combat.shape);
            // Os escudos na mesma fila, virados para os zumbis (leste, +X).
            List<CivilianBody> shields = guards.stream().filter(g -> g.combat.role == Formation.Role.SHIELD).toList();
            h.assertTrue(shields.size() >= 3, "parede com poucos escudos: " + shields.size());
            double x0 = shields.get(0).combat.slot.x;
            for (CivilianBody g : shields) h.assertTrue(Math.abs(g.combat.slot.x - x0) < 0.8, "escudo fora da fila");
            CivilianBody archer = guards.get(4);
            h.assertTrue(archer.combat.role == Formation.Role.RANGED, "o besteiro não ficou de besteiro");
            h.assertTrue(archer.combat.slot.x < x0 - 1, "o besteiro devia ficar atrás da parede");
            sc.done();
        });
    }

    /** Inimigos dos três lados: roda, todos olhando para fora. */
    @GameTest(template = "arena", timeoutTicks = 400, batch = "combat_surroundedvillagersmakearing")
    public static void surroundedVillagersMakeARing(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        List<CivilianBody> guards = new ArrayList<>();
        for (int i = 0; i < 4; i++) guards.add(sc.fighter(v, VILLAGER, "guard", 15 + (i % 2) * 2, 15 + (i / 2) * 2, false));
        List<Zombie> zs = List.of(sc.dummy(16, 4), sc.dummy(6, 24), sc.dummy(26, 24));
        h.runAfterDelay(45, () -> guards.get(0).engage(zs.get(0)));
        h.succeedWhen(() -> {
            for (CivilianBody g : guards) h.assertTrue(g.combat.shape == Formation.RING, "fora da roda: " + g.combat.shape);
            sc.done();
        });
    }

    /** 4 Pillagers e um zumbi sozinho: cercam e batem nele. */
    @GameTest(template = "arena", timeoutTicks = 400, batch = "combat_pillagerssurroundalonenemy")
    public static void pillagersSurroundALoneEnemy(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement p = sc.camp(CombatStage.LEGION);
        List<CivilianBody> ps = new ArrayList<>();
        for (int i = 0; i < 4; i++) ps.add(sc.fighter(p, ILLAGER, "soldier", 4, 10 + i * 3, false));
        Zombie z = sc.dummy(22, 16);
        h.runAfterDelay(45, () -> ps.get(0).engage(z));
        boolean[] wedge = {false};
        h.succeedWhen(() -> {
            if (ps.stream().allMatch(g -> g.combat.shape == Formation.WEDGE)) wedge[0] = true;
            h.assertTrue(wedge[0], "os Pillagers não cercaram: " + ps.stream().map(g -> g.combat.shape.name()).toList());
            h.assertTrue(z.getHealth() < 500, "ninguém bateu no zumbi");
            // Cercado: tem Pillager dos dois lados dele.
            boolean west = ps.stream().anyMatch(g -> g.getX() < z.getX() - 0.5), east = ps.stream().anyMatch(g -> g.getX() > z.getX() + 0.5);
            boolean north = ps.stream().anyMatch(g -> g.getZ() < z.getZ() - 0.5), south = ps.stream().anyMatch(g -> g.getZ() > z.getZ() + 0.5);
            h.assertTrue((west && east) || (north && south), "o zumbi não ficou cercado");
            sc.done();
        });
    }

    /** O besteiro Pillager atira de longe e não vai bater de perto. */
    @GameTest(template = "arena", timeoutTicks = 300, batch = "combat_thecrossbowmanshootsfromafar")
    public static void theCrossbowmanShootsFromAfar(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement p = sc.camp(CombatStage.LEGION);
        CivilianBody scout = sc.fighter(p, ILLAGER, "scout", 4, 16, true);
        Zombie z = sc.dummy(16, 16);
        h.runAfterDelay(45, () -> scout.engage(z));
        h.succeedWhen(() -> {
            h.assertTrue(scout.getMainHandItem().is(Items.CROSSBOW), "o batedor está sem besta: " + scout.getMainHandItem());
            h.assertTrue(z.getHealth() < 500, "a flecha não acertou o zumbi");
            h.assertTrue(scout.distanceTo(z) > 4, "o besteiro foi bater de perto");
            sc.done();
        });
    }

    /** Bando de 5 Goblins: todos no mesmo alvo; perdendo 3, os que sobram fogem. */
    @GameTest(template = "arena", timeoutTicks = 500, batch = "combat_goblinsswarmandflee")
    public static void goblinsSwarmAndFlee(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement g = sc.camp(CombatStage.CLAN);
        List<CivilianBody> band = new ArrayList<>();
        for (int i = 0; i < 5; i++) band.add(sc.fighter(g, GOBLIN, "warrior", 6, 8 + i * 4, null));
        Zombie a = sc.dummy(22, 12), b = sc.dummy(22, 20);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(band.stream().allMatch(CivilianBody::isFighter), "Goblin sem profissão de luta"))
                .thenExecute(() -> {
                    band.get(0).engage(a);
                    band.get(1).engage(a);
                    for (int i = 2; i < 5; i++) band.get(i).engage(b);
                })
                // Enxame: em pouco tempo, todos no mesmo alvo.
                .thenWaitUntil(() -> {
                    var t = band.get(0).getTarget();
                    h.assertTrue(t != null && band.stream().allMatch(x -> x.getTarget() == t), "o bando não juntou no mesmo alvo: "
                            + band.stream().map(x -> x.getTarget() == null ? "-" : x.getTarget() == a ? "A" : "B").toList());
                })
                .thenExecute(() -> {
                    for (int i = 0; i < 3; i++) band.get(i).kill();
                })
                .thenWaitUntil(() -> {
                    for (int i = 3; i < 5; i++) {
                        CivilianBody x = band.get(i);
                        h.assertTrue(x.combat.fleeing(h.getLevel().getGameTime()), "Goblin não fugiu depois de perder o bando");
                        h.assertTrue(x.getTarget() == null, "Goblin fugindo continua brigando");
                    }
                })
                .thenExecute(sc::done)
                .thenSucceed();
    }

    /** Ogro: investida de meia distância e golpe que pega quem está em volta do alvo. */
    @GameTest(template = "arena", timeoutTicks = 400, batch = "combat_theogrechargesandhitsaround")
    public static void theOgreChargesAndHitsAround(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement g = sc.camp(CombatStage.CLAN);
        CivilianBody ogre = sc.fighter(g, OGRE, "warrior", 6, 16, null);
        Zombie target = sc.dummy(16, 16), side = sc.dummy(17, 17);
        h.runAfterDelay(45, () -> ogre.engage(target));
        h.succeedWhen(() -> {
            h.assertTrue(ogre.combat.lastCharge > 0, "o Ogro não fez a investida");
            h.assertTrue(target.getHealth() < 500, "o Ogro não bateu");
            h.assertTrue(side.getHealth() < 500, "o golpe não pegou quem estava do lado");
            h.assertTrue(ogre.combat.shape == Formation.NONE, "Ogro não faz formação");
            sc.done();
        });
    }

    /** Sem o Simply Swords, o veterano fica com as armas de sempre. */
    @GameTest(template = "arena", timeoutTicks = 200, batch = "combat_withoutsimplyswordsveteransusetheusualweapons")
    public static void withoutSimplySwordsVeteransUseTheUsualWeapons(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        CivilianBody vet = CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", sc.at(8, 8), 12, false);
        h.succeedWhen(() -> {
            var main = vet.getMainHandItem();
            h.assertTrue(!main.isEmpty(), "veterano sem arma");
            boolean ss = dev.aetherfall.lwe.compat.SimplySwordsCompat.isSimplySwords(main);
            h.assertTrue(ss == dev.aetherfall.lwe.compat.SimplySwordsCompat.present(),
                    "arma do Simply Swords " + (ss ? "sem o mod" : "faltando com o mod") + ": " + main);
            sc.done();
        });
    }

    /**
     * Com o Simply Swords: o Campeão de uma Cidade luta com uma arma única e o efeito dela roda quando ele bate (sem
     * erro; se der erro, as habilidades se desligam e o teste falha). Sem o mod, passa direto.
     */
    @GameTest(template = "arena", timeoutTicks = 400, batch = "combat_championswieldauniquesimplyswordsweapon")
    public static void championsWieldAUniqueSimplySwordsWeapon(GameTestHelper h) {
        if (!dev.aetherfall.lwe.compat.SimplySwordsCompat.present()) {
            h.succeed();
            return;
        }
        Scene sc = Scene.of(h);
        Settlement v = CombatStage.camp(h.getLevel(), CombatStage.GUILD, sc.at(16, 16), "Teste de combate", SettlementTier.TOWN);
        CivilianBody champ = CombatStage.fighter(h.getLevel(), v, VILLAGER, "champion", sc.at(6, 16), 30, null);
        CivilianBody vet = CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", sc.at(6, 20), 12, false);
        Settlement p = CombatStage.camp(h.getLevel(), CombatStage.LEGION, sc.at(16, 16), "Teste de combate 2", SettlementTier.TOWN);
        CivilianBody brute = CombatStage.fighter(h.getLevel(), p, ILLAGER, "soldier", sc.at(26, 4), 12, false);
        Zombie z = sc.dummy(12, 16);
        h.startSequence()
                .thenWaitUntil(() -> {
                    var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(champ.getMainHandItem().getItem());
                    h.assertTrue(id.getNamespace().equals("simplyswords"), "Campeão sem arma do Simply Swords: " + id);
                    h.assertTrue(!id.getPath().matches("^(iron|gold|diamond|netherite|runic)_.*")
                            && dev.aetherfall.lwe.compat.SimplySwordsCompat.DARK.stream().noneMatch(id.getPath()::contains),
                            "Campeão Villager devia ter arma única de luz/fogo/gelo/tempestade: " + id);
                    var vid = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(vet.getMainHandItem().getItem()).getPath();
                    h.assertTrue(vid.startsWith("diamond_"), "veterano numa Cidade: arma de diamante do Simply Swords: " + vid);
                    var bid = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(brute.getMainHandItem().getItem()).getPath();
                    h.assertTrue(java.util.List.of("greataxe", "greathammer", "scythe", "warglaive", "spear", "cutlass", "sai")
                            .stream().anyMatch(bid::endsWith), "Pillager veterano devia ter arma bruta: " + bid);
                    LivingWorld.LOG.info("Living World (teste): Campeão {}, veterano {}, Pillager {}", id, vid, bid);
                })
                .thenExecute(() -> champ.engage(z))
                .thenWaitUntil(() -> h.assertTrue(z.getHealth() < 480, "o Campeão não bateu forte no zumbi: " + z.getHealth()))
                .thenIdle(60)
                .thenExecute(() -> h.assertTrue(dev.aetherfall.lwe.compat.SimplySwordsCompat.present(),
                        "a habilidade da arma deu erro (ver o log) e foi desligada"))
                .thenExecute(sc::done)
                .thenSucceed();
    }

    /**
     * Cerco: os Pillagers atacam, a vila defende. Os Villagers formam a parede e esperam no lugar; os Pillagers é que
     * andam até eles (quando chegam perto, a vila vai para cima).
     */
    @GameTest(template = "arena", timeoutTicks = 500, batch = "combat_thevillageholdswhilepillagerscome")
    public static void theVillageHoldsWhilePillagersCome(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CombatStage.war(CombatStage.GUILD, CombatStage.LEGION, h.getLevel().getGameTime());
        Settlement v = sc.camp(CombatStage.GUILD), p = sc.camp(CombatStage.LEGION);
        List<CivilianBody> vs = new ArrayList<>(), ps = new ArrayList<>();
        for (int i = 0; i < 4; i++) vs.add(sc.fighter(v, VILLAGER, "guard", 5, 11 + i * 3, false));
        for (int i = 0; i < 4; i++) ps.add(sc.fighter(p, ILLAGER, "soldier", 27, 11 + i * 3, false));
        for (CivilianBody c : vs) CombatStage.order(c, dev.aetherfall.lwe.sim.combat.Posture.DEFEND);
        for (CivilianBody c : ps) CombatStage.order(c, dev.aetherfall.lwe.sim.combat.Posture.ATTACK);
        double v0 = vs.stream().mapToDouble(CivilianBody::getX).average().orElse(0);
        double p0 = ps.stream().mapToDouble(CivilianBody::getX).average().orElse(0);
        h.runAfterDelay(20, () -> CombatStage.engageAll(vs, ps));
        double[] worst = {0};
        h.succeedWhen(() -> {
            double vx = vs.stream().filter(CivilianBody::isAlive).mapToDouble(CivilianBody::getX).average().orElse(v0);
            double px = ps.stream().filter(CivilianBody::isAlive).mapToDouble(CivilianBody::getX).average().orElse(p0);
            // Enquanto os Pillagers estão longe, a vila espera no lugar (nunca mais que 3 blocos à frente).
            double gap = ps.stream().filter(CivilianBody::isAlive).mapToDouble(c -> c.getX() - v0).min().orElse(99);
            if (gap > dev.aetherfall.lwe.sim.combat.Posture.CHARGE_AT + 3) worst[0] = Math.max(worst[0], vx - v0);
            h.assertTrue(worst[0] <= 3, "a vila saiu da posição antes da hora: " + worst[0]);
            h.assertTrue(vs.stream().anyMatch(c -> c.combat.shape == Formation.LINE || c.combat.shape == Formation.TESTUDO),
                    "a vila não formou: " + vs.stream().map(c -> c.combat.shape.name()).toList());
            // Os Pillagers andaram até a vila.
            h.assertTrue(p0 - px > 10, "os Pillagers não vieram: andaram " + (p0 - px));
            sc.done();
        });
    }
}
