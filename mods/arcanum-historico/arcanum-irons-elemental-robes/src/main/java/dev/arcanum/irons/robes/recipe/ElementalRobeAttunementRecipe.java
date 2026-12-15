package dev.arcanum.irons.robes.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.arcanum.irons.robes.item.MageRobePiece;
import dev.arcanum.irons.robes.item.MageRobeSchool;
import dev.arcanum.irons.robes.item.MageRobesItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.Arrays;

/** Student piece + one elemental catalyst, with normal shapeless recipe-book support and stack preservation. */
public final class ElementalRobeAttunementRecipe extends ShapelessRecipe {
    private final MageRobeSchool school;
    private final MageRobePiece piece;

    public ElementalRobeAttunementRecipe(CraftingBookCategory category, MageRobeSchool school, MageRobePiece piece) {
        super("arcanum_elemental_robe_" + piece.path(), category,
                new ItemStack(MageRobesItems.item(school, piece)),
                NonNullList.of(Ingredient.EMPTY, Ingredient.of(MageRobesItems.studentItem(piece)), Ingredient.of(school.catalyst())));
        this.school = school;
        this.piece = piece;
    }

    public MageRobeSchool school() { return school; }
    public MageRobePiece piece() { return piece; }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        // Assembly verifies the inputs as well; never return a robe for a mismatched direct API call.
        if (!matches(input, null)) return ItemStack.EMPTY;
        for (ItemStack source : input.items()) {
            if (source.is(MageRobesItems.studentItem(piece))) {
                ItemStack result = new ItemStack(MageRobesItems.item(school, piece));
                // Explicit dyes, damage, name, enchantments, spell container and all other patches survive.
                // Untouched white defaults are not patches, so they take the new school's default palette.
                result.applyComponents(source.getComponentsPatch());
                return result;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public RecipeSerializer<?> getSerializer() { return MageRobesRecipes.ELEMENTAL_ROBE_ATTUNEMENT.get(); }

    public static final class Serializer implements RecipeSerializer<ElementalRobeAttunementRecipe> {
        private static final Codec<MageRobeSchool> SCHOOL_CODEC = Codec.STRING.comapFlatMap(
                value -> Arrays.stream(MageRobeSchool.values()).filter(school -> school.path().equals(value)).findFirst()
                        .map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Unknown Arcano robe school: " + value)),
                MageRobeSchool::path);
        private static final Codec<MageRobePiece> PIECE_CODEC = Codec.STRING.comapFlatMap(
                value -> Arrays.stream(MageRobePiece.values()).filter(piece -> piece.path().equals(value)).findFirst()
                        .map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Unknown Arcano robe piece: " + value)),
                MageRobePiece::path);
        private static final MapCodec<ElementalRobeAttunementRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                CraftingBookCategory.CODEC.optionalFieldOf("category", CraftingBookCategory.EQUIPMENT)
                        .forGetter(ElementalRobeAttunementRecipe::category),
                SCHOOL_CODEC.fieldOf("school").forGetter(ElementalRobeAttunementRecipe::school),
                PIECE_CODEC.fieldOf("piece").forGetter(ElementalRobeAttunementRecipe::piece)
        ).apply(instance, ElementalRobeAttunementRecipe::new));
        private static final StreamCodec<RegistryFriendlyByteBuf, ElementalRobeAttunementRecipe> STREAM_CODEC = StreamCodec.of(
                (buffer, recipe) -> {
                    buffer.writeEnum(recipe.category());
                    buffer.writeEnum(recipe.school());
                    buffer.writeEnum(recipe.piece());
                },
                buffer -> new ElementalRobeAttunementRecipe(buffer.readEnum(CraftingBookCategory.class),
                        buffer.readEnum(MageRobeSchool.class), buffer.readEnum(MageRobePiece.class)));

        @Override
        public MapCodec<ElementalRobeAttunementRecipe> codec() { return CODEC; }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ElementalRobeAttunementRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
