package io.ejekta.bountiful.content

import io.ejekta.bountiful.Bountiful
import io.ejekta.bountiful.advancement.SimpleCriterion
import io.ejekta.bountiful.components.BountyCompletion
import io.ejekta.bountiful.components.BountyDataEntry
import io.ejekta.bountiful.components.BountyInfo
import io.ejekta.bountiful.components.DecreeData
import io.ejekta.bountiful.config.JsonFormats
import io.ejekta.bountiful.content.board.BoardBlock
import io.ejekta.bountiful.content.board.BoardBlockEntity
import io.ejekta.bountiful.content.gui.AnalyzerScreenHandler
import io.ejekta.bountiful.content.gui.BoardScreenHandler
import io.ejekta.bountiful.content.item.BountyItem
import io.ejekta.bountiful.content.item.DecreeItem
import io.ejekta.bountiful.data.Decree
import io.ejekta.bountiful.data.Pool
import io.ejekta.bountiful.data.PoolEntry
import io.ejekta.kambrik.registration.KambrikAutoRegistrar
import io.ejekta.kambrik.registration.KambrikAutoRegistrar.DefaultImpls
import java.util.ArrayList
import java.util.LinkedHashMap
import java.util.Optional
import kotlin.jvm.internal.BooleanCompanionObject
import kotlin.jvm.internal.SourceDebugExtension
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.BuiltinSerializersKt
import kotlinx.serialization.modules.SerializersModule
import net.minecraft.advancements.CriterionTrigger
import net.minecraft.core.BlockPos
import net.minecraft.core.DefaultedRegistry
import net.minecraft.core.GlobalPos
import net.minecraft.core.Holder
import net.minecraft.core.Registry
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleType
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.sounds.SoundEvent
import net.minecraft.stats.Stat
import net.minecraft.stats.StatFormatter
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ai.attributes.Attribute
import net.minecraft.world.entity.ai.memory.MemoryModuleType
import net.minecraft.world.entity.ai.village.poi.PoiType
import net.minecraft.world.entity.ai.village.poi.PoiTypes
import net.minecraft.world.entity.npc.Villager
import net.minecraft.world.entity.npc.VillagerProfession
import net.minecraft.world.entity.npc.VillagerType
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.Item.Properties
import net.minecraft.world.item.alchemy.Potion
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.levelgen.carver.CarverConfiguration
import net.minecraft.world.level.levelgen.carver.WorldCarver
import net.minecraft.world.level.levelgen.feature.Feature
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration

@SourceDebugExtension(["SMAP\nBountifulContent.kt\nKotlin\n*S Kotlin\n*F\n+ 1 BountifulContent.kt\nio/ejekta/bountiful/content/BountifulContent\n+ 2 _Collections.kt\nkotlin/collections/CollectionsKt___CollectionsKt\n+ 3 fake.kt\nkotlin/jvm/internal/FakeKt\n*L\n1#1,131:1\n1208#2,2:132\n1236#2,4:134\n1563#2:138\n1634#2,3:139\n1208#2,2:142\n1236#2,4:144\n1617#2,9:148\n1869#2:157\n1870#2:160\n1626#2:161\n1#3:158\n1#3:159\n*S KotlinDebug\n*F\n+ 1 BountifulContent.kt\nio/ejekta/bountiful/content/BountifulContent\n*L\n53#1:132,2\n53#1:134,4\n54#1:138\n54#1:139,3\n54#1:142,2\n54#1:144,4\n58#1:148,9\n58#1:157\n58#1:160\n58#1:161\n58#1:159\n*E\n"])
object BountifulContent private constructor() : KambrikAutoRegistrar {
   @JvmStatic
   public BountifulContent INSTANCE = new BountifulContent();

   public final val Decrees: MutableList<Decree> = (new ArrayList()) as java.util.List
   public final var Pools: List<Pool> = CollectionsKt.emptyList()
      private set
   public final var PoolMap: Map<String, Pool> = MapsKt.emptyMap()
      private set
   public final var PoolEntryMap: Map<String, PoolEntry> = MapsKt.emptyMap()
      private set
   public final val BOUNTY_ITEM: Item by INSTANCE.forItem("bounty", BountifulContent::BOUNTY_ITEM_delegate$lambda$5)
      public final get() {
         return BOUNTY_ITEM$delegate.getValue() as Item;
      }

   public final val DECREE_ITEM: Item by INSTANCE.forItem("decree", BountifulContent::DECREE_ITEM_delegate$lambda$6)
      public final get() {
         return DECREE_ITEM$delegate.getValue() as Item;
      }

