package dev.aetherfall.expeditions.smoke;

import dev.aetherfall.expeditions.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Small real-server regression: preparation debris must not become a portal reward. */
public final class DebrisChecks {
    private static final Map<MinecraftServer, Run> RUNS = new WeakHashMap<>();
    private static final UUID OFFLINE_OWNER = UUID.fromString("223987ac-bce5-4726-a38a-aaf100000091");

    private static final class Run {
        int began, phase;
        ExpeditionData.Instance instance;
        UUID legacy;
        final Map<UUID, ItemStack> owned = new LinkedHashMap<>();
        final Map<UUID, ItemStack> opened = new LinkedHashMap<>();
    }

    public static boolean tick(ExpeditionSmoke test, MinecraftServer server) {
        var run = RUNS.get(server);
        var level = server.getLevel(ExpeditionService.VOID);
        var service = ExpeditionService.get(server);
        if (run == null) {
            test.check(level != null, "Debris regression has a real expedition dimension");
            run = new Run();
            RUNS.put(server, run);
            run.began = server.getTickCount();
            ExpeditionConfig.AUTOMATIC.set(false);
            ExpeditionConfig.BLOCKS_PER_TICK.set(65536);
            var data = ExpeditionData.get(server);
            // This helper runs only in the harness's dedicated test world.
            for (var old : data.instances.values()) old.state = ExpeditionData.State.CLOSED;
            var origin = new BlockPos(0, -60, 0);
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++)
                server.overworld().setBlockAndUpdate(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState());
            var instance = micro(data, origin);
            level.getChunk(instance.entry.getX() >> 4, instance.entry.getZ() >> 4);
            var legacy = item(level, instance.entry, Items.POTATO, 7);
            test.check(level.addFreshEntity(legacy), "Legacy preparation food can exist before its instance record is restored");
            run.legacy = legacy.getUUID();
            instance.state = ExpeditionData.State.POSTPROCESS;
            data.instances.put(instance.id, instance);
            data.setDirty();
            run.instance = instance;
            for (var type : List.of(Items.POTATO, Items.CARROT, Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS)) {
                var debris = item(level, instance.entry, type, 2);
                test.check(!level.addFreshEntity(debris), "Preparation rejects ownerless generated " + type);
                test.check(level.getEntity(debris.getUUID()) == null, "Rejected preparation drop is never admitted to the level");
            }
            var target = item(level, instance.entry, Items.CARROT, 3);
            target.setTarget(OFFLINE_OWNER);
            test.check(level.addFreshEntity(target), "Preparation preserves food reserved for an offline player");
            run.owned.put(target.getUUID(), target.getItem().copy());
            var thrown = item(level, instance.entry, Items.WHEAT_SEEDS, 4);
            var saved = new CompoundTag();
            thrown.saveWithoutId(saved);
            saved.putUUID("Thrower", OFFLINE_OWNER);
            thrown.load(saved);
            test.check(level.addFreshEntity(thrown), "Preparation preserves food with a saved offline thrower UUID");
            run.owned.put(thrown.getUUID(), thrown.getItem().copy());
            service.close(instance, "Teste de limpeza preabertura");
            return false;
        }
        if (server.getTickCount() - run.began > 400)
            throw new AssertionError("Preparation debris regression exceeded 400 ticks; state=" + run.instance.state);
        if (run.instance.state != ExpeditionData.State.CLOSED) return false;
        if (run.phase == 0) {
            test.check(server.overworld().getEntity(run.legacy) == null && level.getEntity(run.legacy) == null,
                "Legacy ownerless preparation food is discarded instead of exported to the outside portal");
            migrated(test, server, run.owned, "Owned preparation item");
            var data = ExpeditionData.get(server);
            var instance = micro(data, new BlockPos(0, -60, 0));
            instance.state = ExpeditionData.State.OPEN;
            instance.opened = System.currentTimeMillis();
            instance.expires = instance.opened + 3600000;
            data.instances.put(instance.id, instance);
            data.setDirty();
            level.getChunk(instance.entry.getX() >> 4, instance.entry.getZ() >> 4);
            for (var type : List.of(Items.POTATO, Items.CARROT, Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS)) {
                var loose = item(level, instance.entry, type, 5);
                test.check(level.addFreshEntity(loose), "Opened dungeon accepts ordinary " + type);
                run.opened.put(loose.getUUID(), loose.getItem().copy());
            }
            run.instance = instance;
            run.phase = 1;
            // Closing in the same tick avoids creating portals or invoking native generation.
            service.close(instance, "Teste de recuperacao apos abertura");
            return false;
        }
        migrated(test, server, run.opened, "Opened-expedition food");
        test.check(true, "Preparation debris cleanup preserves offline ownership and normal post-opening recovery");
        selectorRegression(test, server);
        PortalCollisionChecks.run(test,server);
        RUNS.remove(server);
        return true;
    }

    private static void selectorRegression(ExpeditionSmoke test, MinecraftServer server) {
        var data = ExpeditionData.get(server);
        var service = ExpeditionService.get(server);
        var origin = new BlockPos(0, -60, 0);
        test.check(data.instances.values().stream().noneMatch(ExpeditionData.Instance::active),
            "Portal selector regression starts with no active expeditions");
        var old = service.createManual("dungeoncrawl:dungeon", 1, origin, null);
        var profile = new com.mojang.authlib.GameProfile(
            UUID.fromString("223987ac-bce5-4726-a38a-aaf100000092"), "ExpeditionSelectorProbe");
        var probe = new net.minecraft.server.level.ServerPlayer(server, server.overworld(), profile,
            net.minecraft.server.level.ClientInformation.createDefault());
        probe.connection = new TestConnection(probe);
        probe.setPos(origin.getX() + .5, origin.getY(), origin.getZ() + .5);
        // The probe exercises the command service without joining the level or player list.
        var selected = service.testPortal(probe, 1);
        test.check(selected == old && old.state == ExpeditionData.State.CLOSING && old.retryRequested
            && old.retryStructure.equals("dungeons_arise:bandit_towers"),
            "Test command replaces an unopened Dungeon Crawl preparation with the validated tower layout");
        try {
            var save = ExpeditionData.Instance.class.getDeclaredMethod("save");
            var load = ExpeditionData.Instance.class.getDeclaredMethod("load", CompoundTag.class);
            save.setAccessible(true);
            load.setAccessible(true);
            var restored = (ExpeditionData.Instance) load.invoke(null, (CompoundTag) save.invoke(old));
            test.check(restored.retryRequested && restored.state == ExpeditionData.State.CLOSING
                && restored.retryStructure.equals("dungeons_arise:bandit_towers"),
                "Queued tower replacement survives an instance NBT round trip");
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not verify queued portal replacement persistence", error);
        }
        service.tick();
        var active = data.instances.values().stream().filter(ExpeditionData.Instance::active).toList();
        test.check(old.state == ExpeditionData.State.CLOSED && active.size() == 1,
            "Closing the untouched old plan creates exactly one replacement expedition");
        var replacement = active.getFirst();
        test.check(replacement.structure.equals("dungeons_arise:bandit_towers") && replacement.manualPortal
            && replacement.state == ExpeditionData.State.PREPARING && replacement.opened == 0
            && replacement.origin.equals(origin) && replacement.bounds == null,
            "Tower replacement keeps the requested origin and remains pending until a real dungeon is ready");
        test.check(service.testPortal(probe, 1) == replacement
            && data.instances.values().stream().filter(ExpeditionData.Instance::active).count() == 1,
            "Repeating the test command reuses its pending tower expedition without duplication");
        service.close(replacement, "Fim do teste de selecao de portal");
        service.tick();
        test.check(replacement.state == ExpeditionData.State.CLOSED
            && data.instances.values().stream().noneMatch(ExpeditionData.Instance::active),
            "Portal selector fixture closes before any native dungeon generation starts");
    }

    private static ExpeditionData.Instance micro(ExpeditionData data, BlockPos origin) {
        var instance = new ExpeditionData.Instance();
        instance.structure = "dungeoncrawl:dungeon";
        instance.difficulty = 1;
        instance.index = data.nextIndex++;
        instance.origin = origin;
        instance.entry = new BlockPos(instance.centerX(), 61, instance.centerZ());
        instance.end = instance.entry;
        instance.bounds = new BoundingBox(instance.centerX() - 1, 59, instance.centerZ() - 1,
            instance.centerX() + 1, 64, instance.centerZ() + 1);
        return instance;
    }

    private static ItemEntity item(ServerLevel level, BlockPos pos, Item type, int count) {
        var item = new ItemEntity(level, pos.getX() + .5, pos.getY(), pos.getZ() + .5, new ItemStack(type, count));
        item.setNoGravity(true);
        item.setNeverPickUp();
        item.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        return item;
    }

    private static void migrated(ExpeditionSmoke test, MinecraftServer server, Map<UUID, ItemStack> expected, String label) {
        for (var entry : expected.entrySet()) {
            var entity = server.overworld().getEntity(entry.getKey());
            var wanted = entry.getValue();
            test.check(entity instanceof ItemEntity item && ItemStack.isSameItemSameComponents(item.getItem(), wanted)
                && item.getItem().getCount() == wanted.getCount(), label + " returns intact without an online owner");
            test.check(server.getLevel(ExpeditionService.VOID).getEntity(entry.getKey()) == null,
                label + " has no remaining copy in the cleaned dungeon");
        }
    }
}
