package dev.arcanum.irons.robes.item;

import dev.arcanum.irons.robes.MageRobesComponents;
import dev.arcanum.irons.robes.client.MageRobeArmorRenderer;
import io.redspace.ironsspellbooks.item.armor.WizardArmorItem;
import io.redspace.ironsspellbooks.registries.ComponentRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

import java.util.List;

/** An Arcanum-owned wizard armor piece with the exact SCHOOL material and Iron's wizard Geo mesh. */
public final class MageRobeArmorItem extends WizardArmorItem {
    private final MageRobePiece piece;
    private final MageRobeSchool school;

    public MageRobeArmorItem(MageRobePiece piece, Item.Properties properties) {
        this(piece, null, properties);
    }

    public MageRobeArmorItem(MageRobePiece piece, MageRobeSchool school, Item.Properties properties) {
        super(piece.armorType(), applyHatVariant(piece, properties));
        this.piece = piece;
        this.school = school;
    }

    private static Item.Properties applyHatVariant(MageRobePiece piece, Item.Properties properties) {
        if (piece == MageRobePiece.HAT) {
            return properties.component(ComponentRegistry.CLOTHING_VARIANT.get(), "hat");
        }
        return properties;
    }

    public MageRobePiece piece() { return piece; }
    public MageRobeSchool school() { return school; }

    /** Append a slot-scoped modifier to Iron's complete armor/mana/power baseline. */
    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers() {
        ItemAttributeModifiers inherited = super.getDefaultAttributeModifiers();
        if (school == null) return inherited;
        return inherited.withModifierAdded(school.bonusAttribute(), new AttributeModifier(
                ResourceLocation.fromNamespaceAndPath("arcanum", "elemental_robe/" + school.path() + "/" + piece.path()),
                school.bonusAmount(), AttributeModifier.Operation.ADD_MULTIPLIED_BASE),
                EquipmentSlotGroup.bySlot(piece.armorType().getSlot()));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        if (school != null) {
            String key = school == MageRobeSchool.WIND && !MageRobeSchool.hasWindSchool()
                    ? "tooltip.arcanum.elemental_robe.wind_fallback" : school.tooltipKey();
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }

    /** Avoids WizardArmorItem's fixed Iron's translation key for the separately registered Arcanum item. */
    @Override
    public String getDescriptionId(ItemStack stack) {
        return super.getDescriptionId();
    }

    /** The renderer reads the synchronized equipped stack for each draw. */
    @Override
    @OnlyIn(Dist.CLIENT)
    public GeoArmorRenderer<?> supplyRenderer() {
        return new MageRobeArmorRenderer();
    }
}