   public final val BOARD: Lazy<Block> = INSTANCE.forBlock("bountyboard", BountifulContent::BOARD$lambda$7)
   public final val BOARD_ITEM: Item by INSTANCE.forItem("bountyboard", BountifulContent::BOARD_ITEM_delegate$lambda$8)
      public final get() {
         return BOARD_ITEM$delegate.getValue() as Item;
      }

   public final val BOARD_ENTITY: BlockEntityType<BoardBlockEntity> by INSTANCE.forBlockEntity("board-be", BOARD, <unrepresentable>.INSTANCE)
      public final get() {
         return BOARD_ENTITY$delegate.getValue() as BlockEntityType<BoardBlockEntity>;
      }

   public final val BOARD_SCREEN_HANDLER: MenuType<BoardScreenHandler> by INSTANCE.forScreen("board", <unrepresentable>.INSTANCE)
      public final get() {
         return BOARD_SCREEN_HANDLER$delegate.getValue() as MenuType<BoardScreenHandler>;
      }

   public final val ANALYZER_SCREEN_HANDLER: MenuType<AnalyzerScreenHandler> by INSTANCE.forScreen("analyzer", <unrepresentable>.INSTANCE)
      public final get() {
         return ANALYZER_SCREEN_HANDLER$delegate.getValue() as MenuType<AnalyzerScreenHandler>;
      }

   public final val MEM_MODULE_NEAREST_BOARD_INSTANCE: Lazy<MemoryModuleType<GlobalPos>>
   public final val MEM_MODULE_NEAREST_BOARD: MemoryModuleType<GlobalPos>
      public final get() {
         return MEM_MODULE_NEAREST_BOARD_INSTANCE.getValue() as MemoryModuleType<GlobalPos>;
      }

   public final val BOUNTY_INFO: DataComponentType<BountyInfo> by DefaultImpls.forComponent$default(
      INSTANCE, "bounty_info", BountyInfo.Companion.serializer(), null, 2, null
   )
      public final get() {
         return BOUNTY_INFO$delegate.getValue() as DataComponentType<BountyInfo>;
      }

   public final val BOUNTY_PING: DataComponentType<Boolean> by DefaultImpls.forComponent$default(
      INSTANCE, "bounty_ping", BuiltinSerializersKt.serializer(BooleanCompanionObject.INSTANCE), null, 2, null
   )
      public final get() {
         return BOUNTY_PING$delegate.getValue() as DataComponentType<java.lang.Boolean>;
      }

   public final val BOUNTY_OBJS: DataComponentType<List<BountyDataEntry>> by INSTANCE.forComponent(
      "objects", BuiltinSerializersKt.ListSerializer(BountyDataEntry.Companion.serializer()), JsonFormats.INSTANCE.getMojangSerializer()
   )
      public final get() {
         return BOUNTY_OBJS$delegate.getValue() as DataComponentType<java.util.List<BountyDataEntry>>;
      }

   public final val BOUNTY_REWS: DataComponentType<List<BountyDataEntry>> by INSTANCE.forComponent(
      "rewards", BuiltinSerializersKt.ListSerializer(BountyDataEntry.Companion.serializer()), JsonFormats.INSTANCE.getMojangSerializer()
   )
      public final get() {
         return BOUNTY_REWS$delegate.getValue() as DataComponentType<java.util.List<BountyDataEntry>>;
      }

   public final val BOUNTY_COMPLETION: DataComponentType<BountyCompletion> by DefaultImpls.forComponent$default(
      INSTANCE, "completion", BountyCompletion.Companion.serializer(), null, 2, null
   )
      public final get() {
         return BOUNTY_COMPLETION$delegate.getValue() as DataComponentType<BountyCompletion>;
      }

   public final val DECREE_DATA: DataComponentType<DecreeData> by DefaultImpls.forComponent$default(
      INSTANCE, "decree_data", DecreeData.Companion.serializer(), null, 2, null
   )
      public final get() {
         return DECREE_DATA$delegate.getValue() as DataComponentType<DecreeData>;
      }



   public open fun getId(): String {
      return "bountiful";
   }

