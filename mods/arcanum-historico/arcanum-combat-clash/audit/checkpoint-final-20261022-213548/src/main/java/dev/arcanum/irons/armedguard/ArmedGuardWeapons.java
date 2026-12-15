package dev.arcanum.irons.armedguard;

import java.lang.reflect.Method;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;

/** Common/server classification uses the same resolved Better Combat preset as the attack animations. */
public final class ArmedGuardWeapons {
    public static final TagKey<Item> ALLOW = tag("armed_guard_weapons");
    public static final TagKey<Item> TWO_HANDED = tag("armed_guard_two_handed_weapons");
    public static final TagKey<Item> ONE_HANDED = tag("armed_guard_one_handed");
    public static final TagKey<Item> DENY = tag("armed_guard_denied_weapons");
    private static final Api BETTER_COMBAT = findApi();

    public static boolean isEligible(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getUseAnimation() == UseAnim.BLOCK) return false;
        return eligible(stack, attributes(stack));
    }
    public static boolean usesTwoHands(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getUseAnimation() == UseAnim.BLOCK) return false;
        Attributes attributes = attributes(stack);
        return ArmedGuardWeaponRules.twoHanded(attributes.category, eligible(stack, attributes), attributes.twoHanded,
            stack.is(TWO_HANDED), stack.is(ONE_HANDED));
    }
    /** Native special attacks may spend durability while the same held gesture is still running. */
    public static boolean sameWeaponIgnoringWear(ItemStack expected, ItemStack current) {
        if (!ItemStack.isSameItem(expected, current)) return false;
        ItemStack first = expected.copy(), second = current.copy();
        if (first.isDamageableItem()) first.setDamageValue(0);
        if (second.isDamageableItem()) second.setDamageValue(0);
        return ItemStack.isSameItemSameComponents(first, second);
    }
    private static boolean eligible(ItemStack stack, Attributes attributes) {
        return ArmedGuardWeaponRules.eligible(attributes.category, stack.is(ALLOW), stack.is(DENY));
    }
    private static Attributes attributes(ItemStack stack) {
        if (BETTER_COMBAT == null) return Attributes.NONE;
        try {
            Object resolved = BETTER_COMBAT.attributes.invoke(null, stack);
            if (resolved == null) return Attributes.NONE;
            Object category = BETTER_COMBAT.category.invoke(resolved);
            return new Attributes(category instanceof String text ? text : null,
                Boolean.TRUE.equals(BETTER_COMBAT.twoHanded.invoke(resolved)));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return Attributes.NONE; }
    }
    private static Api findApi() {
        try {
            ClassLoader loader = ArmedGuardWeapons.class.getClassLoader();
            Class<?> registry = Class.forName("net.bettercombat.logic.WeaponRegistry", false, loader);
            Class<?> attributes = Class.forName("net.bettercombat.api.WeaponAttributes", false, loader);
            return new Api(registry.getMethod("getAttributes", ItemStack.class), attributes.getMethod("category"),
                attributes.getMethod("isTwoHanded"));
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private static TagKey<Item> tag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("arcanum", path));
    }
    private record Api(Method attributes, Method category, Method twoHanded) {}
    private record Attributes(String category, boolean twoHanded) {
        static final Attributes NONE = new Attributes(null, false);
    }
    private ArmedGuardWeapons() {}
}
