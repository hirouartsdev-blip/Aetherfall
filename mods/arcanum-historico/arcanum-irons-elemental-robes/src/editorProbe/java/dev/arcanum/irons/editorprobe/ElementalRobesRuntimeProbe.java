package dev.arcanum.irons.editorprobe;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.arcanum.irons.robes.MageRobesComponents;
import dev.arcanum.irons.robes.item.MageRobePiece;
import dev.arcanum.irons.robes.item.MageRobeSchool;
import dev.arcanum.irons.robes.item.MageRobesItems;
import dev.arcanum.irons.robes.recipe.ElementalRobeAttunementRecipe;
import dev.arcanum.irons.robes.recipe.MageRobesRecipes;
import dev.arcanum.irons.robes.recipe.RobeLayerDyeRecipe;
import dev.arcanum.irons.robes.client.ConceptRobeMaterials;
import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.HashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Runs only in the development source set and checks initialized registries, crafting and equipped attribute semantics. */
@EventBusSubscriber(modid = "arcanum")
public final class ElementalRobesRuntimeProbe {
    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.startupProbe")) return;
        try { run(event.getServer().overworld()); }
        catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_ELEMENTAL_ROBES_PROBE FAIL", failure); }
    }

    private static int checks;

    public static void run(ServerLevel world) {
        checks = 0;
        require(MageRobesItems.all().size() == 60, "60 existing robe IDs retained");
        checkConceptColors();
        checkThreeDyeLayers(world);
        var modifierIds = new HashSet<ResourceLocation>();
        var serializer = MageRobesRecipes.ELEMENTAL_ROBE_ATTUNEMENT.get();
        for (MageRobeSchool school : MageRobeSchool.values()) {
            FakePlayer player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "RobeProbe"));
            var instance = player.getAttribute(school.bonusAttribute());
            require(instance != null, "player supports " + school.path() + " bonus");
            double initial = instance.getValue();
            for (MageRobePiece piece : MageRobePiece.values()) {
                var student = MageRobesItems.studentItem(piece);
                var elemental = MageRobesItems.item(school, piece);
                require(elemental.school() == school && student.school() == null, "item owns the correct school");
                var baseline = student.getDefaultAttributeModifiers();
                var modifiers = elemental.getDefaultAttributeModifiers();
                require(modifiers.modifiers().size() == baseline.modifiers().size() + 1, "native attributes retained");
                for (var entry : baseline.modifiers()) require(modifiers.modifiers().contains(entry), "native modifier unchanged");
                var extra = modifiers.modifiers().getLast();
                require(extra.attribute().equals(school.bonusAttribute()) && extra.modifier().amount() == school.bonusAmount()
                        && extra.modifier().operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE
                        && extra.slot().test(piece.armorType().getSlot()), "functional bonus uses its actual armor slot");
                require(modifierIds.add(extra.modifier().id()), "all 56 bonus IDs are unique");
                instance.addTransientModifier(extra.modifier());

                var id = ResourceLocation.fromNamespaceAndPath("arcanum", "elemental_" + school.path() + "_robe_" + piece.path());
                var holder = world.getRecipeManager().byKey(id).orElseThrow(() -> new AssertionError("Recipe not loaded: " + id));
                require(holder.value() instanceof ElementalRobeAttunementRecipe, "custom recipe loaded");
                var recipe = (ElementalRobeAttunementRecipe) holder.value();
                require(!recipe.isSpecial() && recipe.getIngredients().size() == 2
                        && recipe.getResultItem(world.registryAccess()).is(elemental), "normal recipe-book result and ingredients");
                ItemStack source = new ItemStack(student);
                source.set(DataComponents.CUSTOM_NAME, Component.literal("Robe preserved"));
                source.set(DataComponents.DAMAGE, 7);
                source.set(MageRobesComponents.MAIN_TINT.get(), 0x13579B);
                source.set(MageRobesComponents.DETAIL_TINT.get(), 0xA1B2C3);
                source.set(MageRobesComponents.ACCESSORY_TINT.get(), 0x6789AB);
                CompoundTag data = new CompoundTag();
                data.putString("preserved", "robe_test");
                source.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
                source.enchant(world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 2);
                ItemStack before = source.copy();
                var input = CraftingInput.of(2, 2, List.of(new ItemStack(school.catalyst()), ItemStack.EMPTY, ItemStack.EMPTY, source));
                require(recipe.matches(input, world), "diagonal shapeless inputs accepted");
                ItemStack result = recipe.assemble(input, world.registryAccess());
                require(result.is(elemental) && result.getCount() == 1, "right elemental piece produced");
                require(result.getComponentsPatch().equals(source.getComponentsPatch()), "all explicit component patches retained");
                require(ItemStack.matches(source, before), "craft does not mutate its input");
                var defaultInput = CraftingInput.of(2, 1, List.of(new ItemStack(student), new ItemStack(school.catalyst())));
                ItemStack fresh = recipe.assemble(defaultInput, world.registryAccess());
                require(fresh.get(MageRobesComponents.MAIN_TINT.get()) == school.defaultTint()
                        && fresh.get(MageRobesComponents.DETAIL_TINT.get()) == school.detailTint()
                        && fresh.get(MageRobesComponents.ACCESSORY_TINT.get()) == -1, "untouched student receives elemental palette and natural accessories");
                source.set(MageRobesComponents.ACCESSORY_TINT.get(), 0xFFFFFF);
                ItemStack whiteAttuned = recipe.assemble(input, world.registryAccess());
                require(whiteAttuned.get(MageRobesComponents.ACCESSORY_TINT.get()) == 0xFFFFFF,
                        "explicit white accessory dye survives student attunement without becoming natural");
                ItemStack whiteDyedStudent = new RobeLayerDyeRecipe(CraftingBookCategory.EQUIPMENT).assemble(
                        CraftingInput.of(1, 2, List.of(new ItemStack(Items.WHITE_DYE), source)), world.registryAccess());
                ItemStack whiteDyedAttuned = recipe.assemble(CraftingInput.of(2, 1,
                        List.of(whiteDyedStudent, new ItemStack(school.catalyst()))), world.registryAccess());
                int vanillaWhite = ((DyeItem) Items.WHITE_DYE).getDyeColor().getTextureDiffuseColor();
                require(whiteDyedAttuned.get(MageRobesComponents.ACCESSORY_TINT.get()) == vanillaWhite && vanillaWhite != -1,
                        "white-dyed student keeps its explicit accessory color during attunement");
                requirePersistedAccessoryTint(world, whiteDyedAttuned, vanillaWhite, "white-dyed attuned robe");
                require(!recipe.matches(CraftingInput.of(3, 1, List.of(source, new ItemStack(school.catalyst()), new ItemStack(Items.DIRT))), world), "extra ingredient rejected");
                require(!recipe.matches(CraftingInput.of(2, 1, List.of(new ItemStack(elemental), new ItemStack(school.catalyst()))), world), "re-attuning elemental armor rejected");
                require(!recipe.matches(CraftingInput.of(2, 1, List.of(source, new ItemStack(Items.RED_DYE))), world), "dye stays reserved for layer recipe");

                var encoded = serializer.codec().codec().encodeStart(JsonOps.INSTANCE, recipe).getOrThrow();
                var decoded = serializer.codec().codec().parse(JsonOps.INSTANCE, encoded).getOrThrow();
                require(decoded.school() == school && decoded.piece() == piece, "JSON codec roundtrip");
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
                try {
                    serializer.streamCodec().encode(buffer, recipe);
                    var streamed = serializer.streamCodec().decode(buffer);
                    require(streamed.school() == school && streamed.piece() == piece && buffer.readableBytes() == 0, "network codec roundtrip");
                } finally { buffer.release(); }
            }
            require(Math.abs(instance.getValue() - (initial + instance.getBaseValue() * 4 * school.bonusAmount())) < 0.000001,
                    "four slot modifiers stack exactly once");
        }
        require(modifierIds.size() == 56, "all 56 elemental bonuses checked");
        LogUtils.getLogger().info("ARCANUM_ELEMENTAL_ROBES_PROBE PASS checks={} recipes=56 schools=14", checks);
    }

    private static void checkThreeDyeLayers(ServerLevel world) {
        var dyeHolder = world.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("arcanum", "robe_layer_dye"))
                .orElseThrow(() -> new AssertionError("Layer dye recipe not loaded"));
        require(dyeHolder.value() instanceof RobeLayerDyeRecipe, "layer dye recipe loaded");
        var recipe = (RobeLayerDyeRecipe) dyeHolder.value();
        var components = List.of(MageRobesComponents.MAIN_TINT.get(), MageRobesComponents.DETAIL_TINT.get(),
                MageRobesComponents.ACCESSORY_TINT.get());
        var registryOps = world.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (var item : MageRobesItems.all()) {
            ItemStack source = new ItemStack(item.get());
            require(source.get(MageRobesComponents.ACCESSORY_TINT.get()) == -1, "every piece defaults to natural accessory materials");
            requirePersistedAccessoryTint(world, source, -1, "natural accessory sentinel");
            ItemStack pureWhite = source.copy();
            pureWhite.set(MageRobesComponents.ACCESSORY_TINT.get(), 0xFFFFFF);
            requirePersistedAccessoryTint(world, pureWhite, 0xFFFFFF, "explicit pure-white accessory RGB");
            source.set(MageRobesComponents.MAIN_TINT.get(), 0x13579B);
            source.set(MageRobesComponents.DETAIL_TINT.get(), 0xA1B2C3);
            source.set(MageRobesComponents.ACCESSORY_TINT.get(), 0x6789AB);
            source.set(DataComponents.CUSTOM_NAME, Component.literal("Three independent dyes"));
            source.set(DataComponents.DAMAGE, 9);
            source.enchant(world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 2);
            CompoundTag data = new CompoundTag();
            data.putInt("survives_all_dyes", 314);
            source.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
            ItemStack before = source.copy();
            // Four legal positions: cloth left/right, trim below, accessories above.
            for (int dyeSlot : new int[] {3, 5, 7, 1}) {
                DataComponentType<Integer> selected = dyeSlot == 7 ? components.get(1)
                        : dyeSlot == 1 ? components.get(2) : components.get(0);
                var input = dyeInput(source, dyeSlot);
                require(recipe.matches(input, world), "legal dye placement accepted");
                ItemStack dyed = recipe.assemble(input, world.registryAccess());
                int color = ((DyeItem) Items.BLUE_DYE).getDyeColor().getTextureDiffuseColor();
                ItemStack expected = source.copyWithCount(1);
                expected.set(selected, color);
                require(ItemStack.matches(dyed, expected), "only selected layer changes; metadata and other two layers retained");
                require(ItemStack.matches(source, before), "dyeing does not mutate its source");

                var saved = ItemStack.CODEC.encodeStart(registryOps, dyed).getOrThrow();
                ItemStack loaded = ItemStack.CODEC.parse(registryOps, saved).getOrThrow();
                require(ItemStack.matches(dyed, loaded), "all three tints and metadata persist through item serialization");
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
                try {
                    ItemStack.STREAM_CODEC.encode(buffer, dyed);
                    ItemStack synchronizedStack = ItemStack.STREAM_CODEC.decode(buffer);
                    require(ItemStack.matches(dyed, synchronizedStack) && buffer.readableBytes() == 0,
                            "all three tints and metadata synchronize through the item network codec");
                } finally { buffer.release(); }
            }
            for (int diagonal : new int[] {0, 2, 6, 8}) {
                require(!recipe.matches(dyeInput(source, diagonal), world), "diagonal dye rejected");
            }
            var duplicateDyes = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
            duplicateDyes.set(4, source);
            duplicateDyes.set(1, new ItemStack(Items.BLUE_DYE));
            duplicateDyes.set(3, new ItemStack(Items.RED_DYE));
            require(!recipe.matches(CraftingInput.of(3, 3, duplicateDyes), world), "two dyes rejected");
            var duplicateRobes = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
            duplicateRobes.set(4, source);
            duplicateRobes.set(5, source.copy());
            duplicateRobes.set(1, new ItemStack(Items.BLUE_DYE));
            require(!recipe.matches(CraftingInput.of(3, 3, duplicateRobes), world), "two robes rejected");
            var rowWrap = new ArrayList<>(Collections.nCopies(6, ItemStack.EMPTY));
            rowWrap.set(2, source);
            rowWrap.set(3, new ItemStack(Items.BLUE_DYE));
            require(!recipe.matches(CraftingInput.of(3, 2, rowWrap), world), "row-wrap dye rejected");

            var whiteSlots = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
            whiteSlots.set(4, source);
            whiteSlots.set(1, new ItemStack(Items.WHITE_DYE));
            ItemStack whiteDyed = recipe.assemble(CraftingInput.of(3, 3, whiteSlots), world.registryAccess());
            int explicitWhite = ((DyeItem) Items.WHITE_DYE).getDyeColor().getTextureDiffuseColor();
            require(explicitWhite != -1 && whiteDyed.get(MageRobesComponents.ACCESSORY_TINT.get()) == explicitWhite,
                    "white dye is explicit RGB white rather than the natural-material sentinel");
            requirePersistedAccessoryTint(world, whiteDyed, explicitWhite, "explicit white accessory dye");
        }
    }

    private static void checkConceptColors() {
        for (MageRobeSchool school : new MageRobeSchool[] {MageRobeSchool.NATURE, MageRobeSchool.ICE, MageRobeSchool.WIND}) {
            for (MageRobePiece piece : MageRobePiece.values()) {
                ItemStack natural = new ItemStack(MageRobesItems.item(school, piece));
                for (String channel : new String[] {"cloth", "trim", "accessory", "fixed"}) {
                    var material = ConceptRobeMaterials.forBone("concept." + channel + ".cloth.sample", school, natural);
                    require(material.tint() == 0xFFFFFF && material.texture().getPath().endsWith("/cloth.png"),
                            "authored concept palette is not multiplied by default component colors");
                }
                for (int mask = 0; mask < 8; mask++) {
                    ItemStack dyed = natural.copy();
                    if ((mask & 1) != 0) dyed.set(MageRobesComponents.MAIN_TINT.get(), 0x4D79BA);
                    if ((mask & 2) != 0) dyed.set(MageRobesComponents.DETAIL_TINT.get(), 0xC17758);
                    if ((mask & 4) != 0) dyed.set(MageRobesComponents.ACCESSORY_TINT.get(), 0xFFFFFF);
                    String[] channels = {"cloth", "trim", "accessory"};
                    for (int bit = 0; bit < 3; bit++) {
                        boolean custom = (mask & (1 << bit)) != 0;
                        var material = ConceptRobeMaterials.forBone("concept." + channels[bit] + ".detail.sample", school, dyed);
                        require(ConceptRobeMaterials.isDyed(school, dyed, channels[bit]) == custom,
                                "concept dye predicates are independent across all eight combinations");
                        require(material.texture().getPath().endsWith(custom ? "/details_gray.png" : "/details.png"),
                                "only dyed concept channels select a grayscale companion");
                        int expectedTint = !custom ? 0xFFFFFF : bit == 0 ? 0x4D79BA : bit == 1 ? 0xC17758 : 0xFFFFFF;
                        require(material.tint() == expectedTint, "concept vertex tint comes from the selected component only");
                    }
                    var fixed = ConceptRobeMaterials.forBone("concept.fixed.detail.sample", school, dyed);
                    require(fixed.tint() == 0xFFFFFF && fixed.texture().getPath().endsWith("/details.png"),
                            "fixed concept decorations retain their original palette for every dye combination");
                }
                natural.set(MageRobesComponents.MAIN_TINT.get(), school.defaultTint() | 0xFF000000);
                natural.set(MageRobesComponents.DETAIL_TINT.get(), school.detailTint() | 0xFF000000);
                require(!ConceptRobeMaterials.isDyed(school, natural, "cloth") && !ConceptRobeMaterials.isDyed(school, natural, "trim"),
                        "opaque alpha does not change the meaning of a default RGB tint");
            }
        }
        require(!ConceptRobeMaterials.usesConcept(null) && !ConceptRobeMaterials.usesConcept(MageRobeSchool.FIRE),
                "students and the other eleven schools keep their previous renderer path");
    }

    private static void requirePersistedAccessoryTint(ServerLevel world, ItemStack source, int expected, String reason) {
        var ops = world.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var encoded = ItemStack.CODEC.encodeStart(ops, source).getOrThrow();
        ItemStack loaded = ItemStack.CODEC.parse(ops, encoded).getOrThrow();
        require(loaded.get(MageRobesComponents.ACCESSORY_TINT.get()) == expected, reason + " survives save/load");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
        try {
            ItemStack.STREAM_CODEC.encode(buffer, source);
            ItemStack streamed = ItemStack.STREAM_CODEC.decode(buffer);
            require(streamed.get(MageRobesComponents.ACCESSORY_TINT.get()) == expected && buffer.readableBytes() == 0,
                    reason + " survives network synchronization");
        } finally { buffer.release(); }
    }

    private static CraftingInput dyeInput(ItemStack robe, int dyeSlot) {
        var slots = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        slots.set(4, robe);
        slots.set(dyeSlot, new ItemStack(Items.BLUE_DYE));
        return CraftingInput.of(3, 3, slots);
    }

    private static void require(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }
}