   public fun populatePools(newPools: List<Pool>) {
      Pools = newPools;
      var `$this$associateBy$iv`: java.lang.Iterable = Pools;
      var `destination$iv$iv`: java.util.Map = new LinkedHashMap(
         RangesKt.coerceAtLeast(MapsKt.mapCapacity(CollectionsKt.collectionSizeOrDefault(Pools, 10)), 16)
      );

      for (Object element$iv$iv : $this$associateBy$iv) {
         `destination$iv$iv`.put((`element$iv$iv` as Pool).getId(), `element$iv$iv`);
      }

      PoolMap = `destination$iv$iv`;
      `$this$associateBy$iv` = Pools;
      var `destination$iv$ivx`: java.util.Collection = new ArrayList(CollectionsKt.collectionSizeOrDefault(Pools, 10));

      for (Object item$iv$iv : $this$associateBy$iv) {
         `destination$iv$ivx`.add((var22 as Pool).getItems());
      }

      `$this$associateBy$iv` = CollectionsKt.flatten(`destination$iv$ivx` as java.util.List);
      `destination$iv$iv` = new LinkedHashMap(RangesKt.coerceAtLeast(MapsKt.mapCapacity(CollectionsKt.collectionSizeOrDefault(`$this$associateBy$iv`, 10)), 16));

      for (Object element$iv$iv : $this$associateBy$iv) {
         `destination$iv$iv`.put((var25 as PoolEntry).getId(), var25);
      }

      PoolEntryMap = `destination$iv$iv`;
   }

   public fun getDecrees(ids: Set<String>): Set<Decree> {
      var `$this$mapNotNull$iv`: java.lang.Iterable = ids;
      var `destination$iv$iv`: java.util.Collection = new ArrayList();

      for (Object element$iv$iv$iv : $this$mapNotNull$iv) {
         var id: java.lang.String = `element$iv$iv$iv` as java.lang.String;
         var var16: java.util.Iterator = Decrees.iterator();

         var var10000: Any;
         while (true) {
            if (!var16.hasNext()) {
               var10000 = null;
               break;
            }

            var var17: Any = var16.next();
            if ((var17 as Decree).getId() == id) {
               var10000 = var17;
               break;
            }
         }

         var10000 = var10000 as Decree;
         if (var10000 as Decree != null) {
            `destination$iv$iv`.add(var10000);
         }
      }

      return CollectionsKt.toSet(`destination$iv$iv` as java.util.List);
   }

   @JvmStatic
   fun `getMEM_MODULE_NEAREST_BOARD$delegate`(var0: BountifulContent): Any {
      return MEM_MODULE_NEAREST_BOARD_INSTANCE;
   }

