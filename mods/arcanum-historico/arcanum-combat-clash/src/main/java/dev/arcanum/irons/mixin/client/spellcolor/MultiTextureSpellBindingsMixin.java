package dev.arcanum.irons.mixin.client.spellcolor;

import com.google.common.collect.ImmutableList;
import dev.arcanum.irons.client.color.spell.SpellTextureBindings;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.resources.ResourceLocation;
import org.apache.commons.lang3.tuple.Triple;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.ArrayList;
import java.util.List;

@Mixin(RenderStateShard.MultiTextureStateShard.class)
public abstract class MultiTextureSpellBindingsMixin implements SpellTextureBindings {
    @Unique private List<Binding> arcanum$bindings = List.of();
    @Inject(method = "<init>", at = @At("TAIL"))
    private void arcanum$captureTextures(ImmutableList<Triple<ResourceLocation, Boolean, Boolean>> textures, CallbackInfo callback) {
        List<Binding> bindings = new ArrayList<>();
        for (int unit = 0; unit < textures.size(); unit++) {
            var entry = textures.get(unit);
            bindings.add(new Binding(unit, entry.getLeft(), entry.getMiddle(), entry.getRight()));
        }
        arcanum$bindings = List.copyOf(bindings);
    }
    @Override public List<Binding> arcanum$spellTextures() { return arcanum$bindings; }
}
