package dev.arcanum.irons.robes.client;

import dev.arcanum.irons.robes.item.MageRobeArmorItem;
import dev.arcanum.irons.robes.item.MageRobePiece;
import io.redspace.ironsspellbooks.entity.armor.GenericArmorModel;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoRenderer;
import java.util.Map;

/** Keeps Iron's Wizard base pass and animation; the renderer supplies separate concept atlas passes where present. */
public final class ElementalRobeModel extends GenericArmorModel<MageRobeArmorItem> {
    public ElementalRobeModel() {
        super("irons_spellbooks", "wizard");
        variants(Map.of("hat", ResourceLocation.fromNamespaceAndPath(
                "irons_spellbooks", "geo/wizard_armor_hat.geo.json")));
    }

    @Override
    public ResourceLocation getModelResource(MageRobeArmorItem robe, GeoRenderer<MageRobeArmorItem> renderer) {
        if (robe.school() == null) return super.getModelResource(robe, renderer);
        boolean hat = robe.piece() == MageRobePiece.HAT;
        return ResourceLocation.fromNamespaceAndPath("arcanum", "geo/" + robe.school().path()
                + (hat ? "_robe_hat.geo.json" : "_robe_armor.geo.json"));
    }

}
