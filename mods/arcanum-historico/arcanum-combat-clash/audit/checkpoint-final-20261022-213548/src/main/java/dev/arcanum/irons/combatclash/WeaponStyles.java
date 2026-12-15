package dev.arcanum.irons.combatclash;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.UseAnim;

/** Resolved Better Combat categories and explicit datapack tags; never guesses from translated item names. */
public final class WeaponStyles {
    public enum Style { NONE, ONE_HANDED, HEAVY, RAPIER }
    public static final TagKey<Item> DENIED = tag("combat_clash_denied");
    public static final TagKey<Item> HEAVY = tag("combat_clash_heavy");
    public static final TagKey<Item> RAPIER = tag("combat_clash_rapier");
    public static final TagKey<Item> ONE_HANDED = tag("combat_clash_one_handed");
    public static final TagKey<Item> HAMMERS = tag("combat_clash_hammers");
    public static final TagKey<Item> GREATSWORDS = tag("combat_clash_greatswords");
    public static final TagKey<Item> HEAVY_SWORDS = tag("combat_clash_heavy_swords");
    public static final TagKey<Item> FISTS = tag("combat_clash_fists");
    private static final Set<String> FIST_CATEGORIES = Set.of("fist", "cestus", "knuckle", "knuckles", "gauntlet");
    private static final Set<String> HAMMER_CATEGORIES = Set.of("hammer", "greathammer", "great_hammer", "warhammer", "war_hammer");
    private static final Set<String> GREATSWORD_CATEGORIES = Set.of("greatsword", "great_sword", "claymore");
    private static final Set<String> HEAVY_SWORD_CATEGORIES = Set.of("heavy_sword", "heavysword", "heavy_blade", "heavyblade", "ultra_greatsword", "ultragreatsword");
    private static final Set<String> HEAVY_CATEGORIES = Set.of("greatsword", "great_sword", "claymore", "hammer", "great_hammer", "greathammer", "warhammer", "battleaxe", "battle_axe", "halberd", "glaive", "scythe", "twinblade", "twin_blade");
    private static final Set<String> LIGHT_CATEGORIES = Set.of("sword", "longsword", "broadsword", "katana", "cutlass", "sabre", "saber", "scimitar", "machete", "dagger", "knife", "axe", "mace", "sickle", "sai", "coral_blade", "hook_sword", "dragonslayer", "spellbreaker", "truthseeker");
    private static final Method GET_ATTRIBUTES = findRegistry();
    private static final ClassValue<Map<String, Method>> METHODS = new ClassValue<>() {
        @Override protected Map<String, Method> computeValue(Class<?> type) { return new ConcurrentHashMap<>(); }
    };
    public static Style of(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.is(DENIED) || stack.getUseAnimation() != UseAnim.NONE) return Style.NONE;
        Object attributes = attributes(stack);
        if (attributes == null) return Style.NONE;
        try {
            Object[] attacks = (Object[]) call(attributes, "attacks");
            if (attacks == null || attacks.length == 0) return Style.NONE;
            if (stack.is(RAPIER)) return Style.RAPIER;
            if (stack.is(HEAVY)) return Style.HEAVY;
            if (stack.is(ONE_HANDED)) return Style.ONE_HANDED;
            String category = String.valueOf(call(attributes, "category")).toLowerCase(Locale.ROOT);
            category = category.substring(category.lastIndexOf(':') + 1);
            if (category.equals("rapier")) return Style.RAPIER;
            if (HEAVY_CATEGORIES.contains(category)) return Style.HEAVY;
            if (!LIGHT_CATEGORIES.contains(category)) return Style.NONE;
            return Boolean.TRUE.equals(call(attributes, "isTwoHanded")) ? Style.HEAVY : Style.ONE_HANDED;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return Style.NONE; }
    }
    public static boolean eligible(LivingEntity entity) {
        return entity != null && entity.getOffhandItem().isEmpty() && of(entity.getMainHandItem()) != Style.NONE;
    }
    /** A clash-only exclusion: hammers still retain their ordinary guard, parry and slam behavior. */
    public static boolean clashEligibleWeapon(ItemStack stack) {
        if (!usable(stack)) return false;
        String category = category(stack);
        if (isFist(stack) || stack.is(HAMMERS) || HAMMER_CATEGORIES.contains(category)) return false;
        return of(stack) != Style.NONE || stack.getItem() instanceof SwordItem || category.contains("sword")
                || stack.is(GREATSWORDS) || stack.is(HEAVY_SWORDS);
    }
    /** Pose-only classification is more specific than the shared combat style. No translated names are read. */
    public static String idlePoseKey(ItemStack stack) {
        if (isFist(stack)) return "idle_fist";
        if (!usable(stack)) return null;
        String category = category(stack);
        if (stack.is(HAMMERS) || HAMMER_CATEGORIES.contains(category)) return "idle_hammer";
        // Explicit authoring families override the broader Better Combat category (e.g. Brimstone claymore).
        if (stack.is(HEAVY_SWORDS)) return "idle_heavy_sword";
        if (stack.is(GREATSWORDS)) return "idle_greatsword";
        if (HEAVY_SWORD_CATEGORIES.contains(category)) return "idle_heavy_sword";
        if (GREATSWORD_CATEGORIES.contains(category)) return "idle_greatsword";
        Style style = of(stack);
        if (style == Style.RAPIER) return "idle_rapier";
        if (style == Style.HEAVY || twoHanded(stack)) return "idle_two_handed";
        return style == Style.ONE_HANDED || stack.getItem() instanceof SwordItem || category.contains("sword")
                ? "idle_one_handed" : null;
    }
    /** Bare hands and resolved fist weapons opt into fist poses; ordinary clash/guard eligibility is unchanged. */
    public static boolean isFist(ItemStack stack) {
        if (stack == null) return false;
        if (stack.isEmpty()) return true;
        return usable(stack) && (stack.is(FISTS) || FIST_CATEGORIES.contains(category(stack)));
    }
    public static boolean twoHanded(ItemStack stack) {
        Object attributes = attributes(stack);
        if (attributes == null) return false;
        try { return Boolean.TRUE.equals(call(attributes, "isTwoHanded")); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return false; }
    }
    public static String category(ItemStack stack) {
        Object attributes = attributes(stack);
        if (attributes == null) return "";
        try {
            String value = String.valueOf(call(attributes, "category")).toLowerCase(Locale.ROOT);
            return value.substring(value.lastIndexOf(':') + 1);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return ""; }
    }
    private static boolean usable(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.is(DENIED) || stack.getUseAnimation() != UseAnim.NONE) return false;
        Object attributes = attributes(stack);
        if (attributes == null) return false;
        try {
            Object[] attacks = (Object[]) call(attributes, "attacks");
            return attacks != null && attacks.length > 0;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return false; }
    }
    static Object attributes(ItemStack stack) {
        if (GET_ATTRIBUTES == null) return null;
        try {
            return GET_ATTRIBUTES.invoke(null, stack);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return null; }
    }
    static Object call(Object target, String name) throws ReflectiveOperationException {
        Map<String, Method> methods = METHODS.get(target.getClass());
        Method method = methods.get(name);
        if (method == null) {
            method = target.getClass().getMethod(name);
            methods.putIfAbsent(name, method);
        }
        return method.invoke(target);
    }
    private static Method findRegistry() {
        try {
            return Class.forName("net.bettercombat.logic.WeaponRegistry", false, WeaponStyles.class.getClassLoader())
                .getMethod("getAttributes", ItemStack.class);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return null; }
    }
    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("arcanum", name));
    }
    private WeaponStyles() {}
}
