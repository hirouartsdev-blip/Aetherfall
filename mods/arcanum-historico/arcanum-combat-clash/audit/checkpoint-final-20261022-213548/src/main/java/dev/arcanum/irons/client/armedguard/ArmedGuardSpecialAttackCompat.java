package dev.arcanum.irons.client.armedguard;

import dev.arcanum.irons.armedguard.ArmedGuardModule;
import dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat;
import dev.arcanum.irons.armedguard.ArmedGuardWeapons;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Routes a deliberate held attack to the weapon's existing Spell Engine melee skill. */
public final class ArmedGuardSpecialAttackCompat {
    public record Request(ResourceLocation id, Object option, UUID owner, ResourceLocation dimension, ItemStack weapon) {}
    private static final Api API = findApi();

    /** Availability is independent of cooldown; an unavailable special never turns into an accidental basic attack. */
    public static Request find(Player player) {
        if (API == null || player == null || !player.level().isClientSide() || !API.clientType.isInstance(player)
                || !ArmedGuardModule.isEligibleWeapon(player.getMainHandItem())) return null;
        try {
            ItemStack weapon = player.getMainHandItem();
            Object nativeContainer = API.containerFromStack.invoke(null, weapon);
            if (nativeContainer == null) return null;
            Object controller = API.controller.invoke(player);
            if (!(API.options.invoke(controller) instanceof List<?> options)) return null;
            for (Object option : options) {
                if (!API.meleeCastModes.contains(API.mode.invoke(option))) continue;
                Object idValue = API.id.invoke(option);
                if (!(idValue instanceof ResourceLocation id)
                        || !Boolean.TRUE.equals(API.contains.invoke(null, nativeContainer, id))) continue;
                // Both container ownership and the selected source must identify the actual main-hand weapon.
                Object source = API.firstSource.invoke(null, id, player);
                if (source == null || !"main_hand".equals(API.sourceName.invoke(source))
                        || !(API.sourceStack.invoke(source) instanceof ItemStack sourceStack)
                        || !ItemStack.isSameItemSameComponents(weapon, sourceStack)) continue;
                if (!(API.spell.invoke(option) instanceof Holder<?> holder)) continue;
                Object delivery = API.delivery.get(holder.value());
                if (delivery == null || !"MELEE".equals(enumName(API.deliveryType.get(delivery)))) continue;
                return new Request(id, option, player.getUUID(), player.level().dimension().location(), weapon.copy());
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { }
        return null;
    }

    /** Call once when the hold threshold is crossed; native cost, cooldown and server checks remain authoritative. */
    public static boolean trigger(Player player, Request request) {
        if (!matches(player, request) || ArmedGuardSpellEngineCompat.isBusy(player)) return false;
        Request current = find(player);
        if (current == null || !request.id.equals(current.id)) return false;
        try {
            Object controller = API.controller.invoke(player);
            Object reaction = API.keyHeld.invoke(controller, current.option, true, false);
            Object attempt = reaction == null ? null : API.attempt.invoke(reaction);
            return attempt != null && Boolean.TRUE.equals(API.success.invoke(attempt));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return false; }
    }

    public static void release(Player player, Request request) {
        if (!matches(player, request)) return;
        try { API.keyUp.invoke(API.controller.invoke(player), request.option); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { }
    }

    /** Keeps native hold behavior alive without starting another cast when the first one finishes. */
    public static void sustain(Player player, Request request) {
        if (!matches(player, request)) return;
        try {
            // Native INSTANT ignores allowStart and always starts: calling it repeatedly would retry every tick.
            if (API.mode.invoke(request.option) == API.instantMode) return;
            API.keyHeld.invoke(API.controller.invoke(player), request.option, false, false);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { }
    }

    public static boolean sameOption(Object option, Request request) {
        if (API == null || option == null || request == null) return false;
        try { return request.id.equals(API.id.invoke(option)); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return false; }
    }

    private static boolean matches(Player player, Request request) {
        return API != null && player != null && request != null && player.isAlive() && player.level().isClientSide()
            && API.clientType.isInstance(player) && request.owner.equals(player.getUUID())
            && request.dimension.equals(player.level().dimension().location())
            && ArmedGuardWeapons.sameWeaponIgnoringWear(request.weapon, player.getMainHandItem());
    }
    private static String enumName(Object value) { return value instanceof Enum<?> entry ? entry.name() : ""; }
    private static Api findApi() {
        try {
            ClassLoader loader = ArmedGuardSpecialAttackCompat.class.getClassLoader();
            Class<?> client = Class.forName("net.spell_engine.internals.casting.SpellCaster$Client", false, loader);
            Class<?> controller = Class.forName("net.spell_engine.client.casting.ClientCastController", false, loader);
            Class<?> option = Class.forName("net.spell_engine.internals.casting.SpellCast$Option", false, loader);
            Class<?> mode = Class.forName("net.spell_engine.internals.casting.SpellCast$Mode", false, loader);
            if (!mode.isEnum()) return null;
            Object instant = mode.getField("INSTANT").get(null);
            Object casting = mode.getField("CASTING").get(null);
            Object channel = mode.getField("CHANNEL").get(null);
            Object charged = mode.getField("CHARGED").get(null);
            if (!(instant instanceof Enum<?>) || !(casting instanceof Enum<?>)
                    || !(channel instanceof Enum<?>) || !(charged instanceof Enum<?>)) return null;
            Class<?> helper = Class.forName("net.spell_engine.api.spell.container.SpellContainerHelper", false, loader);
            Class<?> container = Class.forName("net.spell_engine.api.spell.container.SpellContainer", false, loader);
            Class<?> sources = Class.forName("net.spell_engine.internals.container.SpellContainerSource", false, loader);
            Class<?> source = Class.forName("net.spell_engine.internals.container.SpellContainerSource$SourcedContainer", false, loader);
            Class<?> spell = Class.forName("net.spell_engine.api.spell.Spell", false, loader);
            Class<?> delivery = Class.forName("net.spell_engine.api.spell.Spell$Delivery", false, loader);
            Class<?> reaction = Class.forName("net.spell_engine.client.casting.ClientCastController$Reaction", false, loader);
            Class<?> attempt = Class.forName("net.spell_engine.internals.casting.SpellCast$Attempt", false, loader);
            return new Api(client, Set.of(instant, casting, channel, charged), instant,
                client.getMethod("getCastController"), controller.getMethod("displayOptions"),
                helper.getMethod("containerFromItemStack", ItemStack.class), helper.getMethod("contains", container, ResourceLocation.class),
                sources.getMethod("getFirstSourceOfSpell", ResourceLocation.class, Player.class), source.getMethod("name"), source.getMethod("itemStack"),
                option.getMethod("id"), option.getMethod("mode"), option.getMethod("spell"), spell.getField("deliver"), delivery.getField("type"),
                controller.getMethod("keyHeld", option, boolean.class, boolean.class), controller.getMethod("keyUp", option),
                reaction.getMethod("attempt"), attempt.getMethod("isSuccess"));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return null; }
    }
    private record Api(Class<?> clientType, Set<Object> meleeCastModes, Object instantMode,
                       Method controller, Method options, Method containerFromStack, Method contains,
                       Method firstSource, Method sourceName, Method sourceStack, Method id, Method mode, Method spell,
                       Field delivery, Field deliveryType, Method keyHeld, Method keyUp, Method attempt, Method success) {}
    private ArmedGuardSpecialAttackCompat() {}
}
