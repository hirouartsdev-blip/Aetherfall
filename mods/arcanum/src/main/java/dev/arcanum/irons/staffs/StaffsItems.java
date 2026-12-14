package dev.arcanum.irons.staffs;

import io.redspace.ironsspellbooks.api.item.weapons.ExtendedSwordItem;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.item.weapons.AttributeContainer;
import io.redspace.ironsspellbooks.item.weapons.StaffTier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

/** The Blockbench staff collection (mine magic/cajados/cajados.bbmodel) as Iron's staffs. */
public final class StaffsItems {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, StaffsModule.MOD_ID);
    private static final List<DeferredHolder<Item, ArcaneStaffItem>> ALL = new ArrayList<>();

    /** Plain wooden staffs. */
    static final StaffTier PLAIN = new StaffTier(2f, -3f,
            new AttributeContainer(AttributeRegistry.SPELL_POWER, 0.05, Operation.ADD_MULTIPLIED_BASE),
            new AttributeContainer(AttributeRegistry.MANA_REGEN, 0.15, Operation.ADD_MULTIPLIED_BASE));
    /** Staffs with a gem, crystal or charm. */
    static final StaffTier ADORNED = new StaffTier(3f, -3f,
            new AttributeContainer(AttributeRegistry.SPELL_POWER, 0.10, Operation.ADD_MULTIPLIED_BASE),
            new AttributeContainer(AttributeRegistry.MANA_REGEN, 0.15, Operation.ADD_MULTIPLIED_BASE),
            new AttributeContainer(AttributeRegistry.CAST_TIME_REDUCTION, 0.05, Operation.ADD_MULTIPLIED_BASE));
    /** Gold and iron staffs. */
    static final StaffTier MASTER = new StaffTier(4f, -3f,
            new AttributeContainer(AttributeRegistry.SPELL_POWER, 0.15, Operation.ADD_MULTIPLIED_BASE),
            new AttributeContainer(AttributeRegistry.CAST_TIME_REDUCTION, 0.10, Operation.ADD_MULTIPLIED_BASE),
            new AttributeContainer(AttributeRegistry.COOLDOWN_REDUCTION, 0.10, Operation.ADD_MULTIPLIED_BASE));

    static {
        staff("shepherd_staff", PLAIN, Rarity.COMMON);
        staff("wanderer_staff", PLAIN, Rarity.COMMON);
        staff("branch_staff", PLAIN, Rarity.COMMON);
        staff("moon_staff", PLAIN, Rarity.COMMON);
        staff("birch_staff", PLAIN, Rarity.COMMON);
        staff("flowering_staff", PLAIN, Rarity.COMMON);
        staff("sprout_branch_staff", PLAIN, Rarity.COMMON);
        staff("ruby_shepherd_staff", ADORNED, Rarity.UNCOMMON);
        staff("pendant_wanderer_staff", ADORNED, Rarity.UNCOMMON);
        staff("star_moon_staff", ADORNED, Rarity.UNCOMMON);
        staff("eye_birch_staff", ADORNED, Rarity.UNCOMMON);
        staff("crystal_staff", ADORNED, Rarity.UNCOMMON);
        staff("amethyst_knot_staff", ADORNED, Rarity.UNCOMMON);
        staff("golden_sun_staff", MASTER, Rarity.RARE);
        staff("iron_amethyst_staff", MASTER, Rarity.RARE);
    }

    private static void staff(String id, StaffTier tier, Rarity rarity) {
        ALL.add(ITEMS.register(id, () -> new ArcaneStaffItem(id, new Item.Properties()
                .stacksTo(1)
                .rarity(rarity)
                .attributes(ExtendedSwordItem.createAttributes(tier)))));
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    public static List<DeferredHolder<Item, ArcaneStaffItem>> all() {
        return List.copyOf(ALL);
    }

    private StaffsItems() { }
}
