package dev.arcanum.irons.combatclash.slam;

import dev.arcanum.irons.combatclash.WeaponStyles;
import java.lang.reflect.Method;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Independent skill classification; enabling fists here never enables weapon clashes for bare hands. */
public final class GroundSlamWeapons {
    public static final TagKey<Item> CUT = tag("ground_slam_cut");
    public static final TagKey<Item> IMPACT = tag("ground_slam_impact");
    public static final TagKey<Item> FIST = tag("ground_slam_fist");
    private static final Method NATIVE_RANGE = nativeRangeMethod();

    public static boolean eligible(LivingEntity entity) {
        return entity != null && entity.getOffhandItem().isEmpty()
                && (WeaponStyles.eligible(entity) || WeaponStyles.isFist(entity.getMainHandItem()));
    }
    public static GroundSlamImpactKind kind(ItemStack stack) {
        boolean empty = stack.isEmpty();
        boolean heavy = !empty && (WeaponStyles.of(stack) == WeaponStyles.Style.HEAVY
                || WeaponStyles.twoHanded(stack) || WeaponStyles.category(stack).equals("longsword"));
        return GroundSlamImpactKind.choose(!empty && stack.is(CUT), !empty && stack.is(IMPACT),
                !empty && stack.is(FIST), WeaponStyles.isFist(stack), heavy);
    }
    /** A descending cut cannot extend the equipped weapon's resolved Better Combat melee reach. */
    static double cutRange(Player owner, double configuredLimit) {
        double range = owner.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
        if (!owner.getMainHandItem().isEmpty() && NATIVE_RANGE != null) {
            try {
                Object value = NATIVE_RANGE.invoke(null, owner, owner.getMainHandItem());
                if (value instanceof Number number) range = number.doubleValue();
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { }
        }
        return Double.isFinite(range) && range > 0 ? Math.min(configuredLimit, range) : 0;
    }
    private static Method nativeRangeMethod() {
        try {
            return Class.forName("net.bettercombat.logic.PlayerAttackHelper", false, GroundSlamWeapons.class.getClassLoader())
                    .getMethod("getRangeForItem", Player.class, ItemStack.class);
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private static TagKey<Item> tag(String key) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("arcanum", key));
    }
    private GroundSlamWeapons() {}
}
