package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Guardas e Campeão com corpo: equipamento, socorro, escudo e recuo. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GuardGameTests {
    private static final Key GUILD = Key.lwe("merchant_guild"), VILLAGER = Key.lwe("villager");

    private GuardGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    /** Um teste: assentamento, moradores e corpos criados aqui; {@link #cleanup} apaga tudo no fim. */
    private record Scene(GameTestHelper h, Settlement home, List<Persona> people, List<net.minecraft.world.entity.Entity> extra) {
        private static final List<net.minecraft.server.level.ServerPlayer> watchers = new ArrayList<>();

        static Scene of(GameTestHelper h) {
            Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 2, 4)));
            Settlement s = new Settlement(UUID.randomUUID(), "Vila do teste", Optional.of(GUILD), DimensionKeys.location(h.getLevel(), c),
                    24, List.of(), Optional.empty());
            sim().communities().addSettlement(s);
            Scene sc = new Scene(h, s, new ArrayList<>(), new ArrayList<>());
            // Sem jogador por perto o mod tira o corpo do mundo: um jogador de teste fica olhando.
            // Com o Iron's Spells (teste dos magos), o jogador de teste não pode entrar: o Iron's manda a configuração
            // para ele, que não tem conexão de verdade, e dá erro. Aí os corpos ficam presos no mundo (pin).
            if (net.neoforged.fml.ModList.get().isLoaded("irons_spellbooks")) return sc;
            @SuppressWarnings("removal")
            net.minecraft.server.level.ServerPlayer watcher = h.makeMockServerPlayerInLevel();
            Vec3 w = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(10, 2, 10)));
            watcher.moveTo(w.x, w.y, w.z);
            sc.watchers.add(watcher);
            return sc;
        }

        CivilianBody body(String job, BlockPos at) {
            Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(at));
            Persona p = sim().createPersona(job, VILLAGER, home.faction(), DimensionKeys.location(h.getLevel(), pos),
                    h.getLevel().getGameTime()).orElseThrow();
            // Combate tático: 1 em 4 guardas é besteiro (sem escudo); estes testes querem o guarda de espada e escudo.
            for (int i = 0; i < 40 && dev.aetherfall.lwe.combat.CombatRoles.crossbowmanById(p.id(), VILLAGER, job); i++) {
                sim().personas().remove(p.id());
                p = sim().createPersona(job, VILLAGER, home.faction(), DimensionKeys.location(h.getLevel(), pos),
                        h.getLevel().getGameTime()).orElseThrow();
            }
            if (!sim().assignProfession(p, Key.lwe(job))) throw new AssertionError("profissão recusada: " + job);
            sim().moveIn(home, p);
            people.add(p);
            bodies().pin(p.id());
            return (CivilianBody) bodies().embody(h.getLevel(), p).orElseThrow();
        }

        Zombie zombie(BlockPos at) {
            Zombie z = h.spawn(EntityType.ZOMBIE, at);
            z.setNoAi(true);
            extra.add(z);
            return z;
        }

        void cleanup() {
            for (Persona p : people) {
                bodies().unpin(p.id());
                bodies().body(p.id()).ifPresent(net.minecraft.world.entity.Entity::discard);
                sim().killPersona(p, 0);
                sim().personas().remove(p.id());
            }
            extra.forEach(net.minecraft.world.entity.Entity::discard);
            sim().abandonSettlement(home);
            for (var w : List.copyOf(watchers)) {
                if (w.level() != h.getLevel()) continue;
                if (w.distanceToSqr(Vec3.atCenterOf(h.absolutePos(BlockPos.ZERO))) > 32 * 32) continue;
                h.getLevel().removePlayerImmediately(w, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                watchers.remove(w);
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "guards_guardsweartheirkitandthechampionhasitsownbody")
    public static void guardsWearTheirKitAndTheChampionHasItsOwnBody(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody guard = sc.body("guard", new BlockPos(2, 2, 2));
        CivilianBody champ = sc.body("champion", new BlockPos(5, 2, 2));
        h.assertTrue(champ.getType() == LweEntities.VILLAGER_CHAMPION.get(), "o Campeão ganhou o corpo de Villager comum");
        h.assertTrue(guard.getType() == LweEntities.VILLAGER_GUARD.get(), "o guarda Villager não ganhou o corpo de guarda");
        h.startSequence()
                .thenWaitUntil(() -> {
                    // Vila nova (acampamento) e recrutas: couro e espada de pedra; o Campeão sobe uma patente (malha... mas
                    // o acampamento só dá couro). Escudo na outra mão do guarda.
                    h.assertTrue(guard.getMainHandItem().is(Items.STONE_SWORD), "guarda sem espada: " + guard.getMainHandItem());
                    h.assertTrue(guard.getOffhandItem().is(Items.SHIELD), "guarda sem escudo");
                    h.assertTrue(guard.getItemBySlot(EquipmentSlot.HEAD).is(Items.LEATHER_HELMET), "guarda sem capacete");
                    h.assertTrue(guard.getItemBySlot(EquipmentSlot.CHEST).is(Items.LEATHER_CHESTPLATE), "guarda sem peitoral");
                    h.assertTrue(guard.getArmorValue() >= 4, "a armadura do guarda não protege: " + guard.getArmorValue());
                    h.assertTrue(champ.getMainHandItem().is(Items.STONE_AXE), "Campeão sem machado: " + champ.getMainHandItem());
                    h.assertTrue(champ.getItemBySlot(EquipmentSlot.FEET).is(Items.LEATHER_BOOTS), "o Campeão veste o conjunto inteiro");
                    h.assertTrue(champ.getMaxHealth() >= 70, "Campeão fraco: " + champ.getMaxHealth());
                    h.assertTrue(champ.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > 0.23,
                            "o Campeão devia ser mais rápido que o Ogro");
                    h.assertTrue(champ.getMaxHealth() > 1.5f * guard.getMaxHealth(), "o Campeão devia aguentar bem mais que o guarda");
                })
                // Deixou de ser guarda: devolve tudo o que o mod deu.
                .thenExecute(() -> sim().assignProfession(sc.people().get(0), Key.lwe("gatherer")))
                .thenWaitUntil(() -> {
                    // Deixou de ser guarda: volta ao corpo de Villager comum, sem nada nas mãos.
                    var now = bodies().body(sc.people().get(0).id()).orElse(null);
                    h.assertTrue(now != null && now.getType() == LweEntities.VILLAGER.get(), "o ex-guarda não voltou ao corpo de Villager");
                    h.assertTrue(now.getMainHandItem().isEmpty() && now.getOffhandItem().isEmpty()
                            && now.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && now.getItemBySlot(EquipmentSlot.CHEST).isEmpty(),
                            "quem deixou de ser guarda continuou armado");
                })
                .thenExecute(sc::cleanup)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "guards_geargrowswiththevillageandwitheachguard")
    public static void gearGrowsWithTheVillageAndWithEachGuard(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody rookie = sc.body("guard", new BlockPos(2, 2, 2));
        CivilianBody veteran = sc.body("guard", new BlockPos(5, 2, 2));
        sc.people().get(1).addVeterancy(12);   // veterano
        sc.home().setTier(dev.aetherfall.lwe.sim.settlement.SettlementTier.HAMLET);
        h.startSequence()
                // Aldeia: os dois em malha (o veterano espera a vila crescer).
                .thenWaitUntil(() -> {
                    h.assertTrue(rookie.getItemBySlot(EquipmentSlot.CHEST).is(Items.CHAINMAIL_CHESTPLATE), "recruta da aldeia: malha");
                    h.assertTrue(veteran.getItemBySlot(EquipmentSlot.CHEST).is(Items.CHAINMAIL_CHESTPLATE), "veterano da aldeia: malha");
                })
                // Virou Cidade: o veterano passa a diamante; o recruta continua na malha.
                .thenExecute(() -> sc.home().setTier(dev.aetherfall.lwe.sim.settlement.SettlementTier.TOWN))
                .thenWaitUntil(() -> {
                    h.assertTrue(veteran.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE), "veterano da cidade: diamante");
                    h.assertTrue(veteran.getMainHandItem().is(Items.DIAMOND_SWORD), "veterano da cidade: espada de diamante");
                    h.assertTrue(veteran.getItemBySlot(EquipmentSlot.LEGS).is(Items.DIAMOND_LEGGINGS), "diamante é o conjunto inteiro");
                    h.assertTrue(rookie.getItemBySlot(EquipmentSlot.CHEST).is(Items.CHAINMAIL_CHESTPLATE), "o recruta não sobe sem experiência");
                })
                .thenExecute(sc::cleanup)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "guards_thelookoutkeepsthespyglass")
    public static void theLookoutKeepsTheSpyglass(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody guard = sc.body("guard", new BlockPos(2, 2, 2));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Items.SPYGLASS));
        h.runAtTickTime(120, () -> {
            h.assertTrue(guard.getMainHandItem().is(Items.SPYGLASS), "a espada tomou o lugar da luneta do vigia");
            h.assertTrue(guard.getOffhandItem().is(Items.BOW) || guard.getOffhandItem().is(Items.CROSSBOW),
                    "o vigia não tem arco nem besta na outra mão: " + guard.getOffhandItem());
            h.assertTrue(guard.getItemBySlot(EquipmentSlot.CHEST).is(Items.LEATHER_CHESTPLATE), "o vigia ficou sem armadura");
            sc.cleanup();
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "guards_thelookoutshootsandgoesbacktothespyglass")
    public static void theLookoutShootsAndGoesBackToTheSpyglass(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody guard = sc.body("guard", new BlockPos(2, 2, 2));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(Items.SPYGLASS));
        Zombie z = sc.zombie(new BlockPos(8, 2, 8)); // a área do teste tem 9x9 blocos, cercada de barreira
        z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(500);
        z.setHealth(500);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(z.getHealth() < 500, "o vigia não acertou o zumbi · mão " + guard.getMainHandItem()
                        + " · outra " + guard.getOffhandItem() + " · alvo " + (guard.archer.target == null ? "-" : guard.archer.target.getType())
                        + " · carga " + guard.archer.charge + " · vê " + guard.hasLineOfSight(z) + " · tipo " + guard.getType()
                        + " · vivo " + guard.isAlive() + " · removido " + guard.isRemoved()))
                .thenExecute(() -> {
                    h.assertTrue(guard.getMainHandItem().is(Items.BOW) || guard.getMainHandItem().is(Items.CROSSBOW),
                            "o vigia não trocou para a arma: " + guard.getMainHandItem());
                    h.assertTrue(guard.getTarget() == null, "o vigia foi lutar corpo a corpo em vez de atirar do posto");
                    z.discard();
                })
                .thenWaitUntil(() -> h.assertTrue(guard.getMainHandItem().is(Items.SPYGLASS), "o vigia não voltou para a luneta"))
                .thenExecute(sc::cleanup)
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "guards_avillagerunderattackcallstheclosestguards")
    public static void aVillagerUnderAttackCallsTheClosestGuards(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody farmer = sc.body("gatherer", new BlockPos(2, 2, 2));
        // O zumbi está invisível: os guardas não o veem; só o pedido de socorro os traz.
        CivilianBody near = sc.body("guard", new BlockPos(8, 2, 0));
        CivilianBody mid = sc.body("guard", new BlockPos(0, 2, 8));
        CivilianBody far = sc.body("guard", new BlockPos(8, 2, 8));
        Zombie z = sc.zombie(new BlockPos(3, 2, 2));
        z.setInvisible(true);
        z.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY, 1000, 0, false, false));
        farmer.hurt(h.getLevel().damageSources().mobAttack(z), 1f);
        h.succeedWhen(() -> {
            h.assertTrue(near.getTarget() == z, "o guarda mais perto não veio");
            h.assertTrue(mid.getTarget() == z, "o segundo guarda mais perto não veio");
            h.assertTrue(far.getTarget() != z, "o terceiro guarda devia continuar a ronda");
            sc.cleanup();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "guards_theguardraisestheshieldbetweenblows")
    public static void theGuardRaisesTheShieldBetweenBlows(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody guard = sc.body("guard", new BlockPos(2, 2, 2));
        Zombie z = sc.zombie(new BlockPos(3, 2, 2));
        z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(500);
        z.setHealth(500);
        h.runAfterDelay(45, () -> guard.engage(z)); // depois de receber o equipamento
        h.succeedWhen(() -> {
            h.assertTrue(z.getHealth() < 500, "o guarda não bateu");
            h.assertTrue(guard.isUsingItem() && guard.getUseItem().is(Items.SHIELD), "o guarda não levantou o escudo");
            sc.cleanup();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "guards_abadlyhurtguardfallsback")
    public static void aBadlyHurtGuardFallsBack(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody guard = sc.body("guard", new BlockPos(2, 2, 2));
        Zombie z = sc.zombie(new BlockPos(3, 2, 2));
        h.runAfterDelay(45, () -> {
            guard.engage(z);
            guard.setHealth(guard.getMaxHealth() * 0.15f);
        });
        h.runAfterDelay(50, () -> h.succeedWhen(() -> {
            h.assertTrue(guard.retreating(), "o guarda ferido não recuou");
            h.assertTrue(guard.getTarget() == null, "o guarda ferido continua na luta");
            sc.cleanup();
        }));
    }

    /**
     * O mago luta de longe: um zumbi parado a 8 blocos leva dano de magia (Iron's, se instalado; poção, se não) sem o
     * mago encostar nele, e o mago ganha experiência em magia. Com o Iron's, ele aprende primeiro uma magia de ataque.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "guards_amagefightsfromafar")
    public static void aMageFightsFromAfar(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody mage = sc.body("mage", new BlockPos(1, 2, 4));
        Persona p = sc.people().get(0);
        var magic = sim().magic();
        if (!magic.catalog().isEmpty()) {
            var learned = magic.study(p, new java.util.SplittableRandom(7)).orElseThrow();
            LivingWorld.LOG.info("Living World (teste): o mago aprendeu {} ({}), catálogo com {} magias",
                    learned.id(), learned.role(), magic.catalog().size());
            h.assertTrue(learned.role() == dev.aetherfall.lwe.sim.magic.SpellInfo.Role.ATTACK, "a primeira magia não é de ataque");
        }
        Zombie z = sc.zombie(new BlockPos(7, 2, 4));
        z.setInvulnerable(false);
        int arcana = p.grimoire().arcana();
        h.startSequence()
                .thenExecute(() -> mage.setTarget(z))
                .thenWaitUntil(() -> {
                    if (mage.getTarget() == null) mage.setTarget(z);
                    h.assertTrue(z.getHealth() < z.getMaxHealth(), "o zumbi não levou dano de magia · lugar alto=" + mage.combat.highSpot
                            + " alvo=" + mage.getTarget() + " d=" + mage.distanceTo(z) + " vê=" + mage.hasLineOfSight(z) + " mana="
                            + mage.mageState().mana + " nav=" + mage.getNavigation().isInProgress() + " pos=" + h.relativePos(mage.blockPosition())
                            + " zpos=" + h.relativePos(z.blockPosition()) + " movesOwn=" + dev.aetherfall.lwe.combat.CombatBrain.movesOnItsOwn(mage));
                })
                .thenExecute(() -> {
                    h.assertTrue(mage.distanceTo(z) > 3, "o mago foi bater de perto");
                    h.assertTrue(p.grimoire().arcana() > arcana, "o mago não ganhou experiência lutando");
                })
                .thenWaitUntil(() -> h.assertTrue(!mage.getMainHandItem().isEmpty(), "o mago está sem cajado"))
                .thenExecute(sc::cleanup)
                .thenSucceed();
    }

    /**
     * Mana (9.1): o mago que gastou toda a mana não lança mais, larga o alvo e recua; descansando, a mana volta e ele
     * pode lutar de novo. Cada magia custa o que o Iron's cobra (poção sem ele: 20).
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "guards_amagerunsoutofmana")
    public static void aMageRunsOutOfMana(GameTestHelper h) {
        Scene sc = Scene.of(h);
        CivilianBody mage = sc.body("mage", new BlockPos(1, 2, 4));
        Persona p = sc.people().get(0);
        if (!sim().magic().catalog().isEmpty()) sim().magic().study(p, new java.util.SplittableRandom(7)); // com o Iron's: sabe uma magia
        var circle = sim().magic().circle(p);
        var pool = mage.mageState().mana;
        h.assertTrue(pool.mana(circle) == dev.aetherfall.lwe.sim.magic.ManaPool.max(circle), "mago não começa descansado");
        pool.pay(circle, pool.mana(circle) - 1); // sobra 1 de mana: nada cabe
        Zombie z = sc.zombie(new BlockPos(7, 2, 4));
        int arcana = p.grimoire().arcana(); // cada magia lançada em luta dá experiência: sem magia, não muda
        h.startSequence()
                .thenExecute(() -> mage.setTarget(z))
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(pool.exhausted(), "o mago sem mana não ficou esgotado");
                    h.assertTrue(p.grimoire().arcana() == arcana && !mage.isCastingSpell(), "o mago lançou magia sem mana");
                    h.assertTrue(mage.getTarget() == null, "o mago esgotado não largou a luta");
                    z.discard();
                    // Descanso rápido (o teste não espera um minuto inteiro): a mana volta e ele sai do cansaço.
                    for (int i = 0; i < 60; i++) pool.tick(circle, dev.aetherfall.lwe.sim.magic.ManaPool.Rest.AWAKE, 1f);
                    h.assertTrue(!pool.exhausted() && pool.fraction(circle) > 0.5f, "a mana não voltou com descanso");
                })
                .thenExecute(sc::cleanup)
                .thenSucceed();
    }

    /**
     * Armas dos mods: o Goblin pega arma pequena, o Ogro grande, o recruta média, e o dano acompanha o material. Sem
     * mods de armas instalados, todos ficam com as do Minecraft.
     */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "guards_weaponsfrommodsfitthebody")
    public static void weaponsFromModsFitTheBody(GameTestHelper h) {
        var pool = WeaponPool.pool();
        java.util.Map<WeaponPool.Size, Long> bySize = new java.util.EnumMap<>(WeaponPool.Size.class);
        for (var w : pool) bySize.merge(w.size(), 1L, Long::sum);
        LivingWorld.LOG.info("Living World (teste): armas de mods por tamanho {}", bySize);
        for (var size : WeaponPool.Size.values())
            for (var m : dev.aetherfall.lwe.sim.guard.GearTier.Material.values()) {
                java.util.Set<String> picks = new java.util.TreeSet<>();
                for (int i = 0; i < 30; i++) {
                    var it = WeaponPool.pick(new UUID(i * 7919L, i * 104729L), size, m, Items.WOODEN_SWORD);
                    picks.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).toString());
                }
                if (!pool.isEmpty()) LivingWorld.LOG.info("Living World (teste): {} {} -> {}", size, m, picks);
                for (String id : picks) {
                    if (id.equals("minecraft:wooden_sword")) continue;
                    var w = pool.stream().filter(x -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(x.item()).toString().equals(id)).findFirst().orElseThrow();
                    h.assertTrue(w.size() == size, "arma do tamanho errado: " + id);
                }
            }
        if (pool.isEmpty()) h.assertTrue(WeaponPool.pick(UUID.randomUUID(), WeaponPool.Size.LARGE,
                dev.aetherfall.lwe.sim.guard.GearTier.Material.IRON, Items.IRON_AXE) == Items.IRON_AXE, "sem mods, devia ficar a do Minecraft");
        h.succeed();
    }
}
