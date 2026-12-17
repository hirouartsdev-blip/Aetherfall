package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.combat.Formation;
import dev.aetherfall.lwe.sim.combat.GateTactics;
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
            // Não pega fogo no sol (senão perde vida sem ninguém atacar e o teste acredita que acertaram).
            zb.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, -1, 0, false, false));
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

    /** Pilar de pedra de {@code height} blocos com um topo 3x3. */
    static Vec3 pillar(GameTestHelper h, int x, int z, int height) {
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int y = 2; y < 2 + height; y++) h.setBlock(new BlockPos(x, y, z), stone);
        int top = 2 + height; // no chão da arena fica-se em y=2 (como nos outros testes)
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                h.setBlock(new BlockPos(x + dx, top - 1, z + dz), stone);

            }
        return Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(x, top, z)));
    }

    /**
     * Vantagem de altura: o vigia (alcance 20 no plano) em cima de um pilar de 10 blocos acerta um zumbi a 23 blocos
     * (do alto alcança 28).
     */
    @GameTest(template = "arena_tall", timeoutTicks = 300, batch = "combat_fromhighgroundthelookoutreachesfarther")
    public static void fromHighGroundTheLookoutReachesFarther(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        Vec3 top = pillar(h, 2, 16, 10);
        CivilianBody guard = CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", top, 0, false);
        guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Items.SPYGLASS));
        guard.setDutyWalk(top, null); // fica no posto, como o vigia da torre
        Zombie z = sc.dummy(25, 16);
        h.succeedWhen(() -> {
            h.assertTrue(z.getHealth() < 500, "o vigia no alto não acertou o zumbi a 23 blocos · alvo "
                    + (guard.archer.target() == null ? "-" : guard.archer.target().getType()) + " · mão " + guard.getMainHandItem()
                    + " · altura " + (guard.getY() - z.getY()));
            sc.done();
        });
    }

    /** O mesmo vigia no chão não alcança o zumbi a 23 blocos (alcance 20). */
    @GameTest(template = "arena_tall", timeoutTicks = 200, batch = "combat_onthegroundthelookoutdoesnotreachasfar")
    public static void onTheGroundTheLookoutDoesNotReachAsFar(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        Vec3 spot = pillar(h, 2, 16, 0);
        CivilianBody guard = CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", spot, 0, false);
        guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Items.SPYGLASS));
        guard.setDutyWalk(spot, null);
        Zombie z = sc.dummy(25, 16);
        h.runAfterDelay(140, () -> {
            h.assertTrue(z.getHealth() >= 500, "o vigia no chão acertou de longe demais");
            h.assertTrue(guard.archer.target() == null, "o vigia no chão mirou além do alcance");
            sc.done();
            h.succeed();
        });
    }

    /**
     * Morro de pedra com degraus: plataforma 5x5 de 5 blocos de altura (x 20 a 24) e uma rampa de degraus de 1 bloco
     * subindo do x 15 ao 19. Devolve o ponto no topo.
     */
    static int hillWithSteps(GameTestHelper h) {
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int x = 20; x <= 24; x++)
            for (int z = 14; z <= 18; z++)
                for (int y = 2; y < 7; y++) h.setBlock(new BlockPos(x, y, z), stone);
        for (int x = 15; x <= 19; x++)
            for (int z = 15; z <= 17; z++)
                for (int y = 2; y < 2 + (x - 14); y++) h.setBlock(new BlockPos(x, y, z), stone);
        return h.absolutePos(new BlockPos(0, 7, 0)).getY();
    }

    /** Besteiro no chão, morro com degraus perto: ele sobe e atira de cima no zumbi do outro lado. */
    @GameTest(template = "arena_tall", timeoutTicks = 400, batch = "combat_thecrossbowmanclimbsthehilltoshoot")
    public static void theCrossbowmanClimbsTheHillToShoot(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement p = sc.camp(CombatStage.LEGION);
        int topY = hillWithSteps(h);
        CivilianBody scout = sc.fighter(p, ILLAGER, "scout", 9, 16, true);
        Zombie z = sc.dummy(28, 4);
        h.runAfterDelay(20, () -> scout.engage(z));
        h.succeedWhen(() -> {
            h.assertTrue(scout.getY() >= topY - 1.01, "o besteiro não subiu no morro · altura " + (scout.getY() - z.getY())
                    + " · lugar " + scout.combat.highSpot + " · em " + h.relativePos(scout.blockPosition()).toShortString()
                    + " · busca: " + HighGroundSeeker.lastSearch);
            h.assertTrue(z.getHealth() < 500, "subiu, mas não acertou o zumbi");
            sc.done();
        });
    }

    // ------------------------------------------------------------------ portão e muro (arena alta)

    /**
     * Muro de pedra de 4 blocos atravessando a arena em z=16 (dentro da vila: z menor; fora: z maior), com vãos de 3
     * blocos; em cada vão, portões de cerca de 2 de altura (fechados, abertos ou nenhum). Registra os portões para o
     * povoado {@code home}. Devolve os portões na ordem dos vãos.
     */
    static List<dev.aetherfall.lwe.combat.site.GateInfo> wallWithGates(GameTestHelper h, Settlement home, String key,
                                                                        int[] gapStartX, String[] kind) {
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int x = 0; x < 32; x++)
            for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(x, y, 16), stone);
        List<dev.aetherfall.lwe.combat.site.GateInfo> gates = new ArrayList<>();
        for (int i = 0; i < gapStartX.length; i++) {
            List<BlockPos> blocks = new ArrayList<>();
            for (int x = gapStartX[i]; x < gapStartX[i] + 3; x++)
                for (int y = 2; y <= 3; y++) {
                    BlockPos rel = new BlockPos(x, y, 16);
                    var gate = net.minecraft.world.level.block.Blocks.OAK_FENCE_GATE.defaultBlockState()
                            .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, net.minecraft.core.Direction.SOUTH)
                            .setValue(net.minecraft.world.level.block.FenceGateBlock.OPEN, kind[i].equals("open"));
                    h.setBlock(rel, kind[i].equals("none") ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : gate);
                    if (!kind[i].equals("none")) blocks.add(h.absolutePos(rel)); // sem portão: só a abertura
                }
            gates.add(new dev.aetherfall.lwe.combat.site.GateInfo(key + "/" + i, h.absolutePos(new BlockPos(gapStartX[i] + 1, 2, 16)),
                    net.minecraft.core.Direction.SOUTH, 3, blocks));
        }
        dev.aetherfall.lwe.combat.site.DefenseSites.register(home.id(), new dev.aetherfall.lwe.combat.site.DefenseSite(home.id(),
                h.getLevel().dimension(), gates, List.of(), List.of(), List.of()));
        return gates;
    }

    /** Quanto o corpo está para fora do portão (positivo = fora da vila). */
    static double depth(net.minecraft.world.entity.Entity e, dev.aetherfall.lwe.combat.site.GateInfo g) {
        return e.getZ() - (g.center().getZ() + 0.5);
    }

    static Vec3 at1(GameTestHelper h, double x, double z) {
        return Vec3.atBottomCenterOf(h.absolutePos(new BlockPos((int) x, 2, (int) z)));
    }

    /** Portão fechado: os guardas esperam atrás dele, e os Pillagers de fora batem no portão. */
    @GameTest(template = "arena_tall", timeoutTicks = 500, batch = "combat_guardswaitbehindtheclosedgate")
    public static void guardsWaitBehindTheClosedGate(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD), p = sc.camp(CombatStage.LEGION);
        CombatStage.war(CombatStage.GUILD, CombatStage.LEGION, h.getLevel().getGameTime());
        var gate = wallWithGates(h, v, "teste-portao-fechado", new int[] {14}, new String[] {"closed"}).get(0);
        java.util.concurrent.atomic.AtomicBoolean askedToClose = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.function.BiConsumer<java.util.UUID, Boolean> listener = (id, close) -> { if (id.equals(v.id()) && close) askedToClose.set(true); };
        dev.aetherfall.lwe.combat.site.DefenseSites.addCloseListener(listener);
        List<CivilianBody> guards = new ArrayList<>();
        for (int i = 0; i < 3; i++) guards.add(CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", at1(h, 11 + i * 4, 6), 0, false));
        for (int i = 0; i < 2; i++) CombatStage.fighter(h.getLevel(), p, ILLAGER, "soldier", at1(h, 14 + i * 2, 26), 0, false);
        h.succeedWhen(() -> {
            for (CivilianBody g : guards) {
                double d = depth(g, gate);
                h.assertTrue(d < -3 && d > -8, g.getName().getString() + " não está na fila atrás do portão: " + String.format("%.1f", d)
                        + " · ordem " + g.combat.gateUntil + " lugar " + g.combat.slot);
                h.assertTrue(Math.abs(g.getX() - (gate.center().getX() + 0.5)) < 5, g.getName().getString() + " longe do portão");
            }
            h.assertTrue(GateWar.damage(h.getLevel(), gate.id()) > 0, "os Pillagers não bateram no portão");
            h.assertTrue(askedToClose.get(), "o combate não pediu para fechar os portões");
            dev.aetherfall.lwe.combat.site.DefenseSites.removeCloseListener(listener);
            dev.aetherfall.lwe.combat.site.DefenseSites.unregister(v.id());
            sc.done();
        });
    }

    /** O Ogro quebra o portão fechado (só os blocos do portão; o muro fica). */
    @GameTest(template = "arena_tall", timeoutTicks = 900, batch = "combat_anogrebreaksthegate")
    public static void anOgreBreaksTheGate(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD), g = sc.camp(CombatStage.CLAN);
        CombatStage.war(CombatStage.GUILD, CombatStage.CLAN, h.getLevel().getGameTime());
        var gate = wallWithGates(h, v, "teste-ogro", new int[] {14}, new String[] {"closed"}).get(0);
        for (int i = 0; i < 2; i++) CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", at1(h, 13 + i * 4, 8), 0, false);
        CivilianBody ogre = CombatStage.fighter(h.getLevel(), g, OGRE, "warrior", at1(h, 15, 25), 4, null);
        h.succeedWhen(() -> {
            h.assertTrue(dev.aetherfall.lwe.combat.site.DefenseSites.state(h.getLevel(), gate) == GateTactics.State.BROKEN,
                    "o portão ainda está de pé · dano " + GateWar.damage(h.getLevel(), gate.id()) + " · ogro fundo "
                            + String.format("%.1f", depth(ogre, gate)) + " lado " + String.format("%.1f", ogre.getX() - gate.center().getX() - 0.5)
                            + " · ordem até " + ogre.combat.gateUntil + " (agora " + h.getLevel().getGameTime() + ") lugar " + ogre.combat.slot
                            + " · alvo " + ogre.getTarget() + " · lutador " + ogre.isFighter());
            h.assertTrue(h.getBlockState(new BlockPos(13, 3, 16)).is(net.minecraft.world.level.block.Blocks.STONE), "o muro quebrou junto");
            dev.aetherfall.lwe.combat.site.DefenseSites.unregister(v.id());
            sc.done();
        });
    }

    /** Sem portão construído (só a abertura): os guardas fazem a fila do lado de fora, na frente, nunca no vão. */
    @GameTest(template = "arena_tall", timeoutTicks = 400, batch = "combat_withoutagatetheguardswallthegap")
    public static void withoutAGateTheGuardsWallTheGap(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD), p = sc.camp(CombatStage.LEGION);
        CombatStage.war(CombatStage.GUILD, CombatStage.LEGION, h.getLevel().getGameTime());
        var gate = wallWithGates(h, v, "teste-sem-portao", new int[] {14}, new String[] {"none"}).get(0);
        List<CivilianBody> guards = new ArrayList<>();
        for (int i = 0; i < 3; i++) guards.add(CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", at1(h, 11 + i * 4, 6), 0, false));
        // Os Pillagers ficam parados lá fora (só para dar o alerta).
        for (int i = 0; i < 2; i++) CombatStage.fighter(h.getLevel(), p, ILLAGER, "soldier", at1(h, 13 + i * 4, 29), 0, false).setNoAi(true);
        h.succeedWhen(() -> {
            int there = 0;
            StringBuilder far = new StringBuilder();
            for (CivilianBody g : guards) {
                h.assertTrue(g.combat.slot != null && g.combat.slot.z - (gate.center().getZ() + 0.5) >= 2.9,
                        g.getName().getString() + " não tem lugar na fila de fora: " + g.combat.slot);
                double d = g.position().distanceTo(g.combat.slot);
                if (d < 1.5) there++;
                else far.append(g.getName().getString()).append(String.format(" a %.1f (fundo %.1f) ", d, depth(g, gate)));
            }
            h.assertTrue(there >= 2, "a fila na frente da abertura não se formou: " + far);
            dev.aetherfall.lwe.combat.site.DefenseSites.unregister(v.id());
            sc.done();
        });
    }

    /** Besteiro da vila no ataque: sobe a rampa e fica no lugar de tiro registrado em cima do muro. */
    @GameTest(template = "arena_tall", timeoutTicks = 500, batch = "combat_thecrossbowmangoesupthewall")
    public static void theCrossbowmanGoesUpTheWall(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD), p = sc.camp(CombatStage.LEGION);
        CombatStage.war(CombatStage.GUILD, CombatStage.LEGION, h.getLevel().getGameTime());
        var gates = wallWithGates(h, v, "teste-muro", new int[] {8}, new String[] {"closed"});
        // Rampa de dentro até o alto do muro (muro de y 2 a 5: em cima fica-se em y 6).
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int x = 20; x <= 23; x++)
            for (int y = 2; y < 2 + (x - 19); y++) h.setBlock(new BlockPos(x, y, 15), stone);
        BlockPos spot = h.absolutePos(new BlockPos(25, 6, 16));
        dev.aetherfall.lwe.combat.site.DefenseSites.register(v.id(), new dev.aetherfall.lwe.combat.site.DefenseSite(v.id(),
                h.getLevel().dimension(), gates, List.of(new dev.aetherfall.lwe.combat.site.DefenseSite.FiringSpot(spot, net.minecraft.core.Direction.SOUTH)),
                List.of(new dev.aetherfall.lwe.combat.site.DefenseSite.Stairs(h.absolutePos(new BlockPos(19, 2, 15)), h.absolutePos(new BlockPos(23, 6, 15)))),
                List.of()));
        CivilianBody archer = CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", at1(h, 18, 8), 0, true);
        CombatStage.fighter(h.getLevel(), p, ILLAGER, "soldier", at1(h, 24, 27), 0, false).setNoAi(true);
        h.succeedWhen(() -> {
            h.assertTrue(archer.getY() >= spot.getY() - 0.05, "o besteiro não subiu no muro · em " + archer.blockPosition().toShortString()
                    + " · lugar " + archer.combat.highSpot + " · busca: " + HighGroundSeeker.lastSearch);
            dev.aetherfall.lwe.combat.site.DefenseSites.unregister(v.id());
            sc.done();
        });
    }

    /** Goblins não batem no portão fechado: vão para a outra entrada (portão aberto). */
    @GameTest(template = "arena_tall", timeoutTicks = 500, batch = "combat_goblinslookforanotherway")
    public static void goblinsLookForAnotherWay(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD), g = sc.camp(CombatStage.CLAN);
        CombatStage.war(CombatStage.GUILD, CombatStage.CLAN, h.getLevel().getGameTime());
        var gates = wallWithGates(h, v, "teste-goblins", new int[] {4, 24}, new String[] {"closed", "open"});
        CivilianBody guard = CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", at1(h, 6, 8), 0, false);
        List<CivilianBody> gobs = new ArrayList<>();
        for (int i = 0; i < 3; i++) gobs.add(CombatStage.fighter(h.getLevel(), g, GOBLIN, "warrior", at1(h, 4 + i * 2, 21), 0, null));
        h.runAfterDelay(20, () -> gobs.forEach(x -> x.engage(guard)));
        h.succeedWhen(() -> {
            h.assertTrue(GateWar.damage(h.getLevel(), gates.get(0).id()) == 0, "Goblin bateu no portão fechado");
            // Na outra entrada (lutando com quem fecha o vão) ou já do lado de dentro.
            Vec3 other = Vec3.atBottomCenterOf(gates.get(1).center());
            long through = gobs.stream().filter(x -> x.isAlive() && (depth(x, gates.get(1)) < 0 || x.position().distanceTo(other) < 4)).count();
            h.assertTrue(through >= 2, "os Goblins não foram para a outra entrada: " + gobs.stream()
                    .map(x -> String.format("(%.0f, %.0f)", x.getX() - gates.get(0).center().getX(), depth(x, gates.get(0)))).toList());
            dev.aetherfall.lwe.combat.site.DefenseSites.unregister(v.id());
            sc.done();
        });
    }

    // ------------------------------------------------------------------ incursão em estrutura perigosa

    /**
     * Masmorra de teste: sala de pedregulho de 7x7 (x 18 a 24, z 10 a 16, paredes de y 2 a 5, teto em 6) com um spawner
     * vazio no meio e uma entrada de 3x3 na parede oeste (x 18).
     */
    static dev.aetherfall.lwe.combat.raid.DungeonRaid.Target dungeon(GameTestHelper h, Settlement home, String id) {
        var cobble = net.minecraft.world.level.block.Blocks.MOSSY_COBBLESTONE.defaultBlockState();
        for (int x = 18; x <= 24; x++)
            for (int z = 10; z <= 16; z++)
                for (int y = 2; y <= 6; y++) {
                    boolean wall = x == 18 || x == 24 || z == 10 || z == 16 || y == 6;
                    boolean door = x == 18 && z >= 12 && z <= 14 && y <= 4;
                    if (wall && !door) h.setBlock(new BlockPos(x, y, z), cobble);
                }
        h.setBlock(new BlockPos(21, 2, 13), net.minecraft.world.level.block.Blocks.SPAWNER.defaultBlockState());
        BlockPos a = h.absolutePos(new BlockPos(18, 2, 10)), b = h.absolutePos(new BlockPos(24, 6, 16));
        return new dev.aetherfall.lwe.combat.raid.DungeonRaid.Target(id, home.id(), h.getLevel().dimension(),
                net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(a, b),
                List.of(h.absolutePos(new BlockPos(21, 2, 13))), List.of(h.absolutePos(new BlockPos(18, 2, 13))));
    }

    /** Vila sem força: o pelotão tapa a entrada bloco a bloco com pedregulho do estoque, do lado de fora. */
    @GameTest(template = "arena_tall", timeoutTicks = 600, batch = "combat_aweakvillagesealsthedungeon")
    public static void aWeakVillageSealsTheDungeon(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        v.stockpile().setSlots(Math.max(4, v.stockpile().slots()));
        // 5 pedregulhos e tábuas: acaba o pedregulho e continua com tábua (combinado com o chat das vilas).
        v.stockpile().add(Key.of("minecraft", "cobblestone"), 5);
        v.stockpile().add(Key.of("minecraft", "oak_planks"), 10);
        var t = dungeon(h, v, "teste-tapar");
        List<CivilianBody> guards = new ArrayList<>();
        for (int i = 0; i < 2; i++) guards.add(CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", sc.at(6, 12 + i * 2), 0, false));
        List<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> out = new ArrayList<>();
        java.util.function.Consumer<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> l = out::add;
        dev.aetherfall.lwe.combat.raid.DungeonRaid.addResultListener(l);
        h.runAfterDelay(20, () -> h.assertTrue(dev.aetherfall.lwe.combat.raid.DungeonRaid.request(h.getLevel(), t,
                dev.aetherfall.lwe.sim.combat.RaidRules.Mode.SEAL, true), "a incursão não saiu"));
        h.succeedWhen(() -> {
            for (int z = 12; z <= 14; z++)
                for (int y = 2; y <= 4; y++)
                    h.assertTrue(h.getBlockState(new BlockPos(18, y, z)).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)
                                    || h.getBlockState(new BlockPos(18, y, z)).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS),
                            "a entrada ainda está aberta em z=" + z + " y=" + y);
            h.assertTrue(out.stream().anyMatch(o -> o.result() == dev.aetherfall.lwe.combat.raid.DungeonRaid.Result.SEALED), "sem resultado");
            for (CivilianBody g : guards) h.assertTrue(g.getX() < h.absolutePos(new BlockPos(18, 2, 13)).getX(), "um guarda ficou preso lá dentro");
            h.assertTrue(v.stockpile().count(Key.of("minecraft", "cobblestone")) == 0 && v.stockpile().count(Key.of("minecraft", "oak_planks")) == 6,
                    "não gastou 5 pedregulhos e 4 tábuas do estoque");
            dev.aetherfall.lwe.combat.raid.DungeonRaid.removeResultListener(l);
            sc.done();
        });
    }

    /** Vila com força: o pelotão entra, quebra o spawner no tempo de um jogador e põe uma tocha. */
    @GameTest(template = "arena_tall", timeoutTicks = 800, batch = "combat_soldiersbreakthespawner")
    public static void soldiersBreakTheSpawner(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        v.stockpile().setSlots(Math.max(4, v.stockpile().slots()));
        v.stockpile().add(Key.of("minecraft", "torch"), 4);
        var t = dungeon(h, v, "teste-limpar");
        for (int i = 0; i < 3; i++) CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", sc.at(6, 11 + i * 2), 12, false);
        List<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> out = new ArrayList<>();
        java.util.function.Consumer<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> l = out::add;
        dev.aetherfall.lwe.combat.raid.DungeonRaid.addResultListener(l);
        long[] asked = {0};
        h.runAfterDelay(20, () -> {
            asked[0] = h.getLevel().getGameTime();
            h.assertTrue(dev.aetherfall.lwe.combat.raid.DungeonRaid.request(h.getLevel(), t,
                    dev.aetherfall.lwe.sim.combat.RaidRules.Mode.CLEAR, true), "a incursão não saiu");
        });
        h.succeedWhen(() -> {
            h.assertTrue(!h.getBlockState(new BlockPos(21, 2, 13)).is(net.minecraft.world.level.block.Blocks.SPAWNER), "o spawner continua lá");
            h.assertTrue(out.stream().anyMatch(o -> o.result() == dev.aetherfall.lwe.combat.raid.DungeonRaid.Result.CLEARED), "sem resultado");
            h.assertTrue(v.stockpile().count(Key.of("minecraft", "torch")) == 3, "não pôs a tocha");
            h.assertTrue(h.getLevel().getGameTime() - asked[0] >= dev.aetherfall.lwe.sim.combat.RaidRules.SPAWNER_BREAK_TICKS,
                    "quebrou rápido demais (tem que ser no tempo de um jogador)");
            dev.aetherfall.lwe.combat.raid.DungeonRaid.removeResultListener(l);
            sc.done();
        });
    }

    /**
     * Aventura: o grupo entra na masmorra, abre o baú, veste o peitoral de diamante (melhor que a cota de malha), não
     * veste o capacete amaldiçoado, e leva o pão para o estoque e o capacete para a tesouraria da vila.
     */
    @GameTest(template = "arena_tall", timeoutTicks = 800, batch = "combat_adventurerslootthedungeonchest")
    public static void adventurersLootTheDungeonChest(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        v.stockpile().setSlots(Math.max(4, v.stockpile().slots()));
        var t = dungeon(h, v, "teste-aventura");
        h.setBlock(new BlockPos(21, 2, 13), net.minecraft.world.level.block.Blocks.AIR); // sem spawner: só o baú
        h.setBlock(new BlockPos(23, 2, 15), net.minecraft.world.level.block.Blocks.CHEST);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getBlockEntity(new BlockPos(23, 2, 15));
        ItemStack helmet = new ItemStack(Items.IRON_HELMET);
        helmet.enchant(h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.BINDING_CURSE), 1);
        chest.setItem(0, new ItemStack(Items.DIAMOND_CHESTPLATE));
        chest.setItem(1, helmet);
        chest.setItem(2, new ItemStack(Items.BREAD, 5));
        List<CivilianBody> party = new ArrayList<>();
        for (int i = 0; i < 2; i++) party.add(CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", sc.at(6, 12 + i * 2), 0, false));
        List<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> out = new ArrayList<>();
        java.util.function.Consumer<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> l = out::add;
        dev.aetherfall.lwe.combat.raid.DungeonRaid.addResultListener(l);
        h.runAfterDelay(20, () -> h.assertTrue(dev.aetherfall.lwe.combat.raid.DungeonRaid.request(h.getLevel(), t,
                dev.aetherfall.lwe.sim.combat.RaidRules.Mode.ADVENTURE, true), "a aventura não saiu"));
        h.succeedWhen(() -> {
            h.assertTrue(out.stream().anyMatch(o -> o.result() == dev.aetherfall.lwe.combat.raid.DungeonRaid.Result.LOOTED), "sem resultado");
            h.assertTrue(chest.isEmpty(), "o baú não foi esvaziado");
            h.assertTrue(party.stream().anyMatch(b -> b.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE)),
                    "ninguém vestiu o peitoral de diamante");
            h.assertTrue(party.stream().noneMatch(b -> b.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                    && dev.aetherfall.lwe.combat.loot.LootJudge.cursed(b.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD))),
                    "vestiram o capacete amaldiçoado");
            h.assertTrue(v.stockpile().count(Key.of("minecraft", "bread")) == 5, "o pão não foi para o estoque");
            var treasury = dev.aetherfall.lwe.combat.loot.LootSavedData.get(h.getLevel().getServer()).treasury(v.id());
            h.assertTrue(treasury.stream().anyMatch(dev.aetherfall.lwe.combat.loot.LootJudge::cursed), "o capacete amaldiçoado não foi para a tesouraria");
            dev.aetherfall.lwe.combat.raid.DungeonRaid.removeResultListener(l);
            sc.done();
        });
    }

    /** Mexer agachado, por trás, na mochila do aventureiro: ele pega o que o jogador tinha na mão. De frente, não. */
    @GameTest(template = "arena", timeoutTicks = 100, batch = "combat_touchingthebackpackgetsyourobbed")
    public static void touchingTheBackpackGetsYouRobbed(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        CivilianBody b = sc.fighter(v, VILLAGER, "guard", 16, 16, false);
        b.setNoAi(true);
        b.setYRot(0);
        b.setYHeadRot(0);
        b.setBackpack(new ItemStack(Items.BUNDLE));
        var p = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
        // De frente (sul, +z é para onde ele olha): nada acontece.
        p.setPos(b.getX(), b.getY(), b.getZ() + 1.5);
        p.setShiftKeyDown(true);
        dev.aetherfall.lwe.combat.loot.BackpackTheft.interact(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(p, InteractionHand.MAIN_HAND, b));
        h.assertTrue(p.getMainHandItem().is(Items.DIAMOND), "roubou de frente");
        // Por trás: leva o diamante.
        p.setPos(b.getX(), b.getY(), b.getZ() - 1.5);
        dev.aetherfall.lwe.combat.loot.BackpackTheft.interact(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(p, InteractionHand.MAIN_HAND, b));
        h.assertTrue(p.getMainHandItem().isEmpty(), "não roubou por trás");
        h.assertTrue(dev.aetherfall.lwe.combat.loot.LootSavedData.get(h.getLevel().getServer()).treasury(v.id()).stream()
                .anyMatch(s -> s.is(Items.DIAMOND)), "o diamante não foi para a vila");
        sc.done();
        h.succeed();
    }

    /** Em qualquer luta, o mago cura o guarda ferido ao lado dele (sem o Iron's: poção de regeneração arremessada). */
    @GameTest(template = "arena", timeoutTicks = 300, batch = "combat_themagehealsahurtguard")
    public static void theMageHealsAHurtGuard(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        CivilianBody mage = CombatStage.fighter(h.getLevel(), v, VILLAGER, "mage", sc.at(8, 16), 0);
        CivilianBody guard = sc.fighter(v, VILLAGER, "guard", 11, 16, false);
        guard.setNoAi(true);
        guard.setHealth(guard.getMaxHealth() * 0.3f);
        Zombie z = sc.dummy(24, 16);
        h.runAfterDelay(10, () -> mage.engage(z));
        h.succeedWhen(() -> {
            h.assertTrue(guard.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION) || guard.getHealth() > guard.getMaxHealth() * 0.45f,
                    "o mago não curou o guarda · ajuda=" + mage.combat.supportTarget);
            sc.done();
        });
    }

    /** Guarda sentado (lazer da vila) que entra em luta levanta na hora; não fica sentado na formação. */
    @GameTest(template = "arena", timeoutTicks = 100, batch = "combat_aseatedguardstandsupforthefight")
    public static void aSeatedGuardStandsUpForTheFight(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        CivilianBody g = sc.fighter(v, VILLAGER, "guard", 8, 16, false);
        g.busyHands(CivilianBody.HANDS_SIT, 100);
        Zombie z = sc.dummy(14, 16);
        g.engage(z);
        h.runAfterDelay(5, () -> {
            h.assertTrue(g.hands() != CivilianBody.HANDS_SIT, "o guarda continua sentado na luta");
            sc.done();
            h.succeed();
        });
    }

    /**
     * Mundo aleatório (pedido do dono: "cada jogador vai jogar num mundo próprio"): a porta da masmorra fica do outro
     * lado de um lago, um bloco acima da água (como a torre do Dungeon Crawl que caiu num pântano). O grupo nada, sai da
     * água pela porta, abre o baú e ninguém se afoga.
     */
    @GameTest(template = "arena_tall", timeoutTicks = 1600, batch = "combat_adventurerscrossapondtothedoor")
    public static void adventurersCrossAPondToTheDoor(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        v.stockpile().setSlots(Math.max(4, v.stockpile().slots()));
        var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState();
        var water = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
        // Chão alto (pisa em y=4) com um lago de 2 de fundo que corta a arena de ponta a ponta.
        for (int x = 1; x <= 30; x++)
            for (int z = 1; z <= 30; z++)
                for (int y = 2; y <= 3; y++)
                    h.setBlock(new BlockPos(x, y, z), x >= 11 && x <= 16 ? water : dirt);
        // Sala do outro lado: chão um bloco acima da água, parede, porta de frente para o lago.
        for (int x = 17; x <= 23; x++)
            for (int z = 10; z <= 16; z++)
                for (int y = 4; y <= 8; y++) {
                    boolean wall = x == 17 || x == 23 || z == 10 || z == 16 || y == 8 || y == 4;
                    boolean door = x == 17 && z == 13 && (y == 5 || y == 6);
                    h.setBlock(new BlockPos(x, y, z), wall && !door ? stone : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
        BlockPos chestAt = new BlockPos(21, 5, 13);
        h.setBlock(chestAt, net.minecraft.world.level.block.Blocks.CHEST);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getBlockEntity(chestAt);
        chest.setItem(0, new ItemStack(Items.GOLD_INGOT, 3));
        var t = new dev.aetherfall.lwe.combat.raid.DungeonRaid.Target("teste-lago", v.id(), h.getLevel().dimension(),
                net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(h.absolutePos(new BlockPos(17, 4, 10)), h.absolutePos(new BlockPos(23, 8, 16))),
                List.of(), List.of(h.absolutePos(new BlockPos(17, 5, 13))));
        List<CivilianBody> party = new ArrayList<>();
        for (int i = 0; i < 2; i++) party.add(CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", sc.at(5, 12 + i * 2), 0, false));
        return_adventure(h, sc, v, t, party, chest);
    }

    /** Mundo aleatório: a masmorra fica embaixo da terra, com uma escada (degraus de um bloco) descendo 10 andares. */
    @GameTest(template = "arena_tall", timeoutTicks = 1600, batch = "combat_adventurerswalkdownstairstothedungeon")
    public static void adventurersWalkDownStairsToTheDungeon(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        v.stockpile().setSlots(Math.max(4, v.stockpile().slots()));
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        // Morro de pedra (topo em y=12) cobrindo quase toda a arena.
        for (int x = 1; x <= 30; x++)
            for (int z = 1; z <= 30; z++)
                for (int y = 2; y <= 12; y++) h.setBlock(new BlockPos(x, y, z), stone);
        // Escada: de x=6 (chão 12) descendo um bloco por passo até x=16 (chão 2), 3 de largura.
        for (int i = 0; i <= 10; i++)
            for (int z = 12; z <= 14; z++) {
                int floor = 12 - i;
                for (int y = floor + 1; y <= Math.min(floor + 3, 12); y++) h.setBlock(new BlockPos(6 + i, y, z), air);
            }
        // Sala embaixo da terra no fim da escada.
        for (int x = 16; x <= 22; x++)
            for (int z = 10; z <= 16; z++)
                for (int y = 3; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), air);
        BlockPos chestAt = new BlockPos(21, 3, 13);
        h.setBlock(chestAt, net.minecraft.world.level.block.Blocks.CHEST);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) h.getBlockEntity(chestAt);
        chest.setItem(0, new ItemStack(Items.GOLD_INGOT, 3));
        var t = new dev.aetherfall.lwe.combat.raid.DungeonRaid.Target("teste-escada", v.id(), h.getLevel().dimension(),
                net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(h.absolutePos(new BlockPos(16, 2, 10)), h.absolutePos(new BlockPos(22, 6, 16))),
                List.of(), List.of(h.absolutePos(new BlockPos(6, 13, 13))));
        List<CivilianBody> party = new ArrayList<>();
        for (int i = 0; i < 2; i++)
            party.add(CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 13, 12 + i * 2))), 0, false));
        return_adventure(h, sc, v, t, party, chest);
    }

    /** Manda a aventura e espera: baú aberto, resultado LOOTED, ninguém morto. */
    static void return_adventure(GameTestHelper h, Scene sc, Settlement v, dev.aetherfall.lwe.combat.raid.DungeonRaid.Target t,
                                 List<CivilianBody> party, net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
        List<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> out = new ArrayList<>();
        java.util.function.Consumer<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> l = out::add;
        dev.aetherfall.lwe.combat.raid.DungeonRaid.addResultListener(l);
        h.runAfterDelay(20, () -> h.assertTrue(dev.aetherfall.lwe.combat.raid.DungeonRaid.request(h.getLevel(), t,
                dev.aetherfall.lwe.sim.combat.RaidRules.Mode.ADVENTURE, true), "a aventura não saiu"));
        h.succeedWhen(() -> {
            h.assertTrue(party.stream().allMatch(CivilianBody::isAlive), "alguém morreu (afogado?)");
            h.assertTrue(chest.isEmpty(), "o baú não foi aberto · grupo em " + party.stream()
                    .map(b -> b.blockPosition().subtract(h.absolutePos(BlockPos.ZERO)).toShortString()).toList());
            h.assertTrue(out.stream().anyMatch(o -> o.result() == dev.aetherfall.lwe.combat.raid.DungeonRaid.Result.LOOTED), "sem resultado LOOTED");
            dev.aetherfall.lwe.combat.raid.DungeonRaid.removeResultListener(l);
            sc.done();
        });
    }

    /** "Quando eles veem que a coisa ficou feia, eles voltam": grupo muito ferido desiste e volta. */
    @GameTest(template = "arena_tall", timeoutTicks = 200, batch = "combat_ahurtpartyturnsback")
    public static void aHurtPartyTurnsBack(GameTestHelper h) {
        Scene sc = Scene.of(h);
        Settlement v = sc.camp(CombatStage.GUILD);
        var t = dungeon(h, v, "teste-feio");
        List<CivilianBody> party = new ArrayList<>();
        for (int i = 0; i < 3; i++) party.add(CombatStage.fighter(h.getLevel(), v, VILLAGER, "guard", sc.at(6, 11 + i * 2), 0, false));
        List<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> out = new ArrayList<>();
        java.util.function.Consumer<dev.aetherfall.lwe.combat.raid.DungeonRaid.Outcome> l = out::add;
        dev.aetherfall.lwe.combat.raid.DungeonRaid.addResultListener(l);
        h.runAfterDelay(20, () -> {
            h.assertTrue(dev.aetherfall.lwe.combat.raid.DungeonRaid.request(h.getLevel(), t,
                    dev.aetherfall.lwe.sim.combat.RaidRules.Mode.ADVENTURE, true), "a aventura não saiu");
            for (CivilianBody b : party) b.setHealth(b.getMaxHealth() * 0.3f); // apanharam feio
        });
        h.succeedWhen(() -> {
            h.assertTrue(out.stream().anyMatch(o -> o.result() == dev.aetherfall.lwe.combat.raid.DungeonRaid.Result.RETREATED), "não voltaram");
            h.assertTrue(!dev.aetherfall.lwe.combat.raid.DungeonRaid.active("teste-feio"), "a incursão continua");
            dev.aetherfall.lwe.combat.raid.DungeonRaid.removeResultListener(l);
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
