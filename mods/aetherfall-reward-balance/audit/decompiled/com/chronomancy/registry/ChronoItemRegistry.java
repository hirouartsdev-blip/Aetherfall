package com.chronomancy.registry;

import com.chronomancy.item.ChronoUtilityItem;
import com.chronomancy.item.ChronomalyShardItem;
import com.chronomancy.item.ClockHandItem;
import com.chronomancy.item.ClocksmithArmorItem;
import com.chronomancy.item.GeminatedRingItem;
import com.chronomancy.item.RiftCreatorItem;
import com.chronomancy.item.TimeManagementSpellBook;
import com.chronomancy.item.CurioBaseItem.ChronoAttribute;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.item.UpgradeOrbItem;
import io.redspace.ironsspellbooks.item.armor.UpgradeOrbType;
import io.redspace.ironsspellbooks.registries.ComponentRegistry;
import io.redspace.ironsspellbooks.registries.UpgradeOrbTypeRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ArmorItem.Type;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredRegister.Items;

public class ChronoItemRegistry {
   public static final Items ITEMS = DeferredRegister.createItems("chronomancy");
   public static final DeferredHolder<Item, GeminatedRingItem> GEMINATED_RING = ITEMS.registerItem(
      "geminated_ring",
      properties -> new GeminatedRingItem(
            properties.stacksTo(1).rarity(Rarity.RARE).component(ComponentRegistry.SPELL_CONTAINER, ISpellContainer.create(1, true, true))
         )
   );
   public static final DeferredHolder<Item, ChronoUtilityItem> DEFERRED_PENDULUM = curio("deferred_pendulum", "necklace");
   public static final DeferredHolder<Item, ChronoUtilityItem> SECOND_CHANCE_WATCH = curio("second_chance_watch", "charm");
   public static final DeferredHolder<Item, ChronoUtilityItem> CRACKED_DIAL = curio("cracked_dial", "ring");
   public static final DeferredHolder<Item, ChronoUtilityItem> HOURGLASS_OF_FOCUS = curio("hourglass_of_focus", "charm");
   public static final DeferredHolder<Item, ChronoUtilityItem> TEMPORAL_ANCHOR = curio("temporal_anchor", "necklace");
   public static final DeferredHolder<Item, ChronoUtilityItem> CLOCKWORK_KEY = curio("clockwork_key", "belt");
   public static final DeferredHolder<Item, ChronoUtilityItem> RING_OF_RIFTS = ITEMS.registerItem(
      "ring_of_rifts",
      props -> (ChronoUtilityItem)new ChronoUtilityItem(props.stacksTo(1).rarity(Rarity.EPIC).fireResistant(), "ring")
            .withAttributes(
               "ring",
               new ChronoAttribute[]{
                  new ChronoAttribute(AttributeRegistry.COOLDOWN_REDUCTION, 0.05, Operation.ADD_MULTIPLIED_BASE),
                  new ChronoAttribute(ChronoAttributes.CHRONOMANCY_SPELL_POWER, 0.05, Operation.ADD_MULTIPLIED_BASE)
               }
            )
   );
   public static final DeferredHolder<Item, ChronoUtilityItem> RIFT_HEART = ITEMS.registerItem(
      "rift_heart", props -> new ChronoUtilityItem(props.stacksTo(1).rarity(Rarity.EPIC).fireResistant(), "charm")
   );
   public static final DeferredHolder<Item, ChronoUtilityItem> TIMELESS_SEAL = ITEMS.registerItem(
      "timeless_seal",
      props -> (ChronoUtilityItem)new ChronoUtilityItem(props.stacksTo(1).rarity(Rarity.RARE), "charm")
            .withAttributes("charm", new ChronoAttribute[]{new ChronoAttribute(ChronoAttributes.CHRONOMANCY_MAGIC_RESIST, 0.5, Operation.ADD_MULTIPLIED_BASE)})
   );
   public static final DeferredHolder<Item, ClocksmithArmorItem> CLOCKSMITH_HELMET = armor("clocksmith_helmet", Type.HELMET);
   public static final DeferredHolder<Item, ClocksmithArmorItem> CLOCKSMITH_CHESTPLATE = armor("clocksmith_chestplate", Type.CHESTPLATE);
   public static final DeferredHolder<Item, ClocksmithArmorItem> CLOCKSMITH_LEGGINGS = armor("clocksmith_leggings", Type.LEGGINGS);
   public static final DeferredHolder<Item, ClocksmithArmorItem> CLOCKSMITH_BOOTS = armor("clocksmith_boots", Type.BOOTS);
   public static final DeferredHolder<Item, ClockHandItem> CLOCK_HAND = ITEMS.registerItem(
      "clock_hand", props -> new ClockHandItem(props.stacksTo(1).rarity(Rarity.RARE).fireResistant().attributes(ClockHandItem.createClockHandAttributes()))
   );
   public static final DeferredHolder<Item, TimeManagementSpellBook> BOOK_OF_TIME_MANAGMENT = ITEMS.registerItem(
      "book_of_time_managment",
      properties -> new TimeManagementSpellBook(
            properties.stacksTo(1).rarity(Rarity.EPIC).fireResistant().component(ComponentRegistry.SPELL_CONTAINER, ISpellContainer.create(12, true, true))
         )
   );
   public static final ResourceKey<JukeboxSong> RIFT_MAKER_SONG = ResourceKey.create(
      Registries.JUKEBOX_SONG, ResourceLocation.fromNamespaceAndPath("chronomancy", "rift_maker")
   );
   public static final DeferredHolder<Item, Item> MUSIC_DISC_RIFT_MAKER = ITEMS.registerItem(
      "music_disc_rift_maker", properties -> new Item(properties.stacksTo(1).rarity(Rarity.RARE).jukeboxPlayable(RIFT_MAKER_SONG))
   );
   public static final DeferredHolder<Item, Item> TIME_RUNE = ITEMS.registerItem("time_rune", Item::new);
   public static final DeferredHolder<Item, Item> GRAIN_OF_TIME = ITEMS.registerItem("grain_of_time", properties -> new Item(properties.fireResistant()));
   public static final ResourceKey<UpgradeOrbType> CHRONOMANCY_POWER = ResourceKey.create(
      UpgradeOrbTypeRegistry.UPGRADE_ORB_REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("chronomancy", "chronomancy_power")
   );
   public static final DeferredHolder<Item, UpgradeOrbItem> CHRONOMANCY_UPGRADE_ORB = ITEMS.registerItem(
      "chronomancy_upgrade_orb",
      properties -> new UpgradeOrbItem(
            properties.stacksTo(1).rarity(Rarity.UNCOMMON).fireResistant().component(ComponentRegistry.UPGRADE_ORB_TYPE, CHRONOMANCY_POWER)
         )
   );
   public static final DeferredHolder<Item, ChronomalyShardItem> CHRONOMALY_SHARD = ITEMS.registerItem(
      "chronomaly_shard", properties -> new ChronomalyShardItem(properties.rarity(Rarity.UNCOMMON).fireResistant())
   );
   public static final DeferredHolder<Item, RiftCreatorItem> RIFT_CREATOR = ITEMS.registerItem("rift_creator", RiftCreatorItem::new);
   public static final DeferredHolder<Item, DeferredSpawnEggItem> RIFT_MAKER_SPAWN_EGG = ITEMS.registerItem(
      "rift_maker_spawn_egg", properties -> new DeferredSpawnEggItem(ChronoEntityTypeRegistry.RIFT_MAKER, 2759184, 2724591, properties)
   );
   public static final DeferredHolder<Item, DeferredSpawnEggItem> PHASING_ZOMBIE_SPAWN_EGG = ITEMS.registerItem(
      "phasing_zombie_spawn_egg", properties -> new DeferredSpawnEggItem(ChronoEntityTypeRegistry.PHASING_ZOMBIE, 1990540, 14922844, properties)
   );
   public static final DeferredHolder<Item, DeferredSpawnEggItem> PHASING_SKELETON_SPAWN_EGG = ITEMS.registerItem(
      "phasing_skeleton_spawn_egg", properties -> new DeferredSpawnEggItem(ChronoEntityTypeRegistry.PHASING_SKELETON, 12572904, 2724591, properties)
   );
   public static final DeferredHolder<Item, DeferredSpawnEggItem> PHASING_CREEPER_SPAWN_EGG = ITEMS.registerItem(
      "phasing_creeper_spawn_egg", properties -> new DeferredSpawnEggItem(ChronoEntityTypeRegistry.PHASING_CREEPER, 3050618, 7260415, properties)
   );
   public static final DeferredHolder<Item, DeferredSpawnEggItem> CLOCKSMITH_SPAWN_EGG = ITEMS.registerItem(
      "clocksmith_spawn_egg", properties -> new DeferredSpawnEggItem(ChronoEntityTypeRegistry.CLOCKSMITH, 6963236, 15577172, properties)
   );
   public static final DeferredHolder<Item, DeferredSpawnEggItem> CHRONOMALY_SPAWN_EGG = ITEMS.registerItem(
      "chronomaly_spawn_egg", properties -> new DeferredSpawnEggItem(ChronoEntityTypeRegistry.CHRONOMALY, 270428, 14922844, properties)
   );

   private static DeferredHolder<Item, ChronoUtilityItem> curio(String name, String slot) {
      return ITEMS.registerItem(name, props -> new ChronoUtilityItem(props.stacksTo(1).rarity(Rarity.RARE), slot));
   }

   private static DeferredHolder<Item, ClocksmithArmorItem> armor(String id, Type type) {
      return ITEMS.registerItem(id, properties -> {
         properties.stacksTo(1).rarity(Rarity.RARE).fireResistant().durability(type.getDurability(37));
         if (type == Type.CHESTPLATE) {
            properties.component(ComponentRegistry.SPELL_CONTAINER, ISpellContainer.create(1, true, true));
         }

         return new ClocksmithArmorItem(ChronoArmorMaterialRegistry.CLOCKSMITH, type, properties);
      });
   }

   public static void register(IEventBus eventBus) {
      ITEMS.register(eventBus);
   }
}
