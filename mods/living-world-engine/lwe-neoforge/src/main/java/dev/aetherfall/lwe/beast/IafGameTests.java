package dev.aetherfall.lwe.beast;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.compat.IceAndFireCompat;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Dragão de verdade do Ice and Fire perto de uma vila. Roda só com o Ice and Fire instalado:
 * {@code ./gradlew :lwe-neoforge:runGameTestServerIaf -PlweModsDir=<pasta com os jars do pack>}.
 * Fica num espaço de nomes próprio ({@code livingworld_iaf}) porque os testes com jogador falso dos outros módulos
 * derrubam o servidor com o Ice and Fire (ele tenta mandar dados ao cliente do jogador falso).
 */
@GameTestHolder("livingworld_iaf")
@PrefixGameTestTemplate(false)
public final class IafGameTests {
    private static final int FLOOR = 2;

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void dragonRingsTheBellAndBurnsMarkTheHouse(GameTestHelper h) {
        if (!IceAndFireCompat.loaded()) { h.succeed(); return; }
        var sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
        var world = BeastWorld.get().orElseThrow();
        Vec3 home = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, FLOOR, 1)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila do dragão", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), home), 16, List.of(), Optional.empty());
        BlockPos corner = h.absolutePos(new BlockPos(3, FLOOR - 1, 3));
        Building house = new Building(UUID.randomUUID(), Key.lwe("test_house"), corner.getX(), corner.getY(), corner.getZ(), 0, 4, 4,
                10, 10, Map.of(), Map.of(), Building.Stage.DONE, 0, 10, "");
        s.buildings().add(house);
        sim.communities().addSettlement(s);
        Persona p = sim.createPersona("Aldeão", Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), home),
                h.getLevel().getGameTime()).orElseThrow();
        sim.moveIn(s, p);
        CivilianBody villager = (CivilianBody) bodies.embody(h.getLevel(), p).orElseThrow();

        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("iceandfire", "fire_dragon"));
        Entity e = type.create(h.getLevel());
        h.assertTrue(e instanceof LivingEntity, "não criou o dragão: " + e);
        LivingEntity dragon = (LivingEntity) e;
        dragon.moveTo(home.x + 20, home.y + 2, home.z);
        if (dragon instanceof Mob m) m.setNoAi(true);
        h.getLevel().addFreshEntity(dragon);
        try {
            h.assertTrue(Beasts.isDragon(dragon) && Beasts.active(dragon), "dragão solto e acordado não foi reconhecido");
            h.assertTrue(!villager.isThreat(dragon), "dragão calmo passando não é inimigo (os guardas não o provocam)");
            ((Mob) dragon).setTarget(villager);
            h.assertTrue(villager.isThreat(dragon), "dragão atacando não é tratado como inimigo");
            ((Mob) dragon).setTarget(null);
            h.assertTrue(Beasts.power(dragon) > 0, "força do dragão");
            long now = h.getLevel().getGameTime();
            world.look(h.getLevel(), s, now);
            h.assertTrue(world.encounterOf(s).filter("dragon"::equals).isPresent(), "a vila não viu o dragão");
            h.assertTrue(dev.aetherfall.lwe.build.Lookout.alerted(s, now).isPresent(), "a vila não entrou em alerta");
            // O sopro do dragão numa parede da casa (pelo evento do próprio Ice and Fire) marca a casa para conserto.
            Class<?> events = Class.forName("com.iafenvoy.iceandfire.event.IafEvents");
            Object ev = events.getField("ON_DRAGON_DAMAGE_BLOCK").get(null);
            Object invoker = ev.getClass().getMethod("invoker").invoke(ev);
            var m = invoker.getClass().getMethod("onDamageBlock", Class.forName("com.iafenvoy.iceandfire.entity.DragonBaseEntity"),
                    double.class, double.class, double.class);
            m.setAccessible(true);
            Object cancelled = m.invoke(invoker, dragon, corner.getX() + 1.0, corner.getY() + 1.0, corner.getZ() + 1.0);
            h.assertTrue(Boolean.FALSE.equals(cancelled), "o Living World não pode cancelar o fogo do dragão");
            h.assertTrue(world.threats().book().scars().stream().anyMatch(x -> x.building().equals(house.id())),
                    "o fogo do dragão não marcou a casa");
            // Dragão domado não assusta ninguém.
            if (dragon instanceof TamableAnimal t) {
                t.setTame(true, false);
                h.assertTrue(!villager.isThreat(dragon), "dragão domado assusta");
            }
            // A fera foi embora: o ataque entra no registro.
            dragon.discard();
            world.look(h.getLevel(), s, now + BeastWorld.QUIET_TICKS + 1);
            h.assertTrue(world.encounterOf(s).isEmpty(), "o ataque não terminou");
            var last = world.threats().book().lastRaidOn(s.id());
            h.assertTrue(last.isPresent() && last.get().physical() && last.get().burned() == 1,
                    "ataque físico não registrado certo: " + last);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("API do Ice and Fire mudou: " + ex);
        } finally {
            dragon.discard();
            villager.discard();
            sim.killPersona(p, 0);
            sim.personas().remove(p.id());
            world.threats().book().forgetSettlement(s.id());
            sim.communities().removeSettlement(s.id());
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aFactionDragonPatrolsHomeAndFightsTheVillagesEnemy(GameTestHelper h) {
        var sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
        var world = BeastWorld.get().orElseThrow();
        Vec3 home = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, FLOOR, 1)));
        Settlement s = new Settlement(UUID.randomUUID(), "Capital do dragão", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), home), 16, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        Persona p = sim.createPersona("Guarda", Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), home),
                h.getLevel().getGameTime()).orElseThrow();
        sim.moveIn(s, p);
        bodies.pin(p.id());
        CivilianBody villager = (CivilianBody) bodies.embody(h.getLevel(), p).orElseThrow();
        long now = h.getLevel().getGameTime();
        // Chocou há 8 dias: estágio 2.
        var d = world.threats().giveDragon(s, "fire", "red", now, now - dev.aetherfall.lwe.sim.time.SimTime.daysToTicks(8));
        net.minecraft.world.entity.Mob dragon = null;
        var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(6, FLOOR, 6));
        try {
            FactionDragons.tick(h.getLevel(), s, d, now);
            h.assertTrue(d.entity.isPresent(), "o dragão da vila não apareceu");
            dragon = (net.minecraft.world.entity.Mob) h.getLevel().getEntity(d.entity.get());
            h.assertTrue(dragon instanceof TamableAnimal t && t.isTame(), "o dragão da vila não é domado");
            h.assertTrue(!villager.isThreat(dragon) && !Beasts.active(dragon), "o próprio dragão assusta a vila");
            h.assertTrue(Integer.valueOf(1).equals(dragon.getClass().getField("hiroTamedMode").get(dragon)), "não está em patrulha");
            h.assertTrue(DimensionKeys.blockPos(s.center()).equals(dragon.getClass().getField("hiroHomePatrolCenter").get(dragon)),
                    "a patrulha não é na vila");
            h.assertTrue(Beasts.power(dragon) >= 0.6f, "o dragão não cresceu para o estágio 2: " + Beasts.power(dragon));
            dragon.setNoAi(true);
            // O sino toca: o dragão vai para cima do inimigo.
            long t = (now / 20 + 1) * 20;
            dev.aetherfall.lwe.build.Lookout.raise(s, zombie.position(), t);
            FactionDragons.tick(h.getLevel(), s, d, t);
            h.assertTrue(dragon.getTarget() == zombie, "o dragão não atacou o inimigo da vila: " + dragon.getTarget());
            // Morreu: a facção perde o dragão.
            dragon.hurt(h.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
            if (dragon.isAlive() && !Boolean.TRUE.equals(dragon.getClass().getMethod("isModelDead").invoke(dragon))) dragon.kill();
            FactionDragons.tick(h.getLevel(), s, d, t + 1);
            h.assertTrue(d.dead, "a morte do dragão da vila não foi registrada (vivo " + dragon.isAlive() + ", vida " + dragon.getHealth()
                    + ", removido " + dragon.getRemovalReason() + ", corpo " + dragon.getClass().getMethod("isModelDead").invoke(dragon) + ")");
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("API do Ice and Fire mudou: " + ex);
        } finally {
            if (dragon != null) dragon.discard();
            zombie.discard();
            bodies.unpin(p.id());
            villager.discard();
            sim.killPersona(p, 0);
            sim.personas().remove(p.id());
            world.threats().book().forgetSettlement(s.id());
            sim.communities().removeSettlement(s.id());
        }
        h.succeed();
    }
}
