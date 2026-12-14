package dev.arcanum.irons.robes.recipe;

import com.mojang.serialization.Codec;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.*;

class RobeLayerDyeRecipeTest {
    private static final DataComponentType<Integer> MAIN = DataComponentType.<Integer>builder()
            .persistent(Codec.INT).build();

    @BeforeAll
    static void bootstrapMinecraft() throws ReflectiveOperationException {
        var emptyLoadingMods = LoadingModList.class.getMethod("of", java.util.List.class,
                java.util.List.class, java.util.List.class, java.util.List.class, java.util.Map.class)
                .invoke(null, java.util.List.of(), java.util.List.of(), java.util.List.of(),
                        java.util.List.of(), java.util.Map.of());
        var instance = LoadingModList.class.getDeclaredField("INSTANCE");
        instance.setAccessible(true);
        instance.set(null, emptyLoadingMods);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }
    private static final DataComponentType<Integer> DETAIL = DataComponentType.<Integer>builder()
            .persistent(Codec.INT).build();
    private static final DataComponentType<String> OTHER = DataComponentType.<String>builder()
            .persistent(Codec.STRING).build();

    @Test
    void horizontalNeighborDyesMainAndBelowDyesDetail() {
        assertEquals(RobeLayerDyeRecipe.Layer.MAIN, RobeLayerDyeRecipe.classifyPlacement(3, 4, 3));
        assertEquals(RobeLayerDyeRecipe.Layer.MAIN, RobeLayerDyeRecipe.classifyPlacement(3, 4, 5));
        assertEquals(RobeLayerDyeRecipe.Layer.DETAIL, RobeLayerDyeRecipe.classifyPlacement(3, 4, 7));
    }

    @Test
    void verticalAboveDiagonalAndNonAdjacentPlacementsAreRejected() {
        assertNull(RobeLayerDyeRecipe.classifyPlacement(3, 4, 1));
        assertNull(RobeLayerDyeRecipe.classifyPlacement(3, 4, 8));
        assertNull(RobeLayerDyeRecipe.classifyPlacement(3, 4, 2));
        assertNull(RobeLayerDyeRecipe.classifyPlacement(3, 4, 0));
        assertNull(RobeLayerDyeRecipe.classifyPlacement(0, 4, 5));
    }

    @Test
    void duplicateOrUnrelatedGridInputsAreAmbiguousAndRejected() {
        assertTrue(RobeLayerDyeRecipe.hasUnambiguousIngredients(1, 1, 0));
        assertFalse(RobeLayerDyeRecipe.hasUnambiguousIngredients(2, 1, 0));
        assertFalse(RobeLayerDyeRecipe.hasUnambiguousIngredients(1, 2, 0));
        assertFalse(RobeLayerDyeRecipe.hasUnambiguousIngredients(1, 1, 1));
        assertFalse(RobeLayerDyeRecipe.hasUnambiguousIngredients(0, 1, 0));
    }

    @Test
    void mainTintCopyPreservesDetailNameDamageAndSource() {
        ItemStack source = sampleStack();
        ItemStack result = RobeStackTint.copyWithTint(source, MAIN, 0xAABBCC);

        assertEquals(1, result.getCount());
        assertSame(Items.STICK, result.getItem());
        assertEquals(0xAABBCC, result.get(MAIN));
        assertEquals(0x445566, result.get(DETAIL));
        assertEquals("preserved metadata", result.get(OTHER));
        assertEquals(Component.literal("named robe"), result.get(DataComponents.CUSTOM_NAME));
        assertEquals(9, result.get(DataComponents.DAMAGE));
        assertEquals("preserved metadata", result.get(OTHER));
        assertEquals(3, source.getCount());
        assertEquals(0x112233, source.get(MAIN));
    }

    @Test
    void detailTintCopyPreservesMainNameDamageAndSource() {
        ItemStack source = sampleStack();
        ItemStack result = RobeStackTint.copyWithTint(source, DETAIL, 0x010203);

        assertEquals(0x112233, result.get(MAIN));
        assertEquals(0x010203, result.get(DETAIL));
        assertEquals(Component.literal("named robe"), result.get(DataComponents.CUSTOM_NAME));
        assertEquals(9, result.get(DataComponents.DAMAGE));
        assertEquals(0x445566, source.get(DETAIL));
    }

    private static ItemStack sampleStack() {
        ItemStack source = new ItemStack(Items.STICK, 3);
        source.set(MAIN, 0x112233);
        source.set(DETAIL, 0x445566);
        source.set(OTHER, "preserved metadata");
        source.set(DataComponents.CUSTOM_NAME, Component.literal("named robe"));
        source.set(DataComponents.DAMAGE, 9);
        return source;
    }
}
