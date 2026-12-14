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
 * Feras sem o Ice and Fire: nada muda (o teste com dragão de verdade está em {@link IafGameTests}).
 */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeastGameTests {
    private static final int FLOOR = 2;

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void beastsAreKnownOnlyWithIceAndFire(GameTestHelper h) {
        h.assertTrue(BeastWorld.get().isPresent(), "módulo das feras não iniciou");
        var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(1, FLOOR, 1));
        h.assertTrue(Beasts.family(zombie).isEmpty() && !Beasts.active(zombie), "zumbi não é fera");
        h.assertTrue(Beasts.lairFamily(ResourceLocation.fromNamespaceAndPath("iceandfire", "fire_dragon_cave")).orElse("").equals("dragon"),
                "ninho de dragão");
        h.assertTrue(Beasts.lairFamily(ResourceLocation.fromNamespaceAndPath("minecraft", "village_plains")).isEmpty(), "vila não é covil");
        zombie.discard();
        h.succeed();
    }

}
