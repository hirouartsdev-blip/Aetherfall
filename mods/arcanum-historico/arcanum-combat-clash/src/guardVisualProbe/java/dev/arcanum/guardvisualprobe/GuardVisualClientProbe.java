package dev.arcanum.guardvisualprobe;

import com.mojang.logging.LogUtils;
import dev.arcanum.irons.armedguard.ArmedGuardModule;
import dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat;
import dev.arcanum.irons.client.armedguard.ArmedGuardClient;
import dev.arcanum.irons.client.armedguard.ArmedGuardSpecialAttackCompat;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/** Read-only client diagnostics in the temporary test add-on, never shipped in Arcano's production JAR. */
@EventBusSubscriber(modid = GuardVisualProbe.MOD_ID, value = Dist.CLIENT)
public final class GuardVisualClientProbe {
    private static final String TEST_WORLD = "Arcanum-Guarda-Teste-0.4.14";
    private static final String EXPECTED_SPECIAL = "rpg_series:swift_strikes";
    private static UUID owner;
    private static int ticks;
    private static long renderPostCalls;
    private static final Map<String, Integer> LAST_SAMPLE = new HashMap<>();

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        if (minecraft.level == null || minecraft.player == null || server == null || server.isDedicatedServer()
                || !TEST_WORLD.equals(server.getWorldData().getLevelName())) {
            ticks = 0;
            owner = null;
            renderPostCalls = 0;
            LAST_SAMPLE.clear();
            return;
        }
        if (!minecraft.player.getUUID().equals(owner)) {
            owner = minecraft.player.getUUID();
            ticks = 0;
        }
        ticks++;
        if (ticks != 1 && ticks % 200 != 0) return;
        try {
            var player = minecraft.player;
            var request = ArmedGuardSpecialAttackCompat.find(player);
            String special = request == null ? "<null>" : request.id().toString();
            boolean busy = ArmedGuardSpellEngineCompat.isBusy(player);
            var motion = ArmedGuardClient.motion(player, 1);
            boolean twoHands = ArmedGuardModule.usesTwoHands(player.getMainHandItem());
            boolean specialApiLinked = staticFieldPresent(ArmedGuardSpecialAttackCompat.class, "API");
            boolean commonApiLinked = staticFieldPresent(ArmedGuardSpellEngineCompat.class, "COMMON");
            boolean clientApiLinked = clientApiPresent();
            LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CLIENT tick={} worldGate=true weapon={} diamondSword={} special={} expectedSpecial={} specialMatches={} specialApiLinked={} spellEngineCommonLinked={} spellEngineClientLinked={} spellEngineBusy={} motionPresent={} blend={} side={} recoil={} twoHanded={}",
                ticks, BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()), player.getMainHandItem().is(Items.DIAMOND_SWORD),
                special, EXPECTED_SPECIAL, EXPECTED_SPECIAL.equals(special), specialApiLinked, commonApiLinked, clientApiLinked, busy,
                motion != null, motion == null ? null : motion.blend(), motion == null ? null : motion.side(),
                motion == null ? null : motion.recoil(), twoHands);
            LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CALLS tick={} livingPost={} firstPersonPass={}",
                ticks, renderPostCalls,
                dev.arcanum.irons.client.armedguard.ArmedGuardPose.firstPersonPass());
        } catch (Throwable failure) {
            LogUtils.getLogger().error("ARCANUM_GUARD_VISUAL_CLIENT read-only sample failed at tick={}", ticks, failure);
        }
    }

    @SubscribeEvent
    public static void rendered(RenderLivingEvent.Post<?, ?> event) {
        if (!(event.getEntity() instanceof Player player) || !accept(player)) return;
        renderPostCalls++;
        if (!(event.getRenderer().getModel() instanceof HumanoidModel<?> model)) return;
        sample("living-post", model, player);
    }

    private static void sample(String stage, HumanoidModel<?> model, Player player) {
        if (ArmedGuardClient.motion(player, 1) == null || !sampleNow(stage)) return;
        try {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("stage", stage);
            result.put("tick", ticks);
            result.put("modelClass", model.getClass().getName());
            result.put("modelIdentity", Integer.toHexString(System.identityHashCode(model)));
            result.put("mainArm", player.getMainArm().name());
            result.put("camera", Minecraft.getInstance().options.getCameraType().name());
            result.put("firstPersonPass", dev.arcanum.irons.client.armedguard.ArmedGuardPose.firstPersonPass());
            result.put("rightArm", part(model.rightArm));
            result.put("leftArm", part(model.leftArm));
            if (model instanceof PlayerModel<?> pm) {
                result.put("rightSleeve", part(pm.rightSleeve));
                result.put("leftSleeve", part(pm.leftSleeve));
            }
            result.put("emfState", emfState());
            result.put("emfModel", emfModel(model));
            LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_MODEL {}", result);
        } catch (RuntimeException | LinkageError failure) {
            LogUtils.getLogger().warn("ARCANUM_GUARD_VISUAL_MODEL observation failed at {}", stage, failure);
        }
    }

    private static Map<String, Object> part(ModelPart part) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("class", part.getClass().getName());
        value.put("identity", Integer.toHexString(System.identityHashCode(part)));
        value.put("rot", part.xRot + "," + part.yRot + "," + part.zRot);
        value.put("pivot", part.x + "," + part.y + "," + part.z);
        value.put("scale", part.xScale + "," + part.yScale + "," + part.zScale);
        value.put("visible", part.visible);
        value.put("skipDraw", part.skipDraw);
        Object children = fieldValue(part, "children");
        if (children instanceof Map<?, ?> map) {
            value.put("children", map.keySet().toString());
            Map<String, Object> childPoses = new LinkedHashMap<>();
            int count = 0;
            for (var entry : map.entrySet()) {
                if (count++ >= 12) break;
                if (entry.getValue() instanceof ModelPart child)
                    childPoses.put(String.valueOf(entry.getKey()), child.getClass().getSimpleName() + " rot="
                        + child.xRot + "," + child.yRot + "," + child.zRot + " pivot=" + child.x + "," + child.y + "," + child.z);
            }
            value.put("childPoses", childPoses);
        }
        return value;
    }

    private static Object fieldValue(Object object, String name) {
        for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                return field.trySetAccessible() ? field.get(object) : "<inaccessible>";
            } catch (NoSuchFieldException ignored) { }
            catch (ReflectiveOperationException | RuntimeException ignored) { return "<unavailable>"; }
        }
        return "<absent>";
    }

    private static Object emfModel(HumanoidModel<?> model) {
        try {
            Class<?> api = Class.forName("traben.entity_model_features.models.IEMFModel");
            if (!api.isInstance(model)) return "<vanilla>";
            Object root = api.getMethod("emf$getEMFRootModel").invoke(model);
            return root == null ? "<null>" : root.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(root));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) { return "<unavailable:" + failure.getClass().getSimpleName() + ">"; }
    }

    private static Object emfState() {
        try {
            Class<?> stateApi = Class.forName("traben.entity_model_features.models.animation.state.EMFState");
            Object state = stateApi.getMethod("state").invoke(null);
            if (state == null) return "<null>";
            Class<?> api = Class.forName("traben.entity_model_features.models.animation.state.EMFEntityRenderState");
            return "class=" + state.getClass().getName() + " uuid=" + api.getMethod("uuid").invoke(state)
                + " firstPersonHand=" + api.getMethod("isFirstPersonHand").invoke(state)
                + " manual=" + api.getMethod("isManualPlayerState").invoke(state);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) { return "<unavailable:" + failure.getClass().getSimpleName() + ">"; }
    }

    private static boolean accept(Player player) {
        return allowed() && player != null && player.getUUID().equals(Minecraft.getInstance().player.getUUID());
    }

    private static boolean allowed() {
        Minecraft minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        return minecraft.level != null && minecraft.player != null && server != null && !server.isDedicatedServer()
            && TEST_WORLD.equals(server.getWorldData().getLevelName());
    }

    private static boolean sampleNow(String stage) {
        if (ticks != 1 && ticks % 200 != 0) return false;
        if (Integer.valueOf(ticks).equals(LAST_SAMPLE.get(stage))) return false;
        LAST_SAMPLE.put(stage, ticks);
        return true;
    }

    /** Read-only linkage detail distinguishes an actual idle result from a reflection adapter returning null. */
    private static boolean staticFieldPresent(Class<?> ownerClass, String fieldName) {
        try {
            Field field = ownerClass.getDeclaredField(fieldName);
            return field.trySetAccessible() && field.get(null) != null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return false; }
    }

    private static boolean clientApiPresent() {
        try {
            Class<?> access = Class.forName("dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat$ClientAccess", false,
                ArmedGuardSpellEngineCompat.class.getClassLoader());
            return staticFieldPresent(access, "API");
        } catch (ClassNotFoundException | LinkageError | RuntimeException ignored) { return false; }
    }

    private GuardVisualClientProbe() {}
}
