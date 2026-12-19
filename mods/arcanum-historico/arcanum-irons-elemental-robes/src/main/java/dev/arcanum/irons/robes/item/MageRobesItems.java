package dev.arcanum.irons.robes.item;

import dev.arcanum.irons.robes.MageRobesComponents;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Four neutral student pieces plus a reusable four-piece set for each live skill-tree school. */
public final class MageRobesItems {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, "arcanum");
    private static final Map<MageRobePiece, DeferredHolder<Item, MageRobeArmorItem>> STUDENT =
            new EnumMap<>(MageRobePiece.class);
    private static final Map<MageRobeSchool, Map<MageRobePiece, DeferredHolder<Item, MageRobeArmorItem>>> BY_SCHOOL =
            new EnumMap<>(MageRobeSchool.class);
    private static final List<DeferredHolder<Item, MageRobeArmorItem>> ALL = new ArrayList<>();

    static {
        // Neutral white base set matching Iron's original dyeable student wizard pieces.
        for (MageRobePiece piece : MageRobePiece.values()) {
            DeferredHolder<Item, MageRobeArmorItem> holder = ITEMS.register("student_robe_" + piece.path(),
                    () -> new MageRobeArmorItem(piece, new Item.Properties()
                            .stacksTo(1)
                            .component(MageRobesComponents.MAIN_TINT.get(), 0xFFFFFF)
                            .component(MageRobesComponents.DETAIL_TINT.get(), 0xFFFFFF)
                            .component(MageRobesComponents.ACCESSORY_TINT.get(), -1)));
            STUDENT.put(piece, holder);
            ALL.add(holder);
        }

        for (MageRobeSchool school : MageRobeSchool.values()) {
            Map<MageRobePiece, DeferredHolder<Item, MageRobeArmorItem>> pieces = new EnumMap<>(MageRobePiece.class);
            for (MageRobePiece piece : MageRobePiece.values()) {
                String id = school.path() + "_robe_" + piece.path();
                DeferredHolder<Item, MageRobeArmorItem> holder = ITEMS.register(id, () -> new MageRobeArmorItem(
                        piece,
                        school,
                        new Item.Properties()
                                .stacksTo(1)
                                .component(MageRobesComponents.MAIN_TINT.get(), school.defaultTint())
                                .component(MageRobesComponents.DETAIL_TINT.get(), school.detailTint())
                                .component(MageRobesComponents.ACCESSORY_TINT.get(), -1)));
                pieces.put(piece, holder);
                ALL.add(holder);
            }
            BY_SCHOOL.put(school, Map.copyOf(pieces));
        }
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    public static List<DeferredHolder<Item, MageRobeArmorItem>> all() {
        return List.copyOf(ALL);
    }

    public static MageRobeArmorItem item(MageRobeSchool school, MageRobePiece piece) {
        return BY_SCHOOL.get(school).get(piece).get();
    }

    public static MageRobeArmorItem studentItem(MageRobePiece piece) {
        return STUDENT.get(piece).get();
    }

    public static DeferredHolder<Item, MageRobeArmorItem> holder(MageRobeSchool school, MageRobePiece piece) {
        return BY_SCHOOL.get(school).get(piece);
    }

    /** Native Iron wizard items map 1:1 to their matching neutral student piece. */
    public static MageRobePiece pieceForIronWizardItem(Item item) {
        if (item == ItemRegistry.WIZARD_HELMET.get()) return MageRobePiece.HAT;
        if (item == ItemRegistry.WIZARD_CHESTPLATE.get()) return MageRobePiece.ROBE;
        if (item == ItemRegistry.WIZARD_LEGGINGS.get()) return MageRobePiece.LEGGINGS;
        if (item == ItemRegistry.WIZARD_BOOTS.get()) return MageRobePiece.BOOTS;
        return null;
    }

    private MageRobesItems() { }
}
