package dev.arcanum.irons.armedguard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import net.minecraft.world.entity.player.Player;

/** Read-only optional Spell Engine 1.10 casting/melee state. Contains no client class references. */
public final class ArmedGuardSpellEngineCompat {
    private static final CommonApi COMMON = commonApi();
    private static final ClassValue<StateFields> STATE_FIELDS = new ClassValue<>() {
        @Override protected StateFields computeValue(Class<?> type) {
            return new StateFields(field(type, "activeAttack_serverSide"), field(type, "scheduledAttacks"));
        }
    };

    public static boolean isBusy(Player player) {
        if (player == null || COMMON == null || !COMMON.playerType.isInstance(player)) return false;
        try {
            if (Boolean.TRUE.equals(COMMON.casting.invoke(player)) || COMMON.activeMelee.invoke(player) != null) return true;
            StateFields fields = STATE_FIELDS.get(player.getClass());
            // Spell Engine exposes no server getter for the live melee attack. This field is verified in 1.10.9.
            if (fields.serverAttack != null && fields.serverAttack.get(player) != null) return true;
            if (player.level().isClientSide()) {
                ClientApi api = ClientAccess.API;
                if (api != null && api.clientType.isInstance(player)) {
                    if (api.currentAttack.invoke(player) != null) return true;
                    Object controller = api.controller.invoke(player);
                    if (controller != null && api.predictedProcess.invoke(controller) != null) return true;
                }
                // Between scheduled strikes the current attack may be null; do not briefly re-enter guard there.
                if (fields.scheduledAttacks != null && fields.scheduledAttacks.get(player) instanceof Collection<?> pending
                        && !pending.isEmpty()) return true;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { }
        return false;
    }

    private static CommonApi commonApi() {
        try {
            ClassLoader loader = ArmedGuardSpellEngineCompat.class.getClassLoader();
            Class<?> entity = Class.forName("net.spell_engine.internals.casting.SpellCaster$Entity", false, loader);
            Class<?> player = Class.forName("net.spell_engine.internals.casting.SpellCaster$Player", false, loader);
            return new CommonApi(player, entity.getMethod("isCastingSpell"), player.getMethod("getActiveMeleeSkill"));
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private static ClientApi clientApi() {
        try {
            ClassLoader loader = ArmedGuardSpellEngineCompat.class.getClassLoader();
            Class<?> client = Class.forName("net.spell_engine.internals.casting.SpellCaster$Client", false, loader);
            Class<?> controller = Class.forName("net.spell_engine.client.casting.ClientCastController", false, loader);
            return new ClientApi(client, client.getMethod("getCurrentSkillAttack"), client.getMethod("getCastController"),
                controller.getMethod("predictedProcess"));
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private static Field field(Class<?> type, String name) {
        for (Class<?> candidate = type; candidate != null; candidate = candidate.getSuperclass()) {
            try {
                Field field = candidate.getDeclaredField(name);
                return field.trySetAccessible() ? field : null;
            } catch (NoSuchFieldException ignored) { }
            catch (RuntimeException ignored) { return null; }
        }
        return null;
    }
    private record CommonApi(Class<?> playerType, Method casting, Method activeMelee) {}
    private record ClientApi(Class<?> clientType, Method currentAttack, Method controller, Method predictedProcess) {}
    private record StateFields(Field serverAttack, Field scheduledAttacks) {}
    private static final class ClientAccess { static final ClientApi API = clientApi(); }
    private ArmedGuardSpellEngineCompat() {}
}
