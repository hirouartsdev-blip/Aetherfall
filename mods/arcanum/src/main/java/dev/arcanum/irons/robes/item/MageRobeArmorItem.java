package dev.arcanum.irons.robes.item;

import dev.arcanum.irons.robes.MageRobesComponents;
import dev.arcanum.irons.robes.client.MageRobeArmorRenderer;
import io.redspace.ironsspellbooks.item.armor.WizardArmorItem;
import io.redspace.ironsspellbooks.registries.ComponentRegistry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

/** An Arcanum-owned wizard armor piece with the exact SCHOOL material and Iron's wizard Geo mesh. */
public final class MageRobeArmorItem extends WizardArmorItem {
    private final MageRobePiece piece;

    public MageRobeArmorItem(MageRobePiece piece, Item.Properties properties) {
        super(piece.armorType(), applyHatVariant(piece, properties));
        this.piece = piece;
    }

    private static Item.Properties applyHatVariant(MageRobePiece piece, Item.Properties properties) {
        if (piece == MageRobePiece.HAT) {
            return properties.component(ComponentRegistry.CLOTHING_VARIANT.get(), "hat");
        }
        return properties;
    }

    public MageRobePiece piece() { return piece; }

    /** Avoids WizardArmorItem's fixed Iron's translation key for the separately registered Arcanum item. */
    @Override
    public String getDescriptionId(ItemStack stack) {
        return super.getDescriptionId();
    }

    /** GeckoLib obtains a renderer per equipped stack, so each player's synchronized component colors stay isolated. */
    @Override
    @OnlyIn(Dist.CLIENT)
    public GeoArmorRenderer<?> supplyRenderer() {
        return new MageRobeArmorRenderer();
    }
}