   private fun String.forVillagerPoi(memModule: Lazy<MemoryModuleType<GlobalPos>>, stateSet: Set<BlockState>, tickets: Int, searchDistance: Int): ResourceKey<
         PoiType
      >? {
      var registryKey: ResourceKey = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, Bountiful.Companion.id(`$this$forVillagerPoi`));
      var var10000: java.util.Map = Villager.POI_MEMORIES;
      var poiMap: java.util.Map = MapsKt.toMutableMap(var10000);
      poiMap.put(memModule.getValue(), BountifulContent::forVillagerPoi$lambda$10);
      Villager.POI_MEMORIES = poiMap;
      PoiTypes.register(BuiltInRegistries.POINT_OF_INTEREST_TYPE, registryKey, stateSet, tickets, searchDistance);
      return registryKey;
   }

   fun beforeRegistration() {
      DefaultImpls.beforeRegistration(this);
   }

   fun afterRegistration() {
      DefaultImpls.afterRegistration(this);
   }

   fun <T> java.lang.String.forRegistration(reg: Registry<T>, obj: () -> T): Lazy<T> {
      return DefaultImpls.forRegistration(this, `$this$forRegistration`, reg, obj);
   }

   fun java.lang.String.forItem(item: () -> Item): Lazy<Item> {
      return DefaultImpls.forItem(this, `$this$forItem`, item);
   }

   fun java.lang.String.forBlock(block: () -> Block): Lazy<Block> {
      return DefaultImpls.forBlock(this, `$this$forBlock`, block);
   }

   fun <C extends CarverConfiguration> java.lang.String.forCarver(carver: () -> WorldCarver<C>): WorldCarver<C> {
      return DefaultImpls.forCarver(this, `$this$forCarver`, carver);
   }

   fun <FC extends FeatureConfiguration> java.lang.String.forFeature(feature: () -> Feature<FC>): () -> Feature<FC> {
      return DefaultImpls.forFeature(this, `$this$forFeature`, feature);
   }

   fun java.lang.String.forEffect(status: () -> MobEffect): Lazy<MobEffect> {
      return DefaultImpls.forEffect(this, `$this$forEffect`, status);
   }

   fun java.lang.String.forAttribute(attribute: () -> Attribute): Lazy<Attribute> {
      return DefaultImpls.forAttribute(this, `$this$forAttribute`, attribute);
   }

   fun java.lang.String.forPotion(potion: () -> Potion): Lazy<Potion> {
      return DefaultImpls.forPotion(this, `$this$forPotion`, potion);
   }

   fun <PO extends ParticleOptions> java.lang.String.forParticle(particle: () -> ParticleType<PO>): Lazy<ParticleType<?>> {
      return DefaultImpls.forParticle(this, `$this$forParticle`, particle);
   }

   fun java.lang.String.forVillagerProfession(profession: () -> VillagerProfession): Lazy<VillagerProfession> {
      return DefaultImpls.forVillagerProfession(this, `$this$forVillagerProfession`, profession);
   }

   fun <T extends Entity> java.lang.String.forEntityType(type: () -> EntityType<T>): Lazy<EntityType<T>> {
      return DefaultImpls.forEntityType(this, `$this$forEntityType`, type);
   }

   fun java.lang.String.forVillagerType(type: () -> VillagerType): Lazy<VillagerType> {
      return DefaultImpls.forVillagerType(this, `$this$forVillagerType`, type);
   }

   fun java.lang.String.forSoundEvent(event: () -> SoundEvent): Lazy<SoundEvent> {
      return DefaultImpls.forSoundEvent(this, `$this$forSoundEvent`, event);
   }

   fun <T extends BlockEntity> java.lang.String.forBlockEntity(block: Lazy<? extends Block>, factory: (BlockPos?, BlockState?) -> T): Lazy<BlockEntityType<T>> {
      return DefaultImpls.forBlockEntity(this, `$this$forBlockEntity`, block, factory);
   }

   fun <T extends AbstractContainerMenu> java.lang.String.forScreen(menuConstructor: (Int?, Inventory?) -> T): Lazy<MenuType<T>> {
      return DefaultImpls.forScreen(this, `$this$forScreen`, menuConstructor);
   }

   fun <T extends CriterionTrigger<?>> java.lang.String.forCriterionTrigger(criterion: () -> T): Lazy<T> {
      return DefaultImpls.forCriterionTrigger(this, `$this$forCriterionTrigger`, criterion);
   }

   fun java.lang.String.forStat(formatter: StatFormatter): Lazy<Stat<?>> {
      return DefaultImpls.forStat(this, `$this$forStat`, formatter);
   }

   fun <C> java.lang.String.forComponent(serializer: KSerializer<C>, serializersModule: SerializersModule): Lazy<DataComponentType<C>> {
      return DefaultImpls.forComponent(this, `$this$forComponent`, serializer, serializersModule);
   }

   fun <C> java.lang.String.forComponent(component: () -> DataComponentType<C>): Lazy<DataComponentType<C>> {
      return DefaultImpls.forComponent(this, `$this$forComponent`, component);
   }

   @JvmStatic
   fun `BOUNTY_ITEM_delegate$lambda$5`(): Item {
      return (new BountyItem()) as Item;
   }

   @JvmStatic
   fun `DECREE_ITEM_delegate$lambda$6`(): Item {
      return (new DecreeItem()) as Item;
   }

   @JvmStatic
   fun `BOARD$lambda$7`(): Block {
      return (new BoardBlock()) as Block;
   }

   @JvmStatic
   fun `BOARD_ITEM_delegate$lambda$8`(): Item {
      return (new BlockItem(BOARD.getValue() as Block, new Properties().stacksTo(1).fireResistant())) as Item;
   }

   @JvmStatic
   fun `MEM_MODULE_NEAREST_BOARD_INSTANCE$lambda$9`(): MemoryModuleType {
      return new MemoryModuleType(Optional.empty());
   }

   @JvmStatic
   fun `forVillagerPoi$lambda$10`(`$registryKey`: ResourceKey, vill: Villager, poiType: Holder): Boolean {
      return poiType.is(`$registryKey`);
   }

   @JvmStatic
   fun {
      var var10000: BountifulContent = INSTANCE;
      var var10002: DefaultedRegistry = BuiltInRegistries.MEMORY_MODULE_TYPE;
      var var0: Lazy = var10000.forRegistration("nearest_bounty_board", var10002 as Registry, BountifulContent::MEM_MODULE_NEAREST_BOARD_INSTANCE$lambda$9);
      MEM_MODULE_NEAREST_BOARD_INSTANCE = var0;
   }

   object CustomStats private constructor() {
      @JvmStatic
      public BountifulContent.CustomStats INSTANCE = new BountifulContent.CustomStats();

      private final val simpleFormat: StatFormatter = BountifulContent.CustomStats::simpleFormat$lambda$0
      public final val BOUNTIES_TAKEN: Stat<*> by BountifulContent.INSTANCE.forStat("bounties_taken", simpleFormat)
         public final get() {
            return BOUNTIES_TAKEN$delegate.getValue() as Stat<?>;
         }

      public final val BOUNTIES_COMPLETED: Stat<*> by BountifulContent.INSTANCE.forStat("bounties_done", simpleFormat)
         public final get() {
            return BOUNTIES_COMPLETED$delegate.getValue() as Stat<?>;
         }

      public final val BOUNTY_COMPLETION_TIME: Stat<*>
         public final get() {
            return BOUNTY_COMPLETION_TIME$delegate.getValue() as Stat<?>;
         }



      @JvmStatic
      fun `simpleFormat$lambda$0`(it: Int): java.lang.String {
         return java.lang.String.valueOf(it);
      }

      @JvmStatic
      fun {
         var var10000: BountifulContent = BountifulContent.INSTANCE;
         var var10002: StatFormatter = StatFormatter.TIME;
         BOUNTY_COMPLETION_TIME$delegate = var10000.forStat("bounty_completion_time", var10002);
      }
   }

   object Triggers private constructor() {
      @JvmStatic
      public BountifulContent.Triggers INSTANCE = new BountifulContent.Triggers();

      public final val BOUNTY_COMPLETED: SimpleCriterion by BountifulContent.INSTANCE
         .forCriterionTrigger("bounty_completed", BountifulContent.Triggers::BOUNTY_COMPLETED_delegate$lambda$0)
            public final get() {
            return BOUNTY_COMPLETED$delegate.getValue() as SimpleCriterion;
         }

      public final val RUSH_ORDER: SimpleCriterion by BountifulContent.INSTANCE
         .forCriterionTrigger("rush_order", BountifulContent.Triggers::RUSH_ORDER_delegate$lambda$1)
            public final get() {
            return RUSH_ORDER$delegate.getValue() as SimpleCriterion;
         }

      public final val PROCRASTINATOR: SimpleCriterion by BountifulContent.INSTANCE
         .forCriterionTrigger("procrastinator", BountifulContent.Triggers::PROCRASTINATOR_delegate$lambda$2)
            public final get() {
            return PROCRASTINATOR$delegate.getValue() as SimpleCriterion;
         }

      public final val FETCH_QUEST: SimpleCriterion by BountifulContent.INSTANCE
         .forCriterionTrigger("fetch_quest", BountifulContent.Triggers::FETCH_QUEST_delegate$lambda$3)
            public final get() {
            return FETCH_QUEST$delegate.getValue() as SimpleCriterion;
         }

      public final val DECREE_PLACED: SimpleCriterion by BountifulContent.INSTANCE
         .forCriterionTrigger("decree_placed", BountifulContent.Triggers::DECREE_PLACED_delegate$lambda$4)
            public final get() {
            return DECREE_PLACED$delegate.getValue() as SimpleCriterion;
         }

      public final val ALL_DECREES_PLACED: SimpleCriterion by BountifulContent.INSTANCE
         .forCriterionTrigger("all_decrees_placed", BountifulContent.Triggers::ALL_DECREES_PLACED_delegate$lambda$5)
            public final get() {
            return ALL_DECREES_PLACED$delegate.getValue() as SimpleCriterion;
         }

      public final val PRINTING_PRESS: SimpleCriterion by BountifulContent.INSTANCE
         .forCriterionTrigger("printing_press", BountifulContent.Triggers::PRINTING_PRESS_delegate$lambda$6)
            public final get() {
            return PRINTING_PRESS$delegate.getValue() as SimpleCriterion;
         }



      @JvmStatic
      fun `BOUNTY_COMPLETED_delegate$lambda$0`(): SimpleCriterion {
         return new SimpleCriterion();
      }

      @JvmStatic
      fun `RUSH_ORDER_delegate$lambda$1`(): SimpleCriterion {
         return new SimpleCriterion();
      }

      @JvmStatic
      fun `PROCRASTINATOR_delegate$lambda$2`(): SimpleCriterion {
         return new SimpleCriterion();
      }

      @JvmStatic
      fun `FETCH_QUEST_delegate$lambda$3`(): SimpleCriterion {
         return new SimpleCriterion();
      }

      @JvmStatic
      fun `DECREE_PLACED_delegate$lambda$4`(): SimpleCriterion {
         return new SimpleCriterion();
      }

      @JvmStatic
      fun `ALL_DECREES_PLACED_delegate$lambda$5`(): SimpleCriterion {
         return new SimpleCriterion();
      }

      @JvmStatic
      fun `PRINTING_PRESS_delegate$lambda$6`(): SimpleCriterion {
         return new SimpleCriterion();
      }
   }
}
